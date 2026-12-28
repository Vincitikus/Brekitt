package com.vincitikus.emulationstore.data.emulators

import java.io.File

/**
 * Core options a game cannot start without on some devices, put where RetroArch reads them.
 *
 * Only an option that has no value yet is written: one the user or RetroArch has set stays as it is.
 */
object RetroArchOptions {
    /** [folder] and [key]: the core's name and its option in RetroArch. */
    private class Option(val folder: String, val key: String, val value: String)

    private val Needed = mapOf(
        // On newer Adreno chips RetroArch cannot make the picture this asks for and closes. Without it the game is drawn by the processor.
        "scummvm" to Option("ScummVM", "scummvm_video_hw_acceleration", "disabled"),
    )

    /** Prepares [core]. [shared] is the device's shared storage. True when something was written. */
    fun prepare(core: String, shared: File): Boolean {
        val option = Needed[core] ?: return false
        val file = File(shared, "RetroArch/config/${option.folder}/${option.folder}.opt")
        val now = if (file.isFile) file.readText() else ""
        if (now.lineSequence().any { it.substringBefore('=').trim() == option.key }) return false
        file.parentFile?.mkdirs()
        file.appendText((if (now.isEmpty() || now.endsWith("\n")) "" else "\n") + "${option.key} = \"${option.value}\"\n")
        return true
    }
}
