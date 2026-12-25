package com.twitchnitro.app.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.twitchnitro.app.data.DefaultQualityPref

enum class VideoAspectRatioMode(val label: String) {
    Fit("Fit"),
    Fill("Fill"),
    Stretch("Stretch");

    fun next(): VideoAspectRatioMode = when (this) {
        Fit -> Fill
        Fill -> Stretch
        Stretch -> Fit
    }
}

private val RESOLUTION_HEIGHT_REGEX = Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE)

/**
 * Returns true only when the active network is cellular and not Wi-Fi/Ethernet.
 * Falls back to false (Wi-Fi behavior) if network capabilities are uncertain or unmetered.
 */
fun isOnUnmeteredWifi(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(false)
}

fun isOnCellularNetwork(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> true
            else -> false
        }
    }.getOrDefault(false)
}

/**
 * Pure quality selection logic for new stream starts:
 * - AUTO -> Auto option (or first available)
 * - AUDIO_ONLY -> Audio-only option if available, else Auto
 * - Resolution target (1080p/720p/480p/360p) -> highest video option with height <= target;
 *   if all video options exceed target, picks the lowest available video option;
 *   if no video options are present, falls back to Auto.
 */
fun selectDefaultQuality(
    options: List<QualityOption>,
    pref: DefaultQualityPref,
): QualityOption? {
    if (options.isEmpty()) return null
    val autoOption = options.firstOrNull { it.id == PlayerPlaybackState.AUTO_QUALITY_ID }
        ?: options.first()

    return when (pref) {
        DefaultQualityPref.AUTO -> autoOption
        DefaultQualityPref.AUDIO_ONLY -> options.firstOrNull { it.isAudioOnly } ?: autoOption
        DefaultQualityPref.P1080,
        DefaultQualityPref.P720,
        DefaultQualityPref.P480,
        DefaultQualityPref.P360,
        -> {
            val targetHeight = pref.targetHeight ?: return autoOption
            val videoCandidates = options.mapNotNull { option ->
                if (option.isAudioOnly || option.id == PlayerPlaybackState.AUTO_QUALITY_ID) {
                    null
                } else {
                    val h = effectiveQualityHeight(option)
                    if (h > 0) option to h else null
                }
            }
            if (videoCandidates.isEmpty()) return autoOption

            val atOrBelow = videoCandidates.filter { (_, h) -> h <= targetHeight }
            if (atOrBelow.isNotEmpty()) {
                val bestHeight = atOrBelow.maxOf { it.second }
                // Preserve original list ordering among ties (e.g., 1080p60 before 1080p30).
                atOrBelow.first { it.second == bestHeight }.first
            } else {
                val lowestHeight = videoCandidates.minOf { it.second }
                videoCandidates.first { it.second == lowestHeight }.first
            }
        }
    }
}

private fun effectiveQualityHeight(option: QualityOption): Int {
    if (option.height > 0) return option.height
    val match = RESOLUTION_HEIGHT_REGEX.find(option.label) ?: return 0
    return match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
}
