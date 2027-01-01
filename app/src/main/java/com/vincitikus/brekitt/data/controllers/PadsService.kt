package com.vincitikus.brekitt.data.controllers

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.vincitikus.brekitt.BrekittApp
import com.vincitikus.brekitt.MainActivity
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.AppLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Keeps the app running during a game with [OwnPads] or [PlayerLights], for vibration and lights and for controllers that connect in the middle of it. */
class PadsService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as BrekittApp).container
        val words = AppLocale.wrap(this, container.settings.current.prefs.language)
        val open = PendingIntent.getActivity(this, 4, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, BrekittApp.DownloadChannel)
            .setSmallIcon(android.R.drawable.stat_notify_more).setContentTitle(words.getString(R.string.pads_title)).setContentIntent(open).setOngoing(true).setSilent(true).build()
        runCatching {
            ServiceCompat.startForeground(this, NotificationId, notification, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }.onFailure { stopSelf(); return START_NOT_STICKY }
        if (watching == null) watching = scope.launch { combine(container.ownPads.active, container.playerLights.on) { own, lights -> own || lights }.first { !it }; stopSelf() }
        return START_NOT_STICKY
    }

    /** Android ends this kind of service after some hours. The controllers go on without it. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NotificationId = 7306

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, PadsService::class.java)) }
                .onFailure { AppLog.warn("Own controllers", "The app could not be kept awake", it) }
        }
    }
}
