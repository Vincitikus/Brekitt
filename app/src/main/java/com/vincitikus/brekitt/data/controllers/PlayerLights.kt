package com.vincitikus.brekitt.data.controllers

import android.content.Context
import android.graphics.Color
import android.hardware.lights.Light
import android.hardware.lights.LightState
import android.hardware.lights.LightsManager
import android.hardware.lights.LightsRequest
import android.os.Build
import android.view.InputDevice
import androidx.annotation.RequiresApi
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Shows on the controllers that have lights which player each one is, during a game whose players the app decides. Android
 * puts them back as soon as the app lets go of them or is closed.
 */
class PlayerLights(private val context: Context, private val pads: Pads, private val scope: CoroutineScope) {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    private var watching: Job? = null
    private var leaving: Job? = null
    private val held = HashMap<Int, AutoCloseable>()

    /** From the main thread. */
    fun begin() {
        end()
        // Android has this since version 12. One player needs no number.
        if (Build.VERSION.SDK_INT < 31 || pads.state.value.forGame.size < 2) return
        var seats = Seats(emptyList())
        watching = scope.launch(Dispatchers.Main) {
            pads.state.map { state -> state.forGame.map { it.id to it.deviceId } }.distinctUntilChanged().collect { playing ->
                seats = seats.with(playing.map { it.first })
                held.keys.filter { id -> playing.none { it.second == id } }.forEach { runCatching { held.remove(it)?.close() } }
                for ((id, device) in playing) if (device !in held) light(device, seats.seats.indexOf(id) + 1)?.let { held[device] = it }
                if (held.isNotEmpty() && !_on.value) { _on.value = true; PadsService.start(context) }
            }
        }
    }

    @RequiresApi(31)
    private fun light(deviceId: Int, player: Int): AutoCloseable? = runCatching {
        val manager = InputDevice.getDevice(deviceId)?.lightsManager ?: return null
        val request = LightsRequest.Builder()
        val lights = manager.lights.filter { it.type == Light.LIGHT_TYPE_PLAYER_ID || it.hasRgbControl() }
        if (lights.isEmpty() || player < 1) return null
        for (light in lights) request.addLight(
            light,
            if (light.type == Light.LIGHT_TYPE_PLAYER_ID) LightState.Builder().setPlayerId(player).build() else LightState.Builder().setColor(Colors[(player - 1) % Colors.size]).build(),
        )
        val session: LightsManager.LightsSession = manager.openSession()
        session.requestLights(request.build())
        session as AutoCloseable
    }.onFailure { AppLog.warn("Controllers", "The lights of a controller could not be set", it) }.getOrNull()

    /** The person is back in the app. A moment later the game is taken to be over. */
    fun returned() {
        leaving?.cancel()
        if (watching != null) leaving = scope.launch(Dispatchers.Main) { delay(OwnPads.OverAfterMs); off() }
    }

    /** The person left the app again, so the game goes on. */
    fun left() { leaving?.cancel() }

    /** From the main thread. */
    fun end() { leaving?.cancel(); off() }

    private fun off() {
        watching?.cancel(); watching = null
        held.values.forEach { runCatching { it.close() } }
        held.clear()
        _on.value = false
    }

    companion object {
        /** Blue, red, green and pink, as PlayStation numbers its players, and four more that are easy to tell from those. */
        private val Colors = listOf(Color.rgb(0, 0, 255), Color.rgb(255, 0, 0), Color.rgb(0, 255, 0), Color.rgb(255, 0, 110), Color.rgb(255, 140, 0), Color.rgb(0, 255, 255), Color.rgb(140, 0, 255), Color.rgb(255, 255, 255))
    }
}
