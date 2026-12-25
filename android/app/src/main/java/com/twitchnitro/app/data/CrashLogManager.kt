package com.twitchnitro.app.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CRASH_LOG_DIR = "crash-logs"
private const val CRASH_LOG_FILE = "last_crash.txt"
private const val MAX_CRASH_LOG_BYTES = 64 * 1024

private val REDACT_AUTH_HEADER_REGEX = Regex(
    pattern = """(?i)(Authorization\s*:\s*)(?:(?:Bearer|OAuth)\s+)?[^\s,;'"\r\n]+""",
)
private val REDACT_CLIENT_ID_HEADER_REGEX = Regex(
    pattern = """(?i)(Client-ID\s*:\s*)[^\s,;'"\r\n]+""",
)
private val REDACT_BEARER_REGEX = Regex(
    pattern = """(?i)\b(Bearer\s+)[^\s,;'"\r\n]+""",
)
private val REDACT_OAUTH_PREFIX_REGEX = Regex(
    pattern = """(?i)\boauth:[^\s,;'"\r\n]+""",
)
private val REDACT_QUERY_OR_KV_REGEX = Regex(
    pattern = """(?i)\b(access_token|refresh_token|client_id|code|code_verifier|id_token)(\s*[=:]\s*["']?)([^&\s,;'"\r\n}]+)""",
)

/**
 * Pure redaction pass applied before writing any uncaught exception trace to disk.
 * Strips OAuth tokens, Bearer headers, Client-IDs, PKCE verifiers, and authorization codes.
 */
fun redactSensitiveCrashData(raw: String): String {
    if (raw.isEmpty()) return raw
    var out = REDACT_AUTH_HEADER_REGEX.replace(raw) { match ->
        "${match.groupValues[1]}[REDACTED]"
    }
    out = REDACT_CLIENT_ID_HEADER_REGEX.replace(out) { match ->
        "${match.groupValues[1]}[REDACTED]"
    }
    out = REDACT_BEARER_REGEX.replace(out) { match ->
        "${match.groupValues[1]}[REDACTED]"
    }
    out = REDACT_OAUTH_PREFIX_REGEX.replace(out, "oauth:[REDACTED]")
    out = REDACT_QUERY_OR_KV_REGEX.replace(out) { match ->
        "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
    }
    return out
}

fun formatCrashLogEntry(
    threadName: String,
    throwable: Throwable,
    appVersion: String,
    deviceInfo: String,
    timestampIso: String = Instant.now().toString(),
): String {
    val sw = StringWriter()
    PrintWriter(sw).use { pw ->
        throwable.printStackTrace(pw)
    }
    val raw = buildString {
        appendLine("Twitch NITRO Crash Log")
        appendLine("Timestamp: $timestampIso")
        appendLine("App Version: $appVersion")
        appendLine("Device: $deviceInfo")
        appendLine("Thread: $threadName")
        appendLine()
        append(sw.toString())
    }
    val redacted = redactSensitiveCrashData(raw)
    val bytes = redacted.toByteArray(Charsets.UTF_8)
    if (bytes.size <= MAX_CRASH_LOG_BYTES) return redacted
    return String(bytes, 0, MAX_CRASH_LOG_BYTES, Charsets.UTF_8) + "\n...[truncated at 64 KB]"
}

object CrashLogManager {
    private fun crashFile(context: Context): File =
        File(File(context.applicationContext.filesDir, CRASH_LOG_DIR), CRASH_LOG_FILE)

    fun installUncaughtExceptionHandler(context: Context, appVersion: String) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})"
                val text = formatCrashLogEntry(
                    threadName = thread.name,
                    throwable = throwable,
                    appVersion = appVersion,
                    deviceInfo = deviceInfo,
                )
                val target = crashFile(appContext)
                target.parentFile?.mkdirs()
                target.writeText(text, Charsets.UTF_8)
            } catch (_: Throwable) {
                // Never mask or replace the real crash if disk write fails.
            } finally {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    suspend fun hasCrashLog(context: Context): Boolean = withContext(Dispatchers.IO) {
        val file = crashFile(context)
        file.exists() && file.isFile && file.length() > 0L
    }

    suspend fun readCrashLog(context: Context): String? = withContext(Dispatchers.IO) {
        val file = crashFile(context)
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    suspend fun clearCrashLog(context: Context): Boolean = withContext(Dispatchers.IO) {
        val file = crashFile(context)
        if (!file.exists()) return@withContext true
        runCatching { file.delete() }.getOrDefault(false)
    }
}
