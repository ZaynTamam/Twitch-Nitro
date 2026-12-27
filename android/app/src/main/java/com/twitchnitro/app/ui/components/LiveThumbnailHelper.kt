package com.twitchnitro.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.ImageResult

internal const val LIVE_THUMBNAIL_URL_MARKER = "previews-ttv/live_user_"
internal const val LIVE_THUMBNAIL_BUCKET_SECONDS = 120L
internal const val LIVE_THUMBNAIL_CACHE_BUSTER_PARAM = "nitro_cb"

/**
 * Provides the current ~2-minute live thumbnail time bucket from lifecycle/Activity state
 * so Composables never read `System.currentTimeMillis()` directly during composition.
 */
val LocalLiveThumbnailTimeBucket = compositionLocalOf { 0L }

fun isLiveStreamThumbnailUrl(url: String?): Boolean {
    return !url.isNullOrBlank() && url.contains(LIVE_THUMBNAIL_URL_MARKER, ignoreCase = true)
}

fun computeLiveThumbnailTimeBucket(epochMillis: Long): Long {
    val safeSeconds = epochMillis.coerceAtLeast(0L) / 1_000L
    return safeSeconds / LIVE_THUMBNAIL_BUCKET_SECONDS
}

fun buildLiveThumbnailVersionTag(timeBucket: Long, refreshToken: Long): String {
    val safeBucket = timeBucket.coerceAtLeast(0L)
    val safeRefresh = refreshToken.coerceAtLeast(0L)
    return "${safeBucket}_${safeRefresh}"
}

/**
 * Appends (or replaces) the `nitro_cb` query parameter ONLY on Twitch live preview URLs
 * (`previews-ttv/live_user_*`). Non-live URLs (VODs, clips, avatars, box art, emotes)
 * are returned untouched.
 */
fun appendLiveThumbnailCacheBuster(url: String, versionTag: String): String {
    if (!isLiveStreamThumbnailUrl(url) || versionTag.isBlank()) return url
    val hashIdx = url.indexOf('#')
    val withoutFragment = if (hashIdx >= 0) url.substring(0, hashIdx) else url
    val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""

    val queryIdx = withoutFragment.indexOf('?')
    val base = if (queryIdx >= 0) withoutFragment.substring(0, queryIdx) else withoutFragment
    val existingQuery = if (queryIdx >= 0) withoutFragment.substring(queryIdx + 1) else ""

    val filteredParams = existingQuery
        .split('&')
        .filter { it.isNotEmpty() && !it.startsWith("$LIVE_THUMBNAIL_CACHE_BUSTER_PARAM=") }
    val nextQuery = (filteredParams + "$LIVE_THUMBNAIL_CACHE_BUSTER_PARAM=$versionTag")
        .joinToString("&")
    return "$base?$nextQuery$fragment"
}

/**
 * Centrally disables Coil disk caching for Twitch live preview URLs (`previews-ttv/live_user_*`)
 * so stale frames from prior sessions never linger in `coil_emotes` disk cache or evict emotes.
 */
internal class LiveThumbnailDiskCacheBypassInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String ?: request.data.toString()
        if (isLiveStreamThumbnailUrl(url) && request.diskCachePolicy != CachePolicy.DISABLED) {
            val updated = request.newBuilder()
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
            return chain.withRequest(updated).proceed()
        }
        return chain.proceed()
    }
}

/**
 * Builds a remembered Coil `ImageRequest` for Twitch live stream preview thumbnails using a
 * 2-minute time bucket + pull-to-refresh token, keeping the previous in-memory frame as
 * `placeholderMemoryCacheKey` so refreshes update seamlessly without flicker.
 *
 * Non-live URLs pass through unchanged so VODs, clips, avatars, and box art keep normal caching.
 */
@Composable
fun rememberLiveThumbnailRequest(
    url: String,
    refreshToken: Long = 0L,
): Any {
    val isLive = remember(url) { isLiveStreamThumbnailUrl(url) }
    if (!isLive) return url

    val context = LocalContext.current
    val timeBucket = LocalLiveThumbnailTimeBucket.current
    val versionTag = buildLiveThumbnailVersionTag(
        timeBucket = timeBucket,
        refreshToken = refreshToken,
    )
    val cacheKey = remember(url, versionTag) { "$url#$versionTag" }

    // Scoped strictly to `url` (channel) so LazyColumn item reuse never shows another channel's
    // frame. Captures the exact MemoryCache.Key returned by Coil (including any extras) so
    // placeholderMemoryCacheKey always hits MemoryCache with zero flicker on refresh.
    val lastLoadedKey = remember(url) { arrayOfNulls<MemoryCache.Key>(1) }

    return remember(context, url, cacheKey) {
        val requestUrl = appendLiveThumbnailCacheBuster(url, versionTag)
        val placeholderKey = lastLoadedKey[0]
        ImageRequest.Builder(context)
            .data(requestUrl)
            .memoryCacheKey(cacheKey)
            .apply {
                if (placeholderKey != null) {
                    placeholderMemoryCacheKey(placeholderKey)
                }
            }
            .listener(
                onSuccess = { _, result ->
                    val loadedKey = result.memoryCacheKey
                    if (loadedKey != null) {
                        lastLoadedKey[0] = loadedKey
                    }
                },
            )
            .build()
    }
}
