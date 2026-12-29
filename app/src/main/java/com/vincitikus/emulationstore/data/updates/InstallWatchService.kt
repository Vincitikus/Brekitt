package com.vincitikus.emulationstore.data.updates

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.vincitikus.emulationstore.EmulationStoreApp
import com.vincitikus.emulationstore.MainActivity
import com.vincitikus.emulationstore.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app running while [InstallQueue] waits for an app store: Android freezes an app that
 * is not in front, and it would then not see that the emulator has arrived.
 */
class InstallWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val queue = (application as EmulationStoreApp).container.installQueue
        show(queue.state.value)
        scope.launch { queue.state.collect { if (it != null && !it.finished) show(it) } }
        return START_NOT_STICKY
    }

    private fun show(state: InstallQueueState?) {
        val title = state?.let { getString(R.string.queue_title, it.index + 1, it.items.size) } ?: getString(R.string.emulators_title)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, EmulationStoreApp.DownloadChannel)
            .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title).setContentText(state?.current?.app?.name)
            .setContentIntent(open).setOngoing(true).setSilent(true).build()
        runCatching {
            ServiceCompat.startForeground(this, NotificationId, notification, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }.onFailure { stopSelf() }
    }

    /** Android ends this kind of service after some hours. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NotificationId = 7301
        private const val BackId = 7303

        /** Asks the person to come back, for a device on which the app cannot bring itself to the front. */
        fun askBack(context: Context, name: String) {
            val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, EmulationStoreApp.InstallChannel)
                .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(context.getString(R.string.emulators_title))
                .setContentText(context.getString(R.string.queue_tap, name)).setContentIntent(open).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(BackId, notification) }
        }

        fun isBack(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(BackId)
    }
}
