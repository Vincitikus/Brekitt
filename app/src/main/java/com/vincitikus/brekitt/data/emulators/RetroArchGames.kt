package com.vincitikus.brekitt.data.emulators

import android.os.Environment
import com.vincitikus.brekitt.data.bios.BiosStorage
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.util.AppLog
import java.io.File
import java.util.zip.ZipFile

/** What has to be in place before RetroArch gets a game, wherever in the app the game is started from. */
object RetroArchGames {
    private const val System3000 = "sc3000"

    /** Endings under which the core takes a game for one of another machine and closes. */
    private val Misread = setOf("sc", "bin", "rom")

    /** The better Saturn core needs the console's BIOS, so one the app has already is put in its place. To be called before the core is chosen. */
    fun placeBios(settings: AppSettings, system: String, shared: File = Environment.getExternalStorageDirectory()) {
        if (system != "saturn" || EmulatorBios.hasSaturnBios(shared)) return
        runCatching { EmulatorBios.copyToRetroArch(system, BiosStorage.systemDir(settings, system), shared) }
            .onFailure { AppLog.warn("Play", "The BIOS could not be copied into RetroArch", it) }
    }

    /** Prepares RetroArch for [file] and returns the file it is to be given, which is [file] itself for nearly every game. */
    fun prepare(system: String, file: File, shared: File = Environment.getExternalStorageDirectory()): File {
        runCatching { EmulatorCatalog.retroArchCore(system, file) { shared }?.let { RetroArchOptions.prepare(it, shared, system, file) } }
            .onFailure { AppLog.warn("Play", "RetroArch's core options could not be written", it) }
        if (system != System3000) return file
        return runCatching { named(file, File(shared, "RetroArch/brekitt/$system")) }
            .onFailure { AppLog.warn("Play", "The game could not be copied for RetroArch", it) }.getOrDefault(file)
    }

    /**
     * An SC-3000 cartridge under the ending of its sister console, the SG-1000: the core knows the machine by
     * the ending alone. The copy keeps the game's name, which RetroArch gives to its saves.
     */
    private fun named(game: File, folder: File): File {
        val to = File(folder, game.nameWithoutExtension + ".sg")
        fun keep(size: Long, content: () -> java.io.InputStream): File {
            if (to.isFile && to.length() == size && to.lastModified() >= game.lastModified()) return to
            folder.mkdirs()
            content().use { from -> to.outputStream().use(from::copyTo) }
            return to
        }
        return when (game.extension.lowercase()) {
            in Misread -> keep(game.length(), game::inputStream)
            "zip" -> ZipFile(game).use { zip ->
                val inside = zip.entries().asSequence().filter { !it.isDirectory }.toList()
                if (inside.any { it.name.substringAfterLast('.').lowercase() in setOf("sg", "mv") }) return game
                inside.firstOrNull { it.name.substringAfterLast('.').lowercase() in Misread }?.let { entry -> keep(entry.size) { zip.getInputStream(entry) } } ?: game
            }
            else -> game
        }
    }
}
