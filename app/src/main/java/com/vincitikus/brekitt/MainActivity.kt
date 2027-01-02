package com.vincitikus.brekitt

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import com.vincitikus.brekitt.data.settings.ControllerStyle
import com.vincitikus.brekitt.data.updates.InstallRequest
import com.vincitikus.brekitt.data.updates.InstallWatchService
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.components.AppBackdrop
import com.vincitikus.brekitt.ui.components.DeviceButtons
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.vincitikus.brekitt.ui.AppLocale
import com.vincitikus.brekitt.ui.AppNavHost
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.LocalControllerConnected
import com.vincitikus.brekitt.ui.components.LocalControllerStyle
import com.vincitikus.brekitt.ui.components.LocalPad
import com.vincitikus.brekitt.ui.components.LocalPadKeys
import com.vincitikus.brekitt.ui.components.OpenPopups
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadKeys
import com.vincitikus.brekitt.ui.components.RightStick
import com.vincitikus.brekitt.ui.components.leaveTouchMode
import com.vincitikus.brekitt.ui.theme.BrekittTheme
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container get() = (application as BrekittApp).container
    private val controllerConnected = mutableStateOf(false)
    private val pad = MutableSharedFlow<PadButton>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The one place gamepad keys are translated, shared with the popups, which are windows of their own. */
    private val padKeys = PadKeys(
        style = { container.settings.current.prefs.controllerStyle },
        play = { container.feedback.play(it) },
        emit = { pad.tryEmit(it) },
        deviceSwapped = { deviceSwapped },
        log = { AppLog.info("Pad", it) },
        from = { container.pads.press(it) },
        pulls = { container.pads.pull(it) },
    )

    /** The Home button, pressed while the app is the home screen and already in front. */
    private val homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Whether the device's own button mode already swaps A/B, read again every time the app comes to the front. */
    private var deviceSwapped = false

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshController()
        override fun onInputDeviceRemoved(deviceId: Int) {
            // A pad that goes while its stick is pushed never says that it was let go.
            RightStick.release()
            refreshController()
        }
        override fun onInputDeviceChanged(deviceId: Int) = refreshController()
    }

    override fun attachBaseContext(newBase: Context) {
        val language = (newBase.applicationContext as BrekittApp).container.settings.current.prefs.language
        super.attachBaseContext(AppLocale.wrap(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the system bars get light icons whatever the device theme is.
        val bars = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        getSystemService(InputManager::class.java).registerInputDeviceListener(deviceListener, null)
        refreshController()
        // The guided setup allows them without a question.
        if (container.settings.current.prefs.onboarded || !container.bridge.supported) askForNotifications()
        deviceSwapped = DeviceButtons.swapped(this)
        // Until setup is done, the layout follows the mode the device is in.
        if (savedInstanceState == null && !container.settings.current.prefs.onboarded && deviceSwapped) {
            lifecycleScope.launch { container.settings.updatePrefs { it.copy(controllerStyle = ControllerStyle.Nintendo) } }
        }

        // A new language needs the screens rebuilt with the new strings.
        lifecycleScope.launch {
            container.settings.settings.map { it.prefs.language }.distinctUntilChanged().drop(1).collect {
                AppLocale.apply(this@MainActivity, it)
                recreate()
            }
        }

        lifecycleScope.launch { container.installQueue.requests.collect(::answer) }

        setContent {
            val settings by container.settings.settings.collectAsState()
            BrekittTheme(settings.prefs.textPercent, settings.prefs.theme) {
                val night = Neon.Night
                // Behind everything the app draws, seen for a moment when the screen turns or a keyboard opens.
                LaunchedEffect(night) { window.setBackgroundDrawable(night.toArgb().toDrawable()) }
                CompositionLocalProvider(
                    LocalContainer provides container,
                    LocalControllerConnected provides controllerConnected.value,
                    LocalControllerStyle provides settings.prefs.controllerStyle,
                    LocalPad provides pad,
                    LocalPadKeys provides padKeys,
                ) {
                    // Behind the system bars too, so nothing cuts the waves off.
                    AppBackdrop()
                    Box(Modifier.fillMaxSize()
                            // The bottom is left to the screens: the button hints sit right above the system bar.
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                            // The keyboard pushes the app up instead of covering it, and lets it down again when it closes.
                            .imePadding()) {
                        AppNavHost(homePresses = homePresses)
                        com.vincitikus.brekitt.ui.settings.UpdatePrompt()
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        deviceSwapped = DeviceButtons.swapped(this)
        AppLog.info("Pad", "Device buttons: ${DeviceButtons.describe(this)}, swapped=$deviceSwapped, layout=${container.settings.current.prefs.controllerStyle}")
        container.feedback.setForeground(true)
        container.installed.refresh()
        container.sync.startOnOpen()
        lifecycleScope.launch { container.steam.refresh(force = false) }
    }

    override fun onResume() {
        super.onResume()
        timesInFront++
        container.installQueue.inFront.value = true
        InstallWatchService.isBack(this)
        // Not in onStart: an emulator that closes at once never hides this app, only pauses it.
        container.playTimes.returned()
        container.earlyClose.returned()
        container.ownPads.returned()
        container.playerLights.returned()
        // Android's installer is only a window over this app, too.
        container.installer.cameBack()
    }

    private var timesInFront = 0

    override fun onPause() {
        container.installQueue.inFront.value = false
        container.ownPads.left()
        container.playerLights.left()
        super.onPause()
    }

    /** Opens the page an emulator is installed from on top of this app, and closes it again once the emulator is here. */
    private suspend fun answer(request: InstallRequest) {
        when (request) {
            // As part of this app's own task, so that Back leads here and the page can be closed from here.
            is InstallRequest.Open -> request.pages.any { page -> runCatching { @Suppress("DEPRECATION") startActivityForResult(page, InstallPage) }.isSuccess }
            is InstallRequest.ComeBack -> {
                if (container.installQueue.inFront.value) return
                val before = timesInFront
                AppLog.info("Installs", "${request.name ?: "Android's leave"} has arrived; closing the page")
                finishActivity(InstallPage)
                delay(ComeBackMs)
                // Counted, because Android's next question may already be on top again.
                if (timesInFront != before) return
                runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
                delay(ComeBackMs)
                if (timesInFront == before) request.name?.let { InstallWatchService.askBack(this, it) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Coming back from a game leaves the screen it was started from; a press from inside the app goes to the first screen.
        if (intent.hasCategory(Intent.CATEGORY_HOME) && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) homePresses.tryEmit(Unit)
    }

    override fun onStop() {
        // A release that happens while another app is in front never arrives here.
        padKeys.reset()
        container.feedback.setForeground(false)
        super.onStop()
    }

    override fun onDestroy() {
        getSystemService(InputManager::class.java).unregisterInputDeviceListener(deviceListener)
        super.onDestroy()
    }

    /** Gamepad buttons are translated by [PadKeys], so every screen works with a controller. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = padKeys.onKey(event, { OpenPopups.misses(null, it) || super.dispatchKeyEvent(it) }) { window.decorView.leaveTouchMode() }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        padKeys.onMotion(event)
        return super.dispatchGenericMotionEvent(event)
    }

    private fun refreshController() {
        controllerConnected.value = InputDevice.getDeviceIds().any { id ->
            val sources = InputDevice.getDevice(id)?.sources ?: 0
            sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
                sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
        }
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private companion object {
        const val InstallPage = 7302
        const val ComeBackMs = 900L
    }
}
