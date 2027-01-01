package com.vincitikus.brekitt

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Bundle
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.vincitikus.brekitt.data.art.artFrom
import com.vincitikus.brekitt.data.art.forgetArt
import com.vincitikus.brekitt.data.library.CoverWorker
import com.vincitikus.brekitt.data.library.LibrarySyncWorker
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.data.util.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class BrekittApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AppLog.start(this)
        registerActivityLifecycleCallbacks(ScreenLog)
        container = AppContainer(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(DownloadChannel, getString(R.string.downloads_title), NotificationManager.IMPORTANCE_LOW),
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(InstallChannel, getString(R.string.emulators_title), NotificationManager.IMPORTANCE_HIGH),
        )
        // Pick up a queue that was interrupted when the app was last closed.
        container.downloads.startWorker()
        container.pads.watch()
        container.ownPads.watch(container.players::hereForOwnPads)
        LibrarySyncWorker.schedule(this)
        // Where versions up to 0.5.2 kept covers, in their full size.
        container.appScope.launch(Dispatchers.IO) { cacheDir.resolve("covers").deleteRecursively() }
        // At every start with a library, after every sync, and when the user switches it on.
        container.appScope.launch {
            combine(container.settings.settings, container.sync.state, container.library.library) { settings, sync, library ->
                // Also with every console a sync finds, so that much of the art is there when setup ends.
                listOf(settings.prefs.autoCovers && !library?.games.isNullOrEmpty(), settings.prefs.lastSyncAt, sync.running, library?.systems?.size)
            }.distinctUntilChanged().collect { if (it.first() == true) CoverWorker.schedule(this@BrekittApp) }
        }
        AppLog.info("App", "App ready")
    }

    override fun onLowMemory() {
        super.onLowMemory()
        AppLog.warn("App", "The system reports low memory")
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Only the levels that say something: the screen went away, or the system is short of memory.
        when {
            level == TRIM_MEMORY_UI_HIDDEN -> AppLog.info("App", "App is no longer on screen")
            level >= TRIM_MEMORY_BACKGROUND -> AppLog.warn("App", "In the background and the system is short of memory (level $level): the app may be closed")
            else -> AppLog.warn("App", "The system is short of memory while the app is running (level $level)")
        }
    }

    /** Notes when the screen opens and closes, so the log shows what the app was doing when it stopped. */
    private object ScreenLog : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
            AppLog.info("App", "${activity.localClassName} created" + if (savedInstanceState != null) " (restored)" else "")

        override fun onActivityStarted(activity: Activity) = AppLog.info("App", "${activity.localClassName} shown")
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = AppLog.info("App", "${activity.localClassName} hidden")
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) =
            AppLog.info("App", "${activity.localClassName} closed" + if (activity.isFinishing) " (finished)" else " (by the system or a configuration change)")
    }

    /** Pictures come from the app's own store, which loads them through its HTTP client, so a signed-in server gets its credentials. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .artFrom { container.art }
            .crossfade(true)
            .build()
            .also { loader -> container.art.onChanged = loader::forgetArt }

    companion object {
        const val DownloadChannel = "downloads"
        const val InstallChannel = "installs"
    }
}
