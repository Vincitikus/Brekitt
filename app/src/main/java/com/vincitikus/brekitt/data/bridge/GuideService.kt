package com.vincitikus.brekitt.data.bridge

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import com.vincitikus.brekitt.BrekittApp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.AppLocale
import com.vincitikus.brekitt.ui.onboarding.GuideActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps the app running while the person is in Android's settings. On a device that shows them over
 * the whole screen, the next step comes as a notification, and the code is typed right into it.
 */
class GuideService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private val container get() = (application as BrekittApp).container
    private val words: Context by lazy { AppLocale.wrap(this, container.settings.current.prefs.language) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val guide = container.guide
        runCatching {
            ServiceCompat.startForeground(
                this, NotificationId, base(BrekittApp.DownloadChannel, R.string.guide_row).setOngoing(true).setSilent(true).build(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        }.onFailure { AppLog.warn("Guide", "The app could not be kept awake", it) }
        intent?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(CodeKey)?.let { guide.enter(it.toString()) }
        if (watching == null) watching = scope.launch {
            launch {
                guide.active.first { !it }
                stopSelf()
            }
            combine(guide.state, guide.inView) { state, inView -> state.takeUnless { inView || it?.step == GuideStep.Working } }.collectLatest { if (it == null) notifications.cancel(StepId) else show(it) }
        }
        return START_NOT_STICKY
    }

    private val notifications get() = getSystemService(NotificationManager::class.java)

    private fun base(channel: String, title: Int) = NotificationCompat.Builder(this, channel)
        .setSmallIcon(android.R.drawable.stat_notify_more).setContentTitle(words.getString(title))
        .setContentIntent(PendingIntent.getActivity(this, 2, Intent(this, GuideActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))

    private fun show(state: GuideState) {
        val (title, text) = when (state.step) {
            GuideStep.Wifi -> R.string.guide_wifi to words.getString(R.string.guide_wifi_text)
            GuideStep.SecretMenu -> R.string.guide_build_number to words.getString(R.string.guide_hidden)
            GuideStep.Switch -> R.string.guide_cheat_code to listOf(R.string.guide_switch, R.string.guide_allow, R.string.guide_pair).withIndex().joinToString("\n") { "${it.index + 1}. ${words.getString(it.value)}" }
            GuideStep.Code -> R.string.guide_type to words.getString(if (state.again) R.string.guide_again else R.string.guide_cheat_code)
            GuideStep.Working -> return
        }
        val step = base(BrekittApp.InstallChannel, title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setPriority(NotificationCompat.PRIORITY_HIGH)
        if (state.step == GuideStep.Code) {
            // Android writes the code into the intent, so this one has to stay open to changes.
            val answer = PendingIntent.getForegroundService(
                this, 3, Intent(this, GuideService::class.java), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
            )
            val label = words.getString(R.string.guide_type)
            step.addAction(NotificationCompat.Action.Builder(0, label, answer).addRemoteInput(RemoteInput.Builder(CodeKey).setLabel(label).build()).build())
        }
        // Taken away first, so that every step pops up anew.
        notifications.cancel(StepId)
        runCatching { notifications.notify(StepId, step.build()) }
    }

    /** Android ends this kind of service after some hours. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        notifications.cancel(StepId)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NotificationId = 7304
        private const val StepId = 7305
        private const val CodeKey = "code"

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, GuideService::class.java)) }
                .onFailure { AppLog.warn("Guide", "The app could not be kept awake", it) }
        }
    }
}
