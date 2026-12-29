package com.vincitikus.emulationstore.data.updates

/** A console of the library, as far as choosing emulators goes. */
data class PlannedConsole(val slug: String, val name: String)

/** One emulator of the setup page. */
data class EmulatorChoice(
    val state: InstallState,
    /** The consoles of the library it is the first choice for. */
    val consoles: List<PlannedConsole>,
    /** Ticked from the start: a console of the library needs it, and it is not here. */
    val recommended: Boolean,
)

object EmulatorPlan {
    /**
     * Every emulator of [states], those for [consoles] first. One is recommended when it is the
     * first choice for a console that nothing on this device plays yet, as [played] says. That
     * leaves out RetroArch where a console has an emulator of its own, which plays it better.
     */
    fun of(consoles: List<PlannedConsole>, states: List<InstallState>, played: (PlannedConsole) -> Boolean): List<EmulatorChoice> {
        val wanted = consoles.mapNotNull { console -> AppInstaller.forSystem(console.slug)?.let { it.id to console } }.groupBy({ it.first }, { it.second })
        val choices = states.filter { it.app.id != AppInstaller.Self.id }.map { state ->
            val needing = wanted[state.app.id].orEmpty()
            EmulatorChoice(state, needing, state.installed == null && needing.any { !played(it) })
        }
        return choices.filter { it.consoles.isNotEmpty() } + choices.filter { it.consoles.isEmpty() }
    }
}
