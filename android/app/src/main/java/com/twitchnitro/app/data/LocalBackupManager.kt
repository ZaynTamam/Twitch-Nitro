package com.twitchnitro.app.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import coil3.SingletonImageLoader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val BACKUP_SCHEMA_VERSION = 1
const val MAX_BACKUP_IMPORT_BYTES = 1 * 1024 * 1024 // 1 MiB hard cap
const val MAX_BACKUP_JSON_DEPTH = 32

@Immutable
data class NitroBackupPayload(
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val appVersion: String,
    val localFollows: List<SavedFavoriteChannel>,
    val appSettings: AppSettings,
    val chatSettings: ChatSettings,
)

@Immutable
data class BackupImportSummary(
    val mergedTotalFollows: Int,
    val newlyAddedFollows: Int,
)

fun formatBackupFilename(
    epochMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val dateStr = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
        .format(Instant.ofEpochMilli(epochMs).atZone(zoneId))
    return "twitch-nitro-backup-$dateStr.json"
}

fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe == 0L) return "0 B"
    if (safe < 1_024L) return "$safe B"
    val kb = safe / 1_024.0
    if (kb < 1_024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1_024.0
    if (mb < 1_024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1_024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

/**
 * Merges incoming local follows into existing follows without lowercase-login duplicates.
 * Preserves existing entries/order and appends genuinely new channels.
 * Returns `(mergedList, newlyAddedCount)`.
 */
fun mergeLocalFollows(
    existing: List<SavedFavoriteChannel>,
    incoming: List<SavedFavoriteChannel>,
): Pair<List<SavedFavoriteChannel>, Int> {
    val base = normalizeLocalFollows(existing)
    val seen = base.mapTo(LinkedHashSet()) { it.login }
    val merged = ArrayList<SavedFavoriteChannel>(base.size + incoming.size)
    merged.addAll(base)

    var addedCount = 0
    for (item in normalizeLocalFollows(incoming)) {
        if (seen.add(item.login)) {
            merged.add(item)
            addedCount += 1
        }
    }
    return merged to addedCount
}

/**
 * Encodes non-sensitive local state to a clean, pretty-printed schemaVersion=1 JSON backup.
 * NEVER includes SecureTokenStore credentials, OAuth tokens, PKCE verifiers, or Client IDs.
 */
fun encodeBackupJson(payload: NitroBackupPayload): String {
    val follows = normalizeLocalFollows(payload.localFollows)
    val sb = StringBuilder(512 + follows.size * 128)
    sb.append("{\n")
    sb.append("  \"schemaVersion\": ").append(payload.schemaVersion).append(",\n")
    sb.append("  \"exportedAtEpochMs\": ").append(payload.exportedAtEpochMs).append(",\n")
    sb.append("  \"appVersion\": ").append(jsonString(payload.appVersion)).append(",\n")

    sb.append("  \"appSettings\": {\n")
    sb.append("    \"amoledBlack\": ").append(payload.appSettings.amoledBlack).append(",\n")
    sb.append("    \"startTab\": ").append(jsonString(payload.appSettings.startTab.name)).append(",\n")
    sb.append("    \"defaultWifiQuality\": ").append(jsonString(payload.appSettings.defaultWifiQuality.name)).append(",\n")
    sb.append("    \"defaultCellularQuality\": ").append(jsonString(payload.appSettings.defaultCellularQuality.name)).append(",\n")
    sb.append("    \"livePreviewMode\": ").append(jsonString(payload.appSettings.livePreviewMode.name)).append("\n")
    sb.append("  },\n")

    sb.append("  \"chatSettings\": {\n")
    sb.append("    \"fontSizePreset\": ").append(jsonString(payload.chatSettings.fontSizePreset.name)).append(",\n")
    sb.append("    \"showTimestamps\": ").append(payload.chatSettings.showTimestamps).append(",\n")
    sb.append("    \"animateEmotes\": ").append(payload.chatSettings.animateEmotes).append("\n")
    sb.append("  },\n")

    sb.append("  \"localFollows\": [")
    if (follows.isNotEmpty()) {
        sb.append("\n")
        follows.forEachIndexed { idx, ch ->
            sb.append("    {\n")
            sb.append("      \"login\": ").append(jsonString(ch.login)).append(",\n")
            sb.append("      \"displayName\": ").append(jsonString(ch.displayName)).append(",\n")
            sb.append("      \"avatarUrl\": ").append(jsonString(ch.avatarUrl)).append(",\n")
            sb.append("      \"isPartner\": ").append(ch.isPartner).append("\n")
            sb.append("    }")
            if (idx < follows.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("  ")
    }
    sb.append("]\n")
    sb.append("}\n")
    return sb.toString()
}

/**
 * Decodes and validates a schemaVersion=1 JSON backup.
 * Ignores unknown fields on root and nested objects for forward-compatibility (e.g. Paket C3).
 * Returns Result.failure without side effects on malformed JSON or unsupported schemaVersion.
 */
fun decodeBackupJson(raw: String): Result<NitroBackupPayload> {
    if (raw.isBlank()) {
        return Result.failure(IllegalArgumentException("Backup file is empty."))
    }
    if (raw.length > MAX_BACKUP_IMPORT_BYTES) {
        return Result.failure(IllegalArgumentException("Backup file exceeds the 1 MB size limit."))
    }
    val rootAny = try {
        MiniJsonParser(raw, maxDepth = MAX_BACKUP_JSON_DEPTH).parseRoot()
    } catch (err: IllegalArgumentException) {
        return Result.failure(IllegalArgumentException("Invalid JSON backup file: ${err.message}"))
    }

    @Suppress("UNCHECKED_CAST")
    val root = rootAny as? Map<String, Any?>
        ?: return Result.failure(IllegalArgumentException("Backup file must be a JSON object."))

    val schemaVersion = (root["schemaVersion"] as? Number)?.toInt()
        ?: return Result.failure(IllegalArgumentException("Missing or invalid schemaVersion."))
    if (schemaVersion != BACKUP_SCHEMA_VERSION) {
        return Result.failure(
            IllegalArgumentException("Unsupported backup schemaVersion ($schemaVersion)."),
        )
    }

    val exportedAt = (root["exportedAtEpochMs"] as? Number)?.toLong() ?: 0L
    val appVersion = (root["appVersion"] as? String).orEmpty()

    val appSettingsRaw = root["appSettings"]
    if (appSettingsRaw != null && appSettingsRaw !is Map<*, *>) {
        return Result.failure(IllegalArgumentException("Invalid appSettings section."))
    }
    @Suppress("UNCHECKED_CAST")
    val appSettingsMap = appSettingsRaw as? Map<String, Any?> ?: emptyMap()
    val appSettings = AppSettings(
        amoledBlack = (appSettingsMap["amoledBlack"] as? Boolean) ?: false,
        startTab = StartTab.fromStored(appSettingsMap["startTab"] as? String),
        defaultWifiQuality = DefaultQualityPref.fromStored(appSettingsMap["defaultWifiQuality"] as? String),
        defaultCellularQuality = DefaultQualityPref.fromStored(appSettingsMap["defaultCellularQuality"] as? String),
        livePreviewMode = LivePreviewMode.fromStored(appSettingsMap["livePreviewMode"] as? String),
    )

    val chatSettingsRaw = root["chatSettings"]
    if (chatSettingsRaw != null && chatSettingsRaw !is Map<*, *>) {
        return Result.failure(IllegalArgumentException("Invalid chatSettings section."))
    }
    @Suppress("UNCHECKED_CAST")
    val chatSettingsMap = chatSettingsRaw as? Map<String, Any?> ?: emptyMap()
    val chatSettings = ChatSettings(
        fontSizePreset = ChatFontSizePreset.fromStored(chatSettingsMap["fontSizePreset"] as? String),
        showTimestamps = (chatSettingsMap["showTimestamps"] as? Boolean) ?: false,
        animateEmotes = (chatSettingsMap["animateEmotes"] as? Boolean) ?: true,
    )

    val followsRaw = root["localFollows"]
    if (followsRaw != null && followsRaw !is List<*>) {
        return Result.failure(IllegalArgumentException("Invalid localFollows section."))
    }
    val parsedFollows = ArrayList<SavedFavoriteChannel>()
    if (followsRaw is List<*>) {
        for (entry in followsRaw) {
            @Suppress("UNCHECKED_CAST")
            val obj = entry as? Map<String, Any?> ?: continue
            val login = (obj["login"] as? String)?.trim()?.lowercase().orEmpty()
            if (login.isEmpty()) continue
            val displayName = (obj["displayName"] as? String)?.trim().orEmpty().ifEmpty { login }
            val avatarUrl = (obj["avatarUrl"] as? String)?.trim().orEmpty()
            val isPartner = (obj["isPartner"] as? Boolean) ?: false
            parsedFollows.add(
                SavedFavoriteChannel(
                    login = login,
                    displayName = displayName,
                    avatarUrl = avatarUrl,
                    isPartner = isPartner,
                ),
            )
        }
    }

    return Result.success(
        NitroBackupPayload(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = exportedAt,
            appVersion = appVersion,
            localFollows = normalizeLocalFollows(parsedFollows),
            appSettings = appSettings,
            chatSettings = chatSettings,
        ),
    )
}

internal fun readBoundedUtf8(
    input: InputStream,
    maxBytes: Int = MAX_BACKUP_IMPORT_BYTES,
): String {
    val buffer = ByteArray(8 * 1024)
    val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException("Backup file exceeds the 1 MB size limit.")
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray().toString(Charsets.UTF_8)
}

object LocalBackupManager {

    suspend fun writeJsonToUri(context: Context, uri: Uri, json: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val out = context.contentResolver.openOutputStream(uri, "wt")
                    ?: context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open file for writing.")
                out.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                    stream.flush()
                }
            }
        }

    suspend fun readJsonFromUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open selected file.")
                input.use { stream ->
                    readBoundedUtf8(stream, MAX_BACKUP_IMPORT_BYTES)
                }
            }
        }

    suspend fun computeImageCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val dir = context.cacheDir.resolve("coil_emotes")
        if (!dir.exists()) return@withContext 0L
        directorySizeBytes(dir)
    }

    suspend fun clearImageCache(context: Context): Long = withContext(Dispatchers.IO) {
        try {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        } catch (_: Throwable) {
            // Best-effort clear if ImageLoader was not initialized.
        }
        val dir = context.cacheDir.resolve("coil_emotes")
        if (dir.exists()) {
            dir.listFiles()?.forEach { child ->
                try {
                    child.deleteRecursively()
                } catch (_: Throwable) {
                    // Ignore locked temporary cache files.
                }
            }
        }
        computeImageCacheBytes(context)
    }

    private fun directorySizeBytes(root: File): Long {
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else if (child.isFile) {
                    total += child.length()
                }
            }
        }
        return total
    }
}

private fun jsonString(value: String): String {
    val sb = StringBuilder(value.length + 2)
    sb.append('"')
    for (ch in value) {
        when (ch) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> {
                if (ch.code < 0x20) {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
    }
    sb.append('"')
    return sb.toString()
}

/**
 * Compact, zero-dependency RFC 8259 JSON parser so backup serialization works identically
 * on Android runtime and pure JVM unit tests with zero external libraries.
 */
private class MiniJsonParser(
    private val src: String,
    private val maxDepth: Int = MAX_BACKUP_JSON_DEPTH,
) {
    private var pos = 0
    private var depth = 0

    fun parseRoot(): Any? {
        skipWs()
        val value = parseValue()
        skipWs()
        if (pos != src.length) {
            throw IllegalArgumentException("Unexpected trailing characters at position $pos")
        }
        return value
    }

    private fun parseValue(): Any? {
        skipWs()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected end of input")
        return when (src[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw IllegalArgumentException("Unexpected token '${src[pos]}' at position $pos")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        if (++depth > maxDepth) {
            throw IllegalArgumentException("JSON nesting exceeds maximum depth ($maxDepth)")
        }
        try {
            expect('{')
            skipWs()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWs()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at position $pos")
                }
            }
        } finally {
            depth--
        }
    }

    private fun parseArray(): List<Any?> {
        if (++depth > maxDepth) {
            throw IllegalArgumentException("JSON nesting exceeds maximum depth ($maxDepth)")
        }
        try {
            expect('[')
            skipWs()
            val list = ArrayList<Any?>()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at position $pos")
                }
            }
        } finally {
            depth--
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = src[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > src.length) {
                                throw IllegalArgumentException("Invalid unicode escape")
                            }
                            val hex = src.substring(pos, pos + 4)
                            val code = hex.toIntOrNull(16)
                                ?: throw IllegalArgumentException("Invalid unicode hex '$hex'")
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                    }
                }
                else -> {
                    if (ch.code < 0x20) {
                        throw IllegalArgumentException("Unescaped control character in string")
                    }
                    sb.append(ch)
                }
            }
        }
        throw IllegalArgumentException("Unterminated string literal")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (peek('-')) pos++
        if (pos >= src.length || src[pos] !in '0'..'9') {
            throw IllegalArgumentException("Invalid number at position $start")
        }
        if (src[pos] == '0') {
            pos++
        } else {
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        var isFloat = false
        if (peek('.')) {
            isFloat = true
            pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid fractional number at position $pos")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        if (peek('e') || peek('E')) {
            isFloat = true
            pos++
            if (peek('+') || peek('-')) pos++
            if (pos >= src.length || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid exponent at position $pos")
            }
            while (pos < src.length && src[pos] in '0'..'9') pos++
        }
        val token = src.substring(start, pos)
        return if (isFloat) {
            token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid double '$token'")
        } else {
            token.toLongOrNull() ?: token.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number '$token'")
        }
    }

    private fun parseLiteral(literal: String, value: Any?): Any? {
        if (!src.startsWith(literal, pos)) {
            throw IllegalArgumentException("Expected '$literal' at position $pos")
        }
        pos += literal.length
        return value
    }

    private fun skipWs() {
        while (pos < src.length) {
            when (src[pos]) {
                ' ', '\t', '\r', '\n' -> pos++
                else -> return
            }
        }
    }

    private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

    private fun expect(expected: Char) {
        if (pos >= src.length || src[pos] != expected) {
            throw IllegalArgumentException("Expected '$expected' at position $pos")
        }
        pos++
    }
}
