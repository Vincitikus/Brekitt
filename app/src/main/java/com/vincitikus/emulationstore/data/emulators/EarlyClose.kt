package com.vincitikus.emulationstore.data.emulators

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An emulator that closed again right after it was given [game]. [others]: another installed emulator could be tried. */
data class ClosedEarly(val game: String, val emulator: String, val systemName: String, val others: Boolean)

/**
 * Notices an emulator that closes right after a game was started in it. Android does not tell one
 * app that another crashed, so being back in this app within seconds is the only sign.
 */
class EarlyClose(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private class Start(val what: ClosedEarly, val at: Long, val askedTwice: Boolean)

    private var start: Start? = null
    private val _closed = MutableStateFlow<ClosedEarly?>(null)
    val closed: StateFlow<ClosedEarly?> = _closed.asStateFlow()

    /** [with] was given a game. */
    fun started(with: InstalledEmulator, game: String, systemName: String, others: Boolean) {
        _closed.value = null
        start = Start(ClosedEarly(game, with.emulator.name, systemName, others), clock(), with.emulator.id == "retroarch")
    }

    /** The app is in front again. */
    fun returned() {
        val last = start ?: return
        val away = clock() - last.at
        // RetroArch closing an earlier game is started again by itself, and that start counts.
        if (last.askedTwice && away < InstalledEmulator.ClosesWithinMs) return
        start = null
        if (away < WithinMs) _closed.value = last.what
    }

    fun seen() { _closed.value = null }

    companion object {
        const val WithinMs = 8_000L
    }
}
