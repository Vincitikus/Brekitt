package com.vincitikus.brekitt.data.controllers

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.input.InputManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class PadLink { BuiltIn, Bluetooth, Wired }

/** A connected controller. [id] stays the same while it is connected, also among several of the same kind. */
data class Pad(
    val id: String, val descriptor: String, val deviceId: Int, val name: String, val link: PadLink,
    val battery: Int? = null, val vendor: Int = 0, val product: Int = 0, val number: Int = 0,
    /** The analog axes it has, by Android's numbers. */
    val axes: Set<Int> = emptySet(),
    /** Its place among everything with sticks or buttons in Android's own list, from 0. */
    val port: Int = 0,
    /** Whether Android calls its buttons what is written on them, where A is on the right as Nintendo has it. */
    val byName: Boolean = false,
    /** Whether its triggers are buttons too, or only axes. */
    val triggerKeys: Boolean = true,
    /** Whether its triggers were seen moving an axis. Having one is no proof: some handhelds replace a controller by a copy whose axes stay still. */
    val movingTriggers: Boolean = false,
) {
    /** What fits on a card: "Xbox Wireless Controller" is "Xbox" there. */
    val shortName: String
        get() = name.removeSuffix(" Controller").removeSuffix(" Wireless").trim().let { if (it.length < 3 || it == "Pro" || it == "Wireless") name else it }
}

/** Everyone who is connected, and who plays. */
data class PadsState(val pads: List<Pad> = emptyList(), val lineup: Lineup = Lineup()) {
    fun pad(id: String?): Pad? = pads.firstOrNull { it.id == id }
    val builtIn: Set<String> get() = pads.filter { it.link == PadLink.BuiltIn }.mapTo(HashSet()) { it.id }
    /** The controllers a game gets, the first one Player 1. */
    val forGame: List<Pad> get() = lineup.forGame.mapNotNull(::pad)
}

/** Learns whose triggers move an axis, and not only send a button. [moving] has the descriptors of the controllers. */
class TriggerHabits(moving: Set<String> = emptySet()) {
    var moving: Set<String> = moving
        private set
    /** Those whose trigger went down and whose axis was not seen moving since. */
    private val waiting = HashSet<String>()

    /** A trigger went down as a button. The axis may come after it, so only the next press tells. Returns whether [moving] changed. */
    fun pressed(pad: String): Boolean {
        if (waiting.add(pad) || pad !in moving) return false
        moving = moving - pad
        return true
    }

    fun pulled(pad: String): Boolean {
        waiting -= pad
        if (pad in moving) return false
        moving = moving + pad
        return true
    }
}

/** Keeps track of the controllers that come and go, and of which player each one is. */
class Pads(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val read: (Set<Int>) -> List<Pad> = { connectedPads(context, it) },
) {
    private val kept = context.getSharedPreferences("controllers", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(PadsState(lineup = remembered()))
    val state: StateFlow<PadsState> = _state.asStateFlow()

    private val _pressed = MutableSharedFlow<Int>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** The device id of every controller a button is pressed on. */
    val pressed: SharedFlow<Int> = _pressed.asSharedFlow()
    fun press(event: KeyEvent) {
        _pressed.tryEmit(event.deviceId)
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R2) event.device?.descriptor?.let { learn(triggers.pressed(it)) }
        val device = event.device?.takeIf { it.vendorId == Nintendo } ?: return
        val byName = rightIsA(event.scanCode, event.keyCode) ?: return
        val key = byNameKey(device.productId)
        if (kept.contains(key) && kept.getBoolean(key, false) == byName) return
        kept.edit().putBoolean(key, byName).apply()
        refresh()
    }

    private val triggers = TriggerHabits(kept.getStringSet(MovingKey, null).orEmpty())
    /** A trigger of the controller with Android's number [deviceId] moved its axis. */
    fun pull(deviceId: Int) { InputDevice.getDevice(deviceId)?.descriptor?.let { learn(triggers.pulled(it)) } }
    private fun learn(changed: Boolean) {
        if (!changed) return
        kept.edit().putStringSet(MovingKey, triggers.moving.toSet()).apply()
        AppLog.info(Tag, "Triggers with a moving axis: ${triggers.moving.size}")
        refresh()
    }

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) { arrived += deviceId; refresh() }
        override fun onInputDeviceRemoved(deviceId: Int) = refresh()
        override fun onInputDeviceChanged(deviceId: Int) = refresh()
    }

    /** What connected while the app was running, which a device's own controls never do. */
    @Volatile private var arrived: Set<Int> = emptySet()
    /** Devices that are no controllers of the person's, by Android's id. */
    @Volatile var ignored: Set<Int> = emptySet()
    @Volatile private var held = false

    /** While [on], controllers that come and go are not looked at yet. */
    fun hold(on: Boolean) { held = on; if (!on) refresh() }

    /** From the main thread. */
    fun watch() {
        context.getSystemService(InputManager::class.java).registerInputDeviceListener(listener, null)
        refresh()
    }

    /** A controller that went away: who was there then, and its place. */
    private class Left(val name: String, val at: Int, val stayed: Set<String>, val time: Long)
    private val lately = ArrayList<Left>()
    /** When each controller came. */
    private val came = HashMap<String, Long>()

    /** [now] with every controller that only changed its id back in its place. */
    private fun backInPlace(before: PadsState, now: PadsState): Lineup {
        val time = SystemClock.elapsedRealtime()
        lately.removeAll { time - it.time > ComesBackWithinMs }
        val ids = now.pads.mapTo(HashSet(), Pad::id)
        for (pad in before.pads) if (pad.id !in ids && pad.link != PadLink.BuiltIn) {
            val at = before.lineup.players.indexOf(pad.id)
            if (at >= 0) lately += Left(pad.name, at, before.pads.mapTo(HashSet(), Pad::id) - pad.id, time)
        }
        val known = before.pads.mapTo(HashSet(), Pad::id)
        for (pad in now.pads) if (pad.id !in known) came[pad.id] = time
        came.keys.retainAll(ids)
        // The copy can also be there a moment before its controller goes.
        fun isNew(pad: Pad) = pad.id !in known || lately.any { it.time == time } && time - (came[pad.id] ?: 0) <= ComesBackWithinMs
        return now.pads.filter { it.link != PadLink.BuiltIn && isNew(it) }.fold(now.lineup) { lineup, pad ->
            val left = lately.firstOrNull { it.name == pad.name } ?: return@fold lineup
            lately -= left
            lineup.takeBack(pad.id, left.at) { it !in left.stayed || it == pad.id }
        }
    }

    /** Looks at what is connected right now, and at how full the batteries are. */
    fun refresh() {
        if (held) return
        val pads = runCatching { read(arrived) }.map { all -> all.filter { it.deviceId !in ignored } }.onFailure { AppLog.warn(Tag, "The controllers could not be read", it) }.getOrNull() ?: return
        val before = _state.value
        val now = PadsState(pads, before.lineup.with(pads.map(Pad::id), pads.filter { pad -> pad.link == PadLink.BuiltIn }.mapTo(HashSet()) { pad -> pad.id }))
        val lineup = backInPlace(before, now)
        change { now.copy(lineup = lineup) }
        // The controls of the device itself never leave.
        val gone = before.pads.map(Pad::descriptor) - pads.mapTo(HashSet(), Pad::descriptor)
        if (gone.isNotEmpty()) kept.edit().putStringSet(LeftKey, kept.getStringSet(LeftKey, null).orEmpty() + gone).apply()
        if (before.pads.map(Pad::id) != pads.map(Pad::id)) AppLog.info(Tag, "Connected: " + pads.joinToString { "${it.name} (${it.link})" }.ifEmpty { "none" })
    }

    fun move(id: String, player: Int) = change { it.copy(lineup = it.lineup.move(id, player, it.builtIn)) }
    fun bench(id: String) = change { it.copy(lineup = it.lineup.bench(id, it.builtIn)) }
    fun playAgain(id: String) = change { it.copy(lineup = it.lineup.playAgain(id, it.builtIn)) }

    /** The name the person gave [pad]; an empty one brings the old name back. */
    fun rename(pad: Pad, name: String) {
        scope.launch { settings.updatePrefs { prefs -> prefs.copy(padNames = if (name.isBlank()) prefs.padNames - pad.id else prefs.padNames + (pad.id to name.trim())) } }
    }

    private fun change(how: (PadsState) -> PadsState) {
        _state.update(how)
        kept.edit().putString("lineup", Json.encodeToString(Kept(boots(), _state.value.lineup))).apply()
    }

    @Serializable private class Kept(val boots: Int, val lineup: Lineup)

    /** Who was who survives the app being closed while a game runs, but not a restart of the device. */
    private fun remembered(): Lineup =
        runCatching { Json.decodeFromString<Kept>(kept.getString("lineup", null)!!) }.getOrNull()?.takeIf { it.boots == boots() }?.lineup ?: Lineup()

    private fun boots() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    companion object {
        private const val Tag = "Controllers"
        private const val ComesBackWithinMs = 5_000L
        /** What the app calls the controllers it makes itself. */
        const val OwnName = "Brekitt Player"

        /** The controllers Android knows, the longest connected first: it counts up with each one. */
        private fun connectedPads(context: Context, arrived: Set<Int>): List<Pad> {
            val cables = runCatching { context.getSystemService(UsbManager::class.java).deviceList.values.map { it.vendorId to it.productId } }.getOrDefault(emptyList())
            val seen = HashMap<String, Int>()
            val paired = pairedNames(context)
            val kept = context.getSharedPreferences("controllers", Context.MODE_PRIVATE)
            val left = kept.getStringSet(LeftKey, null).orEmpty()
            val moving = kept.getStringSet(MovingKey, null).orEmpty()
            val listed = InputDevice.getDeviceIds().filter { id -> InputDevice.getDevice(id)?.let(::hasControls) == true }
            var ownControls = false
            // Some handhelds take their own controls away for a moment, as when their button layout is changed.
            val before = kept.getString(OwnKey, null)
            var known = before
            return InputDevice.getDeviceIds().sorted().mapNotNull(InputDevice::getDevice).filter(::isPad).map { device ->
                // Two controllers of the same kind can have the same descriptor.
                val nth = (seen[device.descriptor] ?: 0) + 1
                seen[device.descriptor] = nth
                val link = when {
                    !isExternal(device) -> PadLink.BuiltIn
                    (device.vendorId to device.productId) in cables -> PadLink.Wired
                    // Many handhelds pass their own controls off as a controller on a cable that isn't there.
                    wireless(device, paired, left) -> PadLink.Bluetooth
                    // A device has its own controls once, and since it started. Some put a copy with their own numbers in the place of a
                    // controller that connects.
                    !ownControls && (device.id !in arrived || device.descriptor == known) -> PadLink.BuiltIn.also { ownControls = true; known = device.descriptor }
                    else -> if (cables.isEmpty()) PadLink.Bluetooth else PadLink.Wired
                }
                Pad(
                    if (nth == 1) device.descriptor else "${device.descriptor}#$nth", device.descriptor, device.id, device.name, link,
                    battery(device).takeIf { link != PadLink.BuiltIn }, device.vendorId, device.productId, device.controllerNumber,
                    device.motionRanges.mapTo(HashSet()) { it.axis }, listed.indexOf(device.id).coerceAtLeast(0),
                    nintendo(device, kept)?.let { namedByLabel(context, it) } ?: false,
                    device.hasKeys(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2).all { it },
                    device.descriptor in moving,
                )
            }.also { if (known != before) kept.edit().putString(OwnKey, known).apply() }
        }

        /** A whole controller, not a remote or a keyboard with a few of its buttons. */
        private fun isPad(device: InputDevice) = !device.isVirtual && !device.name.startsWith(OwnName) &&
            device.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD &&
            device.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B).all { it }

        /** Anything an emulator may count as a controller, even a remote. */
        private fun hasControls(device: InputDevice): Boolean {
            fun from(source: Int) = device.sources and source == source
            if (device.isVirtual || !(from(InputDevice.SOURCE_GAMEPAD) || from(InputDevice.SOURCE_JOYSTICK))) return false
            return device.motionRanges.any { it.axis in Axes } || device.hasKeys(*Buttons).any { it }
        }
        private val Axes = setOf(
            MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RX, MotionEvent.AXIS_RY, MotionEvent.AXIS_RZ,
            MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER,
        )
        private val Buttons = intArrayOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        )

        /**
         * The product number of a Nintendo controller; null for any other. Some handhelds put a copy with their own numbers in the
         * place of a controller that connects. It has the same name, and its buttons are called the same.
         */
        private fun nintendo(device: InputDevice, kept: android.content.SharedPreferences): Int? {
            val key = "nintendo/${device.name}"
            if (device.vendorId == Nintendo) return device.productId.also { if (kept.getInt(key, 0) != it) kept.edit().putInt(key, it).apply() }
            val before = kept.getInt(key, 0)
            if (before != 0 || device.name != "Pro Controller") return before.takeIf { it != 0 }
            // Connected before the app started: it is a copy when the handheld's own controls have the same numbers.
            return 0x2009.takeIf { InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.any { it.vendorId == device.vendorId && it.productId == device.productId && it.name != device.name } }
        }

        /** Android's list for a Nintendo controller differs between devices: A is the right button in some, and the lower one in others. */
        private fun namedByLabel(context: Context, product: Int): Boolean =
            context.getSharedPreferences("controllers", Context.MODE_PRIVATE).let { if (it.contains(byNameKey(product))) it.getBoolean(byNameKey(product), false) else inLayout(product) }
        private fun byNameKey(product: Int) = "by name/$product"

        /** What a press tells: Linux counts the lower button as 304 and the right one as 305. Null for any other. */
        fun rightIsA(scan: Int, key: Int): Boolean? = when (scan to key) {
            305 to KeyEvent.KEYCODE_BUTTON_A, 304 to KeyEvent.KEYCODE_BUTTON_B -> true
            304 to KeyEvent.KEYCODE_BUTTON_A, 305 to KeyEvent.KEYCODE_BUTTON_B -> false
            else -> null
        }
        private fun inLayout(product: Int): Boolean = LayoutFolders.map { File(it, "Vendor_%04x_Product_%04x.kl".format(Nintendo, product)) }
            .firstOrNull(File::canRead)?.let { file -> runCatching { rightIsA(file.readText()) }.getOrNull() } ?: false
        private val LayoutFolders = listOf("/odm", "/vendor", "/system", "/product").map { "$it/usr/keylayout" }

        /** Whether the button on the right, which Linux counts as 305, is A in the key layout [text]. */
        fun rightIsA(text: String) = text.lines().any { it.trim().split(Regex("\\s+")).take(3) in RightIsA }
        // Both ways of writing it are around.
        private val RightIsA = listOf(listOf("key", "305", "BUTTON_A"), listOf("key", "0x131", "BUTTON_A"))

        private fun isExternal(device: InputDevice): Boolean =
            if (Build.VERSION.SDK_INT >= 29) device.isExternal
            else runCatching { InputDevice::class.java.getMethod("isExternal").invoke(device) as Boolean }.getOrDefault(true)

        /** Whether [device], which is not on a cable, is a Bluetooth one. [paired] is null where Android doesn't tell, and [left] has those that were gone once. */
        private fun wireless(device: InputDevice, paired: Set<String>?, left: Set<String>): Boolean =
            battery(device) != null || device.vendorId == Nintendo || if (paired != null) device.name in paired else device.descriptor in left
        // Its controllers get another name from Linux than the one they are paired by.
        private const val Nintendo = 0x057e
        private const val LeftKey = "left"
        private const val MovingKey = "moving triggers"
        private const val OwnKey = "own controls"

        @SuppressLint("MissingPermission")
        private fun pairedNames(context: Context): Set<String>? =
            runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().mapNotNullTo(HashSet()) { it.name } }.getOrNull()

        private fun battery(device: InputDevice): Int? = if (Build.VERSION.SDK_INT < 31) null else runCatching {
            device.batteryState.takeIf { it.isPresent && !it.capacity.isNaN() }?.let { (it.capacity * 100).toInt() }
        }.getOrNull()
    }
}
