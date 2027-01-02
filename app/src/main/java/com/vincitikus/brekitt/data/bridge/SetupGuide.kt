package com.vincitikus.brekitt.data.bridge

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.RequiresApi
import com.vincitikus.brekitt.data.bridge.Bridge.Companion.onWifi
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.util.AppLog
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the person has to do next in Android's settings. */
enum class GuideStep {
    /** Wireless Debugging needs a Wi-Fi connection. */
    Wifi,
    /** Level 1: tap Build number seven times. */
    SecretMenu,
    /** Level 2: turn on Wireless Debugging and open the code. */
    Switch,
    /** Level 2: type the code. */
    Code,
    /** Brekitt allows itself the rest. */
    Working,
}

data class GuideState(val step: GuideStep, val typed: String = "", /** The last code did not work. */ val again: Boolean = false, /** Wireless Debugging is on. */ val on: Boolean = false)

/** What the guide sees of the device; tests put a stand-in in its place. */
interface GuidePlace {
    fun onWifi(): Boolean
    fun developerOptions(): Boolean
    fun switchedOn(): Boolean
    /** Tells the port Android waits for a code on, and -1 once it no longer does, until the returned function is called. */
    fun watchPairing(onPort: (Int) -> Unit): () -> Unit
    suspend fun pair(port: Int, code: String): Boolean
    /** Gives the app its rights. Android may close the app for it and opens it again. */
    suspend fun giveRights()
    /** Android's pages for a step, the best one first. */
    fun pagesFor(step: GuideStep): List<Intent>
}

/** Leads through the two levels of the setup beside Android's settings, and sees for itself when each part is done. */
class SetupGuide(
    private val place: GuidePlace,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val checkEveryMs: Long = 300,
) {
    private val _state = MutableStateFlow<GuideState?>(null)
    /** Null while the guide is not shown. */
    val state: StateFlow<GuideState?> = _state.asStateFlow()

    private val _active = MutableStateFlow(false)
    /** True from [start] until the rights are given or the person gives up. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _pages = MutableSharedFlow<List<Intent>>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** What to open beside the app: the first one the device takes. */
    val pages: SharedFlow<List<Intent>> = _pages.asSharedFlow()

    /** Whether the person sees the guide; when not, a notification takes its place. */
    val inView = MutableStateFlow(true)

    private var job: Job? = null
    private val port = MutableStateFlow(-1)

    @Synchronized
    fun start() {
        if (job?.isActive == true) {
            // Left half way before. The guide goes on where it was, and needs its page beside it again.
            scope.launch { if (_state.value?.step?.let { it != GuideStep.Code && it != GuideStep.Working } == true) openPage() }
            return
        }
        port.value = -1
        _active.value = true
        job = scope.launch {
            var without = MostWithout
            var away = 0L
            val stopWatching = place.watchPairing { port.value = it }
            try {
                while (true) {
                    val now = _state.value
                    // Given up half way: its notification would come up over a game much later.
                    away = if (inView.value || now?.step == GuideStep.Working) 0 else away + checkEveryMs
                    if (away > AwayForMs) { _active.value = false; break }
                    // Wi-Fi that is only gone for a moment does not change the page.
                    without = if (place.onWifi()) 0 else without + 1
                    if (now?.step != GuideStep.Working) {
                        val step = when {
                            without >= MostWithout || (without > 0 && now?.step == GuideStep.Wifi) -> GuideStep.Wifi
                            !place.developerOptions() -> GuideStep.SecretMenu
                            port.value > 0 -> GuideStep.Code
                            else -> GuideStep.Switch
                        }
                        if (now?.step != step) go(step, now)
                        if (step == GuideStep.Switch) place.switchedOn().let { on -> _state.update { if (it?.step == step) it.copy(on = on) else it } }
                    }
                    delay(checkEveryMs)
                }
            } finally {
                stopWatching()
                _state.value = null
            }
        }
    }

    private suspend fun go(step: GuideStep, before: GuideState?) {
        AppLog.info(Tag, "Next: $step")
        _state.value = GuideState(step, again = before?.again == true && step == GuideStep.Switch)
        // The code is shown on the page that is open already, and closing it leads back there.
        if (step != GuideStep.Code && before?.step != GuideStep.Code) openPage()
    }

    /** Opens Android's page for this step again. */
    suspend fun openPage() { _state.value?.let { _pages.emit(place.pagesFor(it.step)) } }

    fun type(digit: Char) {
        var full: String? = null
        _state.update { now ->
            full = null
            if (now?.step != GuideStep.Code || now.typed.length >= CodeLength) return@update now
            now.copy(typed = now.typed + digit, again = false).also { full = it.typed.takeIf { code -> code.length == CodeLength } }
        }
        full?.let(::finish)
    }

    /** The whole code at once, typed into the notification. */
    fun enter(code: String) {
        val digits = code.filter(Char::isDigit)
        if (_state.value?.step != GuideStep.Code) return
        if (digits.length == CodeLength) finish(digits) else _state.update { it?.copy(typed = "", again = true) }
    }

    fun delete() = _state.update { it?.copy(typed = it.typed.dropLast(1)) }

    private fun finish(code: String) {
        val at = port.value
        _state.value = GuideState(GuideStep.Working, code)
        scope.launch {
            if (!place.pair(at, code)) {
                // Android closes its window after a wrong code; the loop sees that and goes back a step.
                _state.value = GuideState(GuideStep.Code, again = true)
                return@launch
            }
            runCatching {
                // Saved first: Android may close the app the moment it has its rights.
                settings.updatePrefs { it.copy(setupJustDone = true) }
                place.giveRights()
            }.onSuccess { stop() }.onFailure {
                settings.updatePrefs { prefs -> prefs.copy(setupJustDone = false) }
                AppLog.warn(Tag, "The rights could not be given", it)
                port.value = -1
                _state.value = GuideState(GuideStep.Code, again = true)
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        _active.value = false
    }

    private companion object {
        const val CodeLength = 6
        /** Looks without Wi-Fi before it counts as missing. */
        const val MostWithout = 12
        const val AwayForMs = 10 * 60_000L
        const val Tag = "Guide"
    }
}

@RequiresApi(Build.VERSION_CODES.R)
class DeviceGuidePlace(private val context: Context, private val bridge: Bridge) : GuidePlace {
    override fun onWifi() = context.onWifi()

    override fun developerOptions() = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    override fun switchedOn() = bridge.switchedOn

    override fun watchPairing(onPort: (Int) -> Unit): () -> Unit {
        val watch = AdbMdns(context, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, port -> onPort(port) }
        watch.start()
        return { runCatching { watch.stop() } }
    }

    override suspend fun pair(port: Int, code: String) = bridge.pair(port, code)

    override suspend fun giveRights() {
        val me = context.packageName
        // All in one go that runs by itself, as Android can close the app in the middle of it. What "ready" stands for comes after
        // everything else. Closing Wireless Debugging ends all that runs through it, so that is the very last.
        val all = listOfNotNull(
            "cmd deviceidle whitelist +$me",
            "pm grant $me android.permission.POST_NOTIFICATIONS".takeIf { Build.VERSION.SDK_INT >= 33 },
            "pm grant $me android.permission.BLUETOOTH_CONNECT".takeIf { Build.VERSION.SDK_INT >= 31 },
            "appops set --uid $me MANAGE_EXTERNAL_STORAGE allow",
            "pm grant $me android.permission.WRITE_SECURE_SETTINGS",
            // Time for the app to see that it worked.
            "sleep 2", "appops set $me REQUEST_INSTALL_PACKAGES allow", "sleep 1",
            // Over the whole screen again.
            "am start --windowingMode 1 -n $me/com.vincitikus.brekitt.MainActivity",
            "sleep 3", "settings put global ${Bridge.WirelessDebugging} 0",
        ).joinToString("; ")
        // Android hangs up on what is in the background as soon as the command ends, often before it gets away by itself.
        bridge.run(listOf("trap '' HUP; setsid nohup sh -c '$all' >/dev/null 2>&1 & sleep 1; echo started"))
        withTimeoutOrNull(RightsWithinMs) { while (!bridge.ready) delay(100) } ?: error("Android kept the rights to itself")
    }

    override fun pagesFor(step: GuideStep): List<Intent> = when (step) {
        GuideStep.Wifi -> listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
        GuideStep.SecretMenu -> listOf(marked(Settings.ACTION_DEVICE_INFO_SETTINGS, "build_number"), Intent(Settings.ACTION_SETTINGS))
        GuideStep.Switch -> listOfNotNull(
            // What a long press on the Wireless Debugging tile opens. Xiaomi's settings crash on it.
            Intent(TilePage).setPackage(SettingsApp).putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(SettingsApp, WirelessTile))
                .takeIf { Build.BRAND.lowercase() !in Xiaomi && it.resolveActivity(context.packageManager) != null },
            marked(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "toggle_adb_wireless"),
        )
        GuideStep.Code, GuideStep.Working -> emptyList()
    }

    /** A page of Android's settings with one of its lines highlighted. */
    private fun marked(action: String, line: String) = Intent(action).putExtra(LineKey, line).putExtra(":settings:show_fragment_args", Bundle().apply { putString(LineKey, line) })

    private companion object {
        const val RightsWithinMs = 15_000L
        const val SettingsApp = "com.android.settings"
        const val TilePage = "android.service.quicksettings.action.QS_TILE_PREFERENCES"
        const val WirelessTile = "com.android.settings.development.qstile.DevelopmentTiles\$WirelessDebugging"
        const val LineKey = ":settings:fragment_args_key"
        val Xiaomi = setOf("xiaomi", "redmi", "poco")
    }
}
