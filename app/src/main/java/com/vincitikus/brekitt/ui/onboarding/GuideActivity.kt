package com.vincitikus.brekitt.ui.onboarding

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.addCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.vincitikus.brekitt.BrekittApp
import com.vincitikus.brekitt.MainActivity
import com.vincitikus.brekitt.data.bridge.GuideService
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.AppLocale
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.AppBackdrop
import com.vincitikus.brekitt.ui.components.LocalControllerStyle
import com.vincitikus.brekitt.ui.theme.BrekittTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The guide beside Android's settings. A window of its own, because Android never shows the home
 * screen in a split screen, and the app can be that.
 */
class GuideActivity : ComponentActivity() {
    private val container get() = (application as BrekittApp).container

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase, (newBase.applicationContext as BrekittApp).container.settings.current.prefs.language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val guide = container.guide
        // Listening before the guide starts, so that its first page is not missed.
        lifecycleScope.launch { guide.pages.collect { pages -> pages.any(::openBeside) } }
        if (savedInstanceState == null) guide.start()
        GuideService.start(this)
        lifecycleScope.launch {
            guide.active.first { !it }
            // Stays until the app covers the whole screen, or Android's settings would do so for a moment.
            if (container.settings.current.prefs.setupJustDone) delay(CoveredWithinMs)
            finish()
        }
        onBackPressedDispatcher.addCallback(this) {
            guide.stop()
            startActivity(Intent(this@GuideActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        setContent {
            val settings by container.settings.settings.collectAsState()
            val state by guide.state.collectAsState()
            BrekittTheme(settings.prefs.textPercent, settings.prefs.theme) {
                CompositionLocalProvider(LocalContainer provides container, LocalControllerStyle provides settings.prefs.controllerStyle) {
                    AppBackdrop()
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                        state?.let { now -> GuideBeside(now, guide::type, guide::delete) { lifecycleScope.launch { guide.openPage() } } }
                    }
                }
            }
        }
    }

    /** Left half way before and opened again: this window comes back alone, without Android's page beside it. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lifecycleScope.launch {
            // Android has to be done bringing this window back, or it puts its page beside the one from before.
            withResumed { }
            delay(SettledAfterMs)
            container.guide.start()
        }
    }

    override fun onStart() {
        super.onStart()
        container.guide.inView.value = true
    }

    override fun onStop() {
        container.guide.inView.value = false
        super.onStop()
    }

    /**
     * Opens one of Android's pages in the other half of the screen, where the device can do that. In a window of its own:
     * settings that are open already come back with the app that was last beside them, and not beside this one.
     */
    private fun openBeside(page: Intent): Boolean = runCatching {
        startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
    }.onFailure { AppLog.warn("Guide", "${page.action} did not open", it) }.isSuccess

    private companion object {
        const val CoveredWithinMs = 5_000L
        const val SettledAfterMs = 1_500L
    }
}
