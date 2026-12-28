package com.vincitikus.emulationstore.data.emuready

import android.content.ComponentName
import android.content.Intent
import com.vincitikus.emulationstore.data.emulators.InstalledEmulator
import com.vincitikus.emulationstore.data.library.LibraryGame
import com.vincitikus.emulationstore.data.steam.Steam
import com.vincitikus.emulationstore.data.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Hands the settings of a [PlayerReport] to the emulator a game is played in. */
class PlayerSettings(private val emuReady: EmuReady, private val shared: File) {

    /** What [game] is played in, when settings can be handed to it. */
    fun emulator(game: LibraryGame, with: InstalledEmulator?): ReadyEmulator? = when {
        game.system == Steam.System -> ReadyEmulator.GameNative
        with?.emulator?.id == "eden" && game.system == "switch" -> ReadyEmulator.Eden
        with?.emulator?.id == "azahar" -> ReadyEmulator.Azahar
        else -> null
    }

    /**
     * Uses [report]'s settings for [game]. Eden and GameNative take them together with the start of
     * the game, so what comes back starts it; both let the user decide about settings the game
     * already has. Azahar reads a file, which is put in place, and null comes back.
     */
    suspend fun use(emulator: ReadyEmulator, report: PlayerReport, game: LibraryGame, file: File?, packageName: String): Intent? = withContext(Dispatchers.IO) {
        val settings = emuReady.settings(emulator, report)
        AppLog.info("EmuReady", "Using settings of report ${report.id} for ${game.title} in ${emulator.label}")
        when (emulator) {
            ReadyEmulator.Eden -> Intent("dev.eden.eden_emulator.LAUNCH_WITH_CUSTOM_CONFIG")
                .setComponent(ComponentName(packageName, "org.yuzu.yuzu_emu.activities.EmulationActivity"))
                .putExtra("title_id", switchId(game.fileName) ?: emuReady.switchId(game.title) ?: throw IOException("The game's id is not known"))
                .putExtra("custom_settings", settings)
            ReadyEmulator.GameNative -> Steam.intent(packageName, Steam.appId(game.key) ?: throw IOException("Not a Steam game")).putExtra("container_config", settings)
            ReadyEmulator.Azahar -> {
                val id = file?.let(::threeDsId) ?: throw IOException("The game's id could not be read")
                val target = File(azaharFolder(shared) ?: throw IOException("Azahar's folder was not found"), "config/custom/$id.ini")
                target.parentFile?.mkdirs()
                // The user's own settings for the game stay beside the new ones.
                val before = File(target.path + ".before")
                if (target.isFile && !before.exists()) target.copyTo(before)
                target.writeText(settings)
                null
            }
        }
    }

    companion object {
        /** The id in a Switch game's file name ("Game [0100ABCD12340000][v0].nsp"), as that of the game itself when it is an update's. */
        fun switchId(fileName: String): String? =
            Regex("(?<![0-9A-Fa-f])01[0-9A-Fa-f]{14}(?![0-9A-Fa-f])").find(fileName)?.value?.let { "%016X".format(it.toLong(16) and 0x1FFFL.inv()) }

        /** The id inside a 3DS game: a cartridge (.3ds, .cci), a program (.cxi, .app) or an installer (.cia). */
        fun threeDsId(file: File): String? = runCatching {
            RandomAccessFile(file, "r").use { game ->
                fun bytes(at: Long, count: Int) = ByteArray(count).also { game.seek(at); game.readFully(it) }
                fun number(at: Long, count: Int, order: ByteOrder): Long = ByteBuffer.wrap(bytes(at, count)).order(order).let { if (count == 8) it.long else it.int.toLong() }
                fun aligned(size: Long) = (size + 63) / 64 * 64
                val id = when (String(bytes(0x100, 4), Charsets.US_ASCII)) {
                    "NCSD" -> number(0x108, 8, ByteOrder.LITTLE_ENDIAN)
                    "NCCH" -> number(0x118, 8, ByteOrder.LITTLE_ENDIAN)
                    else -> {
                        val header = number(0, 4, ByteOrder.LITTLE_ENDIAN)
                        if (header != 0x2020L) return@runCatching null
                        val ticket = aligned(header) + aligned(number(8, 4, ByteOrder.LITTLE_ENDIAN))
                        // The usual signature, after which the ticket itself starts.
                        if (number(ticket, 4, ByteOrder.BIG_ENDIAN) != 0x10004L) return@runCatching null
                        number(ticket + 0x140 + 0x9C, 8, ByteOrder.BIG_ENDIAN)
                    }
                }
                "%016X".format(id).takeIf { it.startsWith("0004") }
            }
        }.getOrNull()

        /** The folder the user gave Azahar on shared storage, known by what Azahar keeps in it. */
        fun azaharFolder(shared: File): File? {
            fun isIt(dir: File) = File(dir, "config/config.ini").isFile && File(dir, "sdmc").isDirectory
            val top = shared.listFiles { it: File -> it.isDirectory && it.name != "Android" && !it.name.startsWith(".") }.orEmpty().sortedBy { it.name }
            return top.firstOrNull(::isIt) ?: top.firstNotNullOfOrNull { dir -> dir.listFiles { it: File -> it.isDirectory }.orEmpty().sortedBy { it.name }.firstOrNull(::isIt) }
        }
    }
}
