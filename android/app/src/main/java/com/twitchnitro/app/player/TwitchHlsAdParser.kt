package com.twitchnitro.app.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToLong

@Immutable
data class TwitchAdBreak(
    val id: String,
    val startEpochMs: Long,
    val durationSec: Double,
    val podPosition: Int? = null,
    val podLength: Int? = null,
    val rollType: String? = null,
) {
    val durationMs: Long
        get() = (durationSec.coerceAtLeast(0.0) * 1_000.0).roundToLong()

    val endEpochMs: Long
        get() = startEpochMs + durationMs

    fun isActiveAt(epochMs: Long): Boolean {
        val dur = durationMs
        return dur > 0L && epochMs >= startEpochMs && epochMs < (startEpochMs + dur)
    }

    fun remainingMsAt(epochMs: Long): Long =
        (endEpochMs - epochMs).coerceAtLeast(0L)

    fun progressAt(epochMs: Long): Float {
        val dur = durationMs
        if (dur <= 0L) return 1f
        val elapsed = (epochMs - startEpochMs).coerceIn(0L, dur)
        return (elapsed.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Pure Kotlin parser for Twitch HLS SSAI `#EXT-X-DATERANGE` ad metadata.
 *
 * Strictly validates Twitch/SCTE-35 ad attributes (`CLASS="twitch-stitched-ad"`,
 * `X-TV-TWITCH-AD-*`, or `SCTE35-OUT`) and never matches loose substrings like `"Amazon|"`
 * outside ad attributes.
 */
object TwitchHlsAdParser {

    const val DEFAULT_RETENTION_MS: Long = 300_000L
    private const val DATERANGE_PREFIX = "#EXT-X-DATERANGE:"
    private const val PDT_PREFIX = "#EXT-X-PROGRAM-DATE-TIME:"
    private const val EXTINF_PREFIX = "#EXTINF:"

    fun parseAdBreaks(playlistText: String): List<TwitchAdBreak> {
        if (playlistText.isBlank()) return emptyList()
        val parsed = LinkedHashMap<String, TwitchAdBreak>()
        playlistText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (!line.startsWith(DATERANGE_PREFIX, ignoreCase = true)) return@forEach
            val attrs = parseDateRangeAttributes(line.substring(DATERANGE_PREFIX.length))
            if (!isStrictAdDateRange(attrs)) return@forEach

            val startDateRaw = attrs["START-DATE"] ?: return@forEach
            val startEpochMs = parseIsoEpochMs(startDateRaw) ?: return@forEach
            val durationSec = parseDurationSec(attrs) ?: return@forEach
            if (!durationSec.isFinite() || durationSec <= 0.0) return@forEach

            val id = attrs["ID"]?.takeIf { it.isNotBlank() }
                ?: "ad-$startEpochMs-${durationSec.roundToLong()}"

            val podPositionRaw = attrs["X-TV-TWITCH-AD-POD-POSITION"]?.toIntOrNull()
            // Twitch sends 0-indexed pod position ("0" = first ad); expose 1-based to UI.
            val podPosition = podPositionRaw?.takeIf { it >= 0 }?.plus(1)
            val podLength = attrs["X-TV-TWITCH-AD-POD-LENGTH"]?.toIntOrNull()?.takeIf { it > 0 }
            val rollType = attrs["X-TV-TWITCH-AD-ROLL-TYPE"]?.takeIf { it.isNotBlank() }

            parsed[id] = TwitchAdBreak(
                id = id,
                startEpochMs = startEpochMs,
                durationSec = durationSec,
                podPosition = podPosition,
                podLength = podLength,
                rollType = rollType,
            )
        }
        return parsed.values.sortedBy { it.startEpochMs }
    }

    /**
     * Checks whether any parsed ad break is active at the playlist's live edge by comparing
     * against the latest `#EXT-X-PROGRAM-DATE-TIME` plus trailing `#EXTINF` segment durations.
     * Prevents stale ad markers still present in the HLS sliding window from triggering false positives.
     */
    fun hasActiveAd(playlistText: String): Boolean {
        val ads = parseAdBreaks(playlistText)
        if (ads.isEmpty()) return false

        var latestPdtMs: Long? = null
        var elapsedSinceLastPdtMs = 0L
        var lastSegmentDurMs = 0L

        playlistText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.startsWith(PDT_PREFIX, ignoreCase = true) -> {
                    val epoch = parseIsoEpochMs(line.substring(PDT_PREFIX.length).trim())
                    if (epoch != null) {
                        latestPdtMs = epoch
                        elapsedSinceLastPdtMs = 0L
                        lastSegmentDurMs = 0L
                    }
                }
                line.startsWith(EXTINF_PREFIX, ignoreCase = true) -> {
                    if (latestPdtMs != null) {
                        val durStr = line.substring(EXTINF_PREFIX.length).substringBefore(',').trim()
                        val sec = durStr.toDoubleOrNull()
                        if (sec != null && sec.isFinite() && sec > 0.0) {
                            val durMs = (sec * 1_000.0).roundToLong()
                            elapsedSinceLastPdtMs += durMs
                            lastSegmentDurMs = durMs
                        }
                    }
                }
            }
        }

        val anchorMs = latestPdtMs ?: return false
        val liveEdgeEndMs = anchorMs + elapsedSinceLastPdtMs
        val liveEdgeStartMs = (liveEdgeEndMs - lastSegmentDurMs).coerceAtLeast(anchorMs)

        return ads.any { ad ->
            if (liveEdgeEndMs > liveEdgeStartMs) {
                liveEdgeStartMs < ad.endEpochMs && liveEdgeEndMs > ad.startEpochMs
            } else {
                ad.isActiveAt(anchorMs)
            }
        }
    }

    fun pruneExpiredAds(
        ads: List<TwitchAdBreak>,
        nowEpochMs: Long,
        retentionMs: Long = DEFAULT_RETENTION_MS,
    ): List<TwitchAdBreak> {
        val safeRetention = retentionMs.coerceAtLeast(0L)
        return ads.filter { ad -> (ad.endEpochMs + safeRetention) >= nowEpochMs }
    }

    fun mergeAdBreaks(
        existing: List<TwitchAdBreak>,
        incoming: List<TwitchAdBreak>,
        nowEpochMs: Long? = null,
        retentionMs: Long = DEFAULT_RETENTION_MS,
    ): List<TwitchAdBreak> {
        val merged = LinkedHashMap<String, TwitchAdBreak>(existing.size + incoming.size)
        for (ad in existing) {
            merged[ad.id] = ad
        }
        for (ad in incoming) {
            merged[ad.id] = ad
        }
        val list = merged.values.sortedBy { it.startEpochMs }
        return if (nowEpochMs != null && nowEpochMs > 0L) {
            pruneExpiredAds(list, nowEpochMs, retentionMs)
        } else {
            list
        }
    }

    fun findActiveAdBreak(
        ads: List<TwitchAdBreak>,
        playbackEpochMs: Long,
    ): TwitchAdBreak? {
        if (ads.isEmpty() || playbackEpochMs <= 0L) return null
        return ads.firstOrNull { it.isActiveAt(playbackEpochMs) }
    }

    internal fun isStrictAdDateRange(attrs: Map<String, String>): Boolean {
        val classVal = attrs["CLASS"]
        if (classVal != null && classVal.equals("twitch-stitched-ad", ignoreCase = true)) {
            return true
        }
        if (attrs["SCTE35-OUT"]?.isNotBlank() == true) {
            return true
        }
        return attrs.keys.any { key -> key.startsWith("X-TV-TWITCH-AD-", ignoreCase = true) }
    }

    internal fun parseDateRangeAttributes(input: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val len = input.length
        var i = 0
        while (i < len) {
            while (i < len && (input[i] == ',' || input[i] == ' ' || input[i] == '\t')) {
                i++
            }
            if (i >= len) break
            val keyStart = i
            while (i < len && input[i] != '=' && input[i] != ',') {
                i++
            }
            if (i >= len || input[i] != '=') {
                while (i < len && input[i] != ',') i++
                continue
            }
            val key = input.substring(keyStart, i).trim().uppercase()
            i++ // skip '='
            if (i >= len) break

            val value = if (input[i] == '"') {
                i++ // skip opening quote
                val sb = StringBuilder()
                while (i < len) {
                    val ch = input[i]
                    if (ch == '\\' && i + 1 < len) {
                        sb.append(input[i + 1])
                        i += 2
                    } else if (ch == '"') {
                        i++ // skip closing quote
                        break
                    } else {
                        sb.append(ch)
                        i++
                    }
                }
                sb.toString()
            } else {
                val valStart = i
                while (i < len && input[i] != ',') {
                    i++
                }
                input.substring(valStart, i).trim()
            }

            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    private fun parseDurationSec(attrs: Map<String, String>): Double? {
        val planned = attrs["PLANNED-DURATION"]?.toDoubleOrNull()
        if (planned != null && planned.isFinite() && planned > 0.0) return planned
        val duration = attrs["DURATION"]?.toDoubleOrNull()
        if (duration != null && duration.isFinite() && duration > 0.0) return duration
        return null
    }

    private fun parseIsoEpochMs(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return try {
            Instant.parse(trimmed).toEpochMilli()
        } catch (_: Throwable) {
            try {
                OffsetDateTime.parse(trimmed).toInstant().toEpochMilli()
            } catch (_: Throwable) {
                null
            }
        }
    }

    internal fun isMediaPlaylist(text: String): Boolean {
        if (text.contains("#EXT-X-STREAM-INF:")) return false
        return text.contains("#EXTINF:") || text.contains("#EXT-X-TARGETDURATION:")
    }
}

/**
 * Isolated Media3 [HlsPlaylistParserFactory] wrapper that inspects HLS media playlists in-flight
 * without performing a second HTTP request or using any OkHttp interceptor.
 *
 * Create separate instances for the main player and preview player so ad detection callbacks
 * remain strictly isolated.
 */
@OptIn(UnstableApi::class)
class AdDetectingHlsPlaylistParserFactory(
    private val delegate: HlsPlaylistParserFactory = DefaultHlsPlaylistParserFactory(),
    private val onMediaPlaylistText: (String) -> Unit,
) : HlsPlaylistParserFactory {

    override fun createPlaylistParser(): ParsingLoadable.Parser<HlsPlaylist> =
        InspectingParser(delegate.createPlaylistParser(), onMediaPlaylistText)

    override fun createPlaylistParser(
        multivariantPlaylist: HlsMultivariantPlaylist,
        previousMediaPlaylist: HlsMediaPlaylist?,
    ): ParsingLoadable.Parser<HlsPlaylist> =
        InspectingParser(
            delegate.createPlaylistParser(multivariantPlaylist, previousMediaPlaylist),
            onMediaPlaylistText,
        )

    private class InspectingParser(
        private val inner: ParsingLoadable.Parser<HlsPlaylist>,
        private val onMediaPlaylistText: (String) -> Unit,
    ) : ParsingLoadable.Parser<HlsPlaylist> {

        override fun parse(uri: Uri, inputStream: InputStream): HlsPlaylist {
            val out = ByteArrayOutputStream(8_192)
            val chunk = ByteArray(8_192)
            var total = 0
            var truncated = false
            while (total < MAX_INSPECT_BYTES) {
                val toRead = minOf(chunk.size, MAX_INSPECT_BYTES - total)
                val read = inputStream.read(chunk, 0, toRead)
                if (read == -1) break
                out.write(chunk, 0, read)
                total += read
            }
            if (total >= MAX_INSPECT_BYTES) {
                truncated = true
            }

            val bufferedBytes = out.toByteArray()
            val text = String(bufferedBytes, StandardCharsets.UTF_8)
            if (TwitchHlsAdParser.isMediaPlaylist(text)) {
                try {
                    onMediaPlaylistText(text)
                } catch (_: Throwable) {
                    // Never disrupt Media3 playlist parsing on observer failure.
                }
            }

            val replayStream: InputStream = if (truncated) {
                SequenceInputStream(ByteArrayInputStream(bufferedBytes), inputStream)
            } else {
                ByteArrayInputStream(bufferedBytes)
            }
            return inner.parse(uri, replayStream)
        }
    }

    companion object {
        private const val MAX_INSPECT_BYTES = 512 * 1024
    }
}
