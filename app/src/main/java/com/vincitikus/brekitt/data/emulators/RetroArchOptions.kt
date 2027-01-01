package com.vincitikus.brekitt.data.emulators

import java.io.File

/**
 * Core options a game cannot start without, put where RetroArch reads them.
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

    /** For consoles that share their core with another one, which must keep its own value. */
    private val NeededBySystem = mapOf(
        // The core is an Amstrad CPC, and only this model of it has the console's cartridge slot.
        "amstrad-gx4000" to Option("cap32", "cap32_model", "6128+"),
        // The core takes every game it does not know for one of the Arcadia 2001.
        "vc-4000" to Option("AmiArcadia", "amiarcadia_machine", "Interton"),
    )

    /** Prepares [core] for [game] of [system]. [shared] is the device's shared storage. True when something was written. */
    fun prepare(core: String, shared: File, system: String? = null, game: File? = null): Boolean {
        val own = NeededBySystem[system]
        val folder = game?.parentFile?.name
        if (own != null && folder != null) {
            // RetroArch reads the options of the game's folder instead of the core's, so those are taken along.
            val common = File(shared, "RetroArch/config/${own.folder}/${own.folder}.opt")
            val others = if (common.isFile) common.readLines().filter { it.isNotBlank() && keyOf(it) != own.key }.joinToString("") { "$it\n" } else ""
            return write(File(shared, "RetroArch/config/${own.folder}/$folder.opt"), own, others)
        }
        val option = Needed[core] ?: return false
        return write(File(shared, "RetroArch/config/${option.folder}/${option.folder}.opt"), option)
    }

    private fun keyOf(line: String) = line.substringBefore('=').trim()

    /** Adds [option] to [file], which starts as [new] when it is not there yet. */
    private fun write(file: File, option: Option, new: String = ""): Boolean {
        val now = if (file.isFile) file.readText() else new
        if (now.lineSequence().any { keyOf(it) == option.key }) return false
        file.parentFile?.mkdirs()
        file.writeText(now + (if (now.isEmpty() || now.endsWith("\n")) "" else "\n") + "${option.key} = \"${option.value}\"\n")
        return true
    }
}
