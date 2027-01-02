package com.vincitikus.brekitt.data.controllers

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.view.InputDevice
import android.view.MotionEvent
import com.vincitikus.brekitt.data.bridge.Bridge
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom

/**
 * The app's own controllers, for emulators that take no players from other apps: they hide the real
 * ones, and "Brekitt Player 1" is always the first. They are made by a small program (src/main/cpp/pads.cpp)
 * that runs beside the app with the rights of Android's debugging shell, only while a game is played.
 */
class OwnPads(private val context: Context, private val pads: Pads, private val bridge: Bridge, private val scope: CoroutineScope) {
    private val kept = context.getSharedPreferences("own-controllers", Context.MODE_PRIVATE)
    private val oneAtATime = Mutex()
    private var program: Program? = null
    private var watching: Job? = null
    private var leaving: Job? = null
    private var seats = Seats(emptyList())
    private var plugs = Plugs.InOrder
    /** The device node of each controller that is hidden now. */
    private val hidden = HashMap<String, String>()

    private val _active = MutableStateFlow(false)
    /** Whether a game is played with them. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    /** Whether they can be used without Wi-Fi, because the program runs. */
    val runs: Boolean get() = program?.alive == true || kept.contains(PortKey)
    val available: Boolean get() = bridge.supported && (bridge.reachable || runs)

    /**
     * Makes a controller for each player of a game that is about to start. With [speak], each one presses a button
     * in order while the emulator starts, as the first to press is its first player.
     * False when it did not work.
     */
    suspend fun begin(speak: Boolean, plugs: Plugs = Plugs.InOrder): Boolean = withContext(Dispatchers.IO) {
        oneAtATime.withLock {
            leaving?.cancel()
            this@OwnPads.plugs = plugs
            try {
                try { withTimeout(StartWithinMs) { start(speak) } } catch (e: IOException) {
                    AppLog.warn(Tag, "Once more", e)
                    program?.close()
                    withTimeout(StartWithinMs) { start(speak) }
                }
                true
            } catch (e: Exception) {
                AppLog.warn(Tag, "The app's own controllers could not be used", e)
                withContext(NonCancellable) { finish() }
                // Too slow is a failure; the person leaving is not.
                if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                false
            }
        }
    }

    private suspend fun start(speak: Boolean) {
        val program = running()
        seats = Seats(emptyList()).with(pads.state.value.forGame.map(Pad::id))
        // Some handhelds replace the first new controller with a copy of their own, which must not count as one that just connected.
        pads.hold(true)
        try {
            val before = InputDevice.getDeviceIds().toSet()
            val players = plugs.count(seats.seats.size)
            // A copy keeps the name, but has the handheld's own numbers.
            fun copied() = made().filter { it.vendor != Vendor }.map(Pad::name)
            val spare = kept.getBoolean(SpareKey, true)
            program.ask("play $players ${if (spare) 1 else 0}", "playing")
            var found = copied()
            if (found.any { it != SpareName }) {
                // A player's own controller was replaced. An emulator that knows the players by their controllers would not find this one.
                AppLog.info(Tag, "Once more, with a spare one first")
                program.ask("stop", "stopped")
                delay(GoneWithinMs)
                program.ask("play $players 1", "playing")
                found = copied().ifEmpty { found }
            }
            // With another controller connected it can be that one that was replaced, so finding none tells nothing then.
            if (found.isNotEmpty()) kept.edit().putBoolean(SpareKey, true).apply()
            else if (pads.state.value.pads.none { it.link != PadLink.BuiltIn }) kept.edit().putBoolean(SpareKey, false).apply()
            val copies = InputDevice.getDeviceIds().filter { it !in before && InputDevice.getDevice(it)?.name?.startsWith(Pads.OwnName) == false }
            pads.ignored = copies.toSet()
        } finally { pads.hold(false) }
        arrange(program)
        if (speak) program.say("first $FirstMs")
        _active.value = true
        PadsService.start(context)
        watching?.cancel()
        watching = scope.launch(Dispatchers.IO) {
            if (speak) launch { var at = 0L; for (next in SpeakAt) { delay(next - at); at = next; program.say("speak") } }
            pads.state.map { state -> state.pads.map(Pad::deviceId) to state.forGame.map(Pad::id) }.distinctUntilChanged().collect { (_, playing) ->
                oneAtATime.withLock {
                    val now = seats.with(playing)
                    try {
                        if (now.seats.size > seats.seats.size) program.ask("play ${maxOf(plugs.count(now.seats.size), plugs.count(seats.seats.size))} 0", "playing")
                        seats = now
                        arrange(program)
                    } catch (e: IOException) { AppLog.warn(Tag, "A controller could not be added", e) }
                }
            }
        }
        AppLog.info(Tag, "Playing with ${seats.seats.size} of the app's own controllers")
    }

    /** Makes the controller of player [number], from 1, the only one there is, for an emulator whose list has no room for all. After [begin]. */
    suspend fun only(number: Int) = withContext(Dispatchers.IO) { oneAtATime.withLock { (program ?: throw IOException("Not running")).ask("only $number", "playing") } }

    /** The app's own controllers that are there now, in order, as Android shows them to emulators. */
    fun here(): List<Pad> = made().filter { it.name != SpareName }
    private fun made(): List<Pad> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.filter { it.name.startsWith(Pads.OwnName) }
        .sortedBy { it.name.substringAfterLast(' ').toIntOrNull() ?: 0 }
        .map { Pad(it.descriptor, it.descriptor, it.id, it.name, PadLink.Wired, vendor = it.vendorId, product = it.productId, triggerKeys = false) }

    /** Hides every real controller and passes it on to its player, or to nobody. */
    private suspend fun arrange(program: Program) {
        val devices = nodes(program.ask("list", "end"))
        val here = pads.state.value.pads.mapNotNull { pad -> pathOf(pad, devices)?.let { pad to it } }
        for ((id, path) in hidden.toMap()) if (here.none { it.first.id == id && it.second.path == path }) { program.say("free $path"); hidden -= id }
        for ((pad, node) in here) {
            val player = seats.seats.indexOf(pad.id).let { if (it < 0) "0" else plugs.of(it, seats.seats.size).joinToString("+") }
            val maps = PadLayout.maps(program.ask("layout ${node.layout.ifEmpty { Generic }}", "end").ifEmpty { program.ask("layout $Generic", "end") }.map { it.removePrefix("layout ") }, axisNames(pad), pad.byName)
            if (maps.isEmpty()) { AppLog.warn(Tag, "No layout for ${pad.name}"); continue }
            program.say("take ${node.path} $player ${maps.joinToString(" ")}")
            hidden[pad.id] = node.path
        }
    }

    private fun axisNames(pad: Pad) = pad.axes.mapTo(HashSet()) { MotionEvent.axisToString(it).removePrefix("AXIS_") }

    /** The person is back in the app. A moment later the game is taken to be over. */
    fun returned() {
        if (!_active.value) return
        leaving?.cancel()
        leaving = scope.launch {
            delay(OverAfterMs)
            withContext(NonCancellable + Dispatchers.IO) { oneAtATime.withLock { finish() } }
        }
    }

    /** Takes them away at once, for a game that is played without them. */
    suspend fun end() {
        if (_active.value) withContext(NonCancellable + Dispatchers.IO) { leaving?.cancel(); oneAtATime.withLock { if (_active.value) finish() } }
    }

    /** The person left the app again, so the game goes on. */
    fun left() { leaving?.cancel() }

    /** After the app was closed in the middle of a game: what it left on is switched off again. */
    private suspend fun tidy() {
        if (_active.value || (!kept.contains(PortKey) && !bridge.holding)) return
        program = reach()
        if (program != null) finish() else { kept.edit().remove(PortKey).remove(WordKey).apply(); bridge.release() }
    }

    /**
     * Once, as the app starts. Tidies up, and where [wanted] gets the program ready as soon as there is Wi-Fi: it needs that
     * only to start, and then lasts until the device restarts.
     */
    fun watch(wanted: () -> Boolean) {
        scope.launch(Dispatchers.IO) {
            oneAtATime.withLock { tidy() }
            if (!KeepsRunning || !bridge.supported) return@launch
            pads.state.first { it.forGame.size > 1 || kept.getBoolean(SeveralKey, false) }
            kept.edit().putBoolean(SeveralKey, true).apply()
            context.wifi().collectLatest { on ->
                if (!on) return@collectLatest
                for (wait in RetryAfterMs) {
                    delay(wait)
                    if (!bridge.reachable || bridge.lost || !wanted()) return@collectLatest
                    val works = oneAtATime.withLock { runCatching { running() }.onFailure { AppLog.warn(Tag, "Not ready yet", it) }.isSuccess }
                    if (works) return@collectLatest
                }
            }
        }
    }

    private fun Context.wifi() = callbackFlow {
        val networks = getSystemService(ConnectivityManager::class.java)
        val watch = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(true) }
            override fun onLost(network: Network) { trySend(false) }
        }
        networks.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), watch)
        awaitClose { networks.unregisterNetworkCallback(watch) }
    }

    private suspend fun finish() {
        watching?.cancel(); watching = null
        hidden.clear()
        // Until they are gone, they and their copies would look like controllers that just connected.
        pads.hold(true)
        // Once the app switches debugging off again, the program ends with it.
        val stays = KeepsRunning || !bridge.holding
        runCatching { program?.say(if (stays) "stop" else "quit") }
        if (!stays) { program?.close(); program = null; kept.edit().remove(PortKey).remove(WordKey).apply() }
        delay(GoneWithinMs)
        if (!stays) bridge.release()
        pads.ignored = emptySet()
        _active.value = false
        pads.hold(false)
    }

    /** The program that runs already, or a new one. */
    private suspend fun running(): Program = (program?.takeIf { it.alive } ?: reach() ?: launchProgram()).also { program = it }

    private fun reach(): Program? {
        val port = kept.getInt(PortKey, 0).takeIf { it > 0 } ?: return null
        return runCatching { Program(port, kept.getString(WordKey, null)!!) }.getOrNull()
    }

    private suspend fun launchProgram(): Program {
        if (!bridge.reachable) throw IOException("No Wi-Fi to start them")
        val word = ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val port = bridge.startPads(word)
        kept.edit().putInt(PortKey, port).putString(WordKey, word).apply()
        return Program(port, word)
    }

    /** The connection to the program. */
    private inner class Program(port: Int, word: String) {
        private val socket = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), port), 1000) }
        private val replies = Channel<String>(Channel.UNLIMITED)
        private val out = socket.getOutputStream()
        @Volatile var alive = true
            private set

        init {
            val lines = socket.getInputStream().bufferedReader()
            try {
                say(word)
                socket.soTimeout = 2000
                // One of another version of the app makes way.
                if (lines.readLine()?.startsWith("ready $Version ") != true) { say("quit"); throw IOException("Nothing to talk to") }
                socket.soTimeout = 0
            } catch (e: Exception) { socket.close(); throw e }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    while (true) {
                        val line = lines.readLine() ?: break
                        when (line.substringBefore(' ')) {
                            "rumble" -> rumble(line)
                            "taken", "gone", "stopped" -> {}
                            "failed" -> AppLog.warn(Tag, line)
                            else -> replies.trySend(line)
                        }
                    }
                }
                alive = false
                replies.close(IOException("The app's own controllers are gone"))
            }
        }

        @Synchronized fun say(line: String) { out.write("$line\n".toByteArray()); out.flush() }

        /** What comes back for [line], without the last line, which starts with [end]. */
        suspend fun ask(line: String, end: String): List<String> {
            while (replies.tryReceive().isSuccess) Unit
            say(line)
            val answer = ArrayList<String>()
            while (true) {
                val next = replies.receive()
                if (next.startsWith("error")) throw IOException(next)
                if (next.startsWith(end)) return answer
                answer += next
            }
        }

        fun close() { alive = false; runCatching { socket.close() } }
    }

    /** Passes on "rumble <player> <strong> <weak> <ms>" to the controller in the player's hands. */
    private fun rumble(line: String) {
        val (player, strong, weak, ms) = line.split(' ').drop(1).mapNotNull(String::toIntOrNull).takeIf { it.size == 4 } ?: return
        val device = pads.state.value.pad(plugs.playerOf(player, seats.seats.size)?.let(seats.seats::get))?.let { InputDevice.getDevice(it.deviceId) } ?: return
        fun effect(strength: Int) = VibrationEffect.createOneShot(if (ms in 1..MostMs) ms.toLong() else MostMs.toLong(), (strength / 257).coerceIn(1, 255))
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                val motors = device.vibratorManager
                val ids = motors.vibratorIds
                val both = ids.zip(if (ids.size > 1) listOf(strong, weak) else listOf(maxOf(strong, weak))).filter { it.second > 0 }
                if (both.isEmpty()) motors.cancel()
                else motors.vibrate(CombinedVibration.startParallel().apply { both.forEach { (id, strength) -> addVibrator(id, effect(strength)) } }.combine())
            } else @Suppress("DEPRECATION") device.vibrator.let { if (strong + weak == 0) it.cancel() else it.vibrate(effect(maxOf(strong, weak))) }
        }.onFailure { AppLog.warn(Tag, "No vibration", it) }
    }

    /** One of Android's input devices: its file, what it is known by and the file that names its buttons. */
    class Node(val path: String, val descriptor: String, val layout: String)

    companion object {
        private const val Tag = "Own controllers"
        private const val Version = 3
        /**
         * Whether the program, and with it USB debugging, stays on from its first start until the device restarts. Otherwise both
         * end with each game, and the next one needs Wi-Fi again.
         */
        private const val KeepsRunning = true
        private const val SeveralKey = "several"
        /** How long to wait before each try once Wi-Fi is there. */
        private val RetryAfterMs = listOf(3_000L, 10_000L, 30_000L)
        private const val PortKey = "port"
        private const val WordKey = "word"
        private const val SpareKey = "spare first"
        /** What pads.cpp calls the one that is there to be replaced. */
        private const val SpareName = "Brekitt Player 0"
        private const val Generic = "/system/usr/keylayout/Generic.kl"
        /** With Wireless Debugging to switch on first. */
        private const val StartWithinMs = 20_000L
        private const val GoneWithinMs = 500L
        internal const val OverAfterMs = 2_500L
        /** Emulators and games take their time until they listen. */
        private val SpeakAt = listOf(2_000L, 4_000L, 7_000L, 11_000L, 16_000L, 25_000L)
        private const val FirstMs = 90_000
        private const val MostMs = 5_000

        /** The app's own controllers, as Android and emulators see them. In the order of pads.cpp. */
        const val Vendor = 0x045e
        val Products = listOf(0x02a1, 0x02d1, 0x02dd, 0x02e3, 0x02ea, 0x0b12, 0x028f, 0x028e)

        /** The controllers in what the program lists. */
        fun nodes(lines: List<String>): List<Node> {
            val controllers = lines.mapNotNull { line -> line.split(' ').takeIf { it.size == 3 && it[0] == "node" && it[2] == "1" }?.get(1) }
            val found = ArrayList<Node>()
            var path = ""
            var descriptor = ""
            for (line in lines) {
                val value = line.substringAfter(": ", "").trim()
                when {
                    line.startsWith("info Path:") -> { path = value; descriptor = "" }
                    line.startsWith("info Descriptor:") -> descriptor = value
                    // The last of the three for each device.
                    line.startsWith("info KeyLayoutFile:") -> { if (path in controllers && descriptor.isNotEmpty()) found += Node(path, descriptor, value); path = "" }
                }
            }
            return found
        }

        /** The node of [pad]; among several that are the same to Android, the one in its place. */
        fun pathOf(pad: Pad, nodes: List<Node>): Node? =
            nodes.filter { it.descriptor == pad.descriptor }.getOrNull((pad.id.substringAfterLast('#', "1").toIntOrNull() ?: 1) - 1)
    }
}
