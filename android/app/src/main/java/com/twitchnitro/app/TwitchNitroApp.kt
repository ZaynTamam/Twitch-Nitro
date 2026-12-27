package com.twitchnitro.app

import android.app.Application
import android.os.Build
import android.os.StrictMode
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.twitchnitro.app.data.CrashLogManager
import com.twitchnitro.app.data.NitroRepository
import com.twitchnitro.app.perf.StartupProfiler
import com.twitchnitro.app.ui.components.LiveThumbnailDiskCacheBypassInterceptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

class TwitchNitroApp : Application(), SingletonImageLoader.Factory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val repository: NitroRepository by lazy {
        StartupProfiler.measure("NitroRepository.<init>") {
            NitroRepository(applicationContext)
        }
    }

    override fun onCreate() {
        StartupProfiler.markAppOnCreateStart()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .penaltyLog()
                    .build(),
            )
        }
        super.onCreate()
        CrashLogManager.installUncaughtExceptionHandler(
            context = applicationContext,
            appVersion = BuildConfig.VERSION_NAME,
        )
        // Pre-warm AppSettingsStore + Rust FFI off the main thread while Activity & Compose initialize.
        appScope.launch {
            repository.prewarmStartup()
        }
        StartupProfiler.mark("Application.onCreate end")
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(LiveThumbnailDiskCacheBypassInterceptor())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_emotes").toOkioPath())
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
