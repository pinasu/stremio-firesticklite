package com.stremio.mobile

import android.app.Application
import android.content.Context
import com.stremio.mobile.di.AppContainer
import coil3.SingletonImageLoader
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import okhttp3.OkHttpClient
import okhttp3.Dns
import java.net.InetAddress
import okio.Path.Companion.toPath

import timber.log.Timber
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.posthog.android.PostHogAndroid
import com.posthog.android.PostHogAndroidConfig

class CrashlyticsTree : Timber.Tree() {
    private val emailRegex = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val passwordRegex = Regex("(?i)(password|token|apiKey|api_key|secret|auth|bearer|pass)\\s*[:=]\\s*[^&\\s]+")
    private val bearerRegex = Regex("(?i)Bearer\\s+[^&\\s]+")

    private fun sanitize(message: String): String {
        var sanitized = message
        sanitized = emailRegex.replace(sanitized, "[EMAIL_REDACTED]")
        sanitized = passwordRegex.replace(sanitized, "$1=[REDACTED]")
        sanitized = bearerRegex.replace(sanitized, "Bearer [REDACTED]")
        return sanitized
    }

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        if (priority == android.util.Log.VERBOSE || priority == android.util.Log.DEBUG) {
            return
        }
        val crashlytics = FirebaseCrashlytics.getInstance()
        val sanitizedMessage = sanitize((tag?.let { "[$it] " } ?: "") + message)
        crashlytics.log(sanitizedMessage)
        if (t != null) {
            val sanitizedThrowable = if (t.message != null) {
                val sanitizedMsg = sanitize(t.message!!)
                if (sanitizedMsg != t.message) {
                    val wrapped = Throwable(sanitizedMsg, t.cause)
                    wrapped.stackTrace = t.stackTrace
                    wrapped
                } else t
            } else t
            crashlytics.recordException(sanitizedThrowable)
        }
    }
}

class MainApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        if (BuildConfig.TELEMETRY_ENABLED) {
            Timber.plant(CrashlyticsTree())
        }
        try {
            android.system.Os.setenv("TMPDIR", cacheDir.absolutePath, true)
        } catch (e: Exception) {
            Timber.e(e, "Failed to set TMPDIR environment variable")
        }
        container = AppContainer(this)
        // Telemetry is compiled out of the Fire TV build (TELEMETRY_ENABLED=false): Crashlytics stays
        // disabled whatever the stored preference says and PostHog is never initialized.
        val analyticsEnabled = BuildConfig.TELEMETRY_ENABLED && container.authRepository.isAnalyticsEnabled()
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(analyticsEnabled)

        if (BuildConfig.TELEMETRY_ENABLED && BuildConfig.POSTHOG_API_KEY.isNotEmpty()) {
            val posthogConfig = PostHogAndroidConfig(
                apiKey = BuildConfig.POSTHOG_API_KEY,
                host = BuildConfig.POSTHOG_HOST
            ).apply {
                captureApplicationLifecycleEvents = true
                captureScreenViews = true
                sessionReplay = false
                sessionReplayConfig.maskAllTextInputs = true
                sessionReplayConfig.maskAllImages = true
                optOut = !analyticsEnabled
            }
            PostHogAndroid.setup(this, posthogConfig)
        }

    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The system is short on memory, or the UI went to the background: decoded images are the
        // easiest memory to give back (they are reloaded from the disk cache when needed).
        if (level >= TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_UI_HIDDEN) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
                .onFailure { Timber.w(it, "Failed to clear the image memory cache") }
        }
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            // RGB_565 halves the memory of opaque images (posters, backdrops).
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder()
                    // Fire TV Stick Lite (1 GB RAM): keep decoded posters to a small share of the heap.
                    .maxSizePercent(context, 0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache").absolutePath.toPath())
                    .maxSizeBytes(1024L * 1024L * 80L) // 80 MB: the Fire TV Stick Lite has ~8 GB of storage
                    .build()
            }
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = {
                            OkHttpClient.Builder()
                                .dns(object : Dns {
                                    override fun lookup(hostname: String): List<InetAddress> {
                                        return Dns.SYSTEM.lookup(hostname).sortedBy { it is java.net.Inet6Address }
                                    }
                                })
                                .build()
                        }
                    )
                )
            }
            .build()
    }
}
