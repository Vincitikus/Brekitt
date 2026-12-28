package com.vincitikus.emulationstore.data.emuready

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.vincitikus.emulationstore.data.emulators.DocumentTree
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
class PlayerSettings(private val context: Context, private val emuReady: EmuReady, private val shared: File) {

    /** What [game] is played in, when players report settings for it. */
    fun emulator(game: LibraryGame, with: InstalledEmulator?): ReadyEmulator? = when {
        game.system == Steam.System -> ReadyEmulator.GameNative
        with == null -> null
        with.packageName == "xendroid.compose" -> ReadyEmulator.Xendroid
        else -> ReadyEmulator.entries.firstOrNull { it.type == with.emulator.id && game.system in it.consoles }
    }

    /** Dolphin's whole folder. It calls it "root", but "root/" once the user has picked it. */
    private fun isDolphinFolder(packageName: String, tree: Uri): Boolean =
        tree.authority == "$packageName.user" && DocumentsContract.getTreeDocumentId(tree).trimEnd('/') == DolphinRoot

    private fun dolphinFolder(packageName: String): Uri? =
        context.contentResolver.persistedUriPermissions.firstOrNull { it.isWritePermission && isDolphinFolder(packageName, it.uri) }?.uri

    /** Whether the user still has to open the folder of [emulator], installed as [packageName], for the app. */
    fun needsFolder(emulator: ReadyEmulator, packageName: String?): Boolean =
        emulator == ReadyEmulator.Dolphin && packageName != null && dolphinFolder(packageName) == null

    /** Where the folder picker should open. */
    fun folderStart(packageName: String): Uri = DocumentsContract.buildRootUri("$packageName.user", DolphinRoot)

    /** Keeps the user's permission for the folder [tree]. False when it is not the emulator's own. */
    fun acceptFolder(packageName: String, tree: Uri): Boolean = isDolphinFolder(packageName, tree) && runCatching {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }.onFailure { AppLog.warn("EmuReady", "The permission for the emulator's folder could not be kept", it) }.isSuccess

    /** Saves [report]'s settings for [title] in the Download folder, for ARMSX2 to import. */
    suspend fun save(report: PlayerReport, title: String): File = withContext(Dispatchers.IO) {
        val name = title.replace(Regex("[^\\p{L}\\p{N} .'-]"), "").trim().ifEmpty { "Game" }
        File(File(shared, "Download").apply { mkdirs() }, "$name ARMSX2.json").apply { writeText(GameSettingsFiles.armsx2(report.values).toString()) }
    }

    /**
     * Uses [report]'s settings for [game]. Eden and GameNative take them together with the start of
     * the game, so what comes back starts it; both let the user decide about settings the game
     * already has. The others read a file, which is put in place, and null comes back.
     */
    suspend fun use(emulator: ReadyEmulator, report: PlayerReport, game: LibraryGame, file: File?, packageName: String): Intent? = withContext(Dispatchers.IO) {
        val settings = if (emulator.way == SettingsWay.Ready) emuReady.settings(emulator, report) else ""
        AppLog.info("EmuReady", "Using settings of report ${report.id} for ${game.title} in ${emulator.label}")
        when (emulator) {
            ReadyEmulator.Eden -> Intent("dev.eden.eden_emulator.LAUNCH_WITH_CUSTOM_CONFIG")
                .setComponent(ComponentName(packageName, "org.yuzu.yuzu_emu.activities.EmulationActivity"))
                .putExtra("title_id", switchId(game.fileName) ?: emuReady.switchId(game.title) ?: throw IOException("The game's id is not known"))
                .putExtra("custom_settings", settings)
            ReadyEmulator.GameNative -> Steam.intent(packageName, Steam.appId(game.key) ?: throw IOException("Not a Steam game")).putExtra("container_config", settings)
            ReadyEmulator.Azahar -> {
                val id = file?.let(::threeDsId) ?: throw IOException("The game's id could not be read")
                change(File(azaharFolder(shared) ?: throw IOException("Azahar's folder was not found"), "config/custom/$id.ini")) { settings }
                null
            }
            ReadyEmulator.Ppsspp -> {
                val id = file?.let(DiscIds::psp) ?: throw IOException("The game's id could not be read")
                change(File(ppssppFolder(volumes()) ?: throw IOException("PPSSPP's folder was not found"), "${id}_ppsspp.ini")) {
                    GameSettingsFiles.merge(it, GameSettingsFiles.ppsspp(report.values))
                }
                null
            }
            ReadyEmulator.Dolphin -> {
                val id = file?.let(DiscIds::dolphin) ?: throw IOException("The game's id could not be read")
                val tree = DocumentTree(context.contentResolver, dolphinFolder(packageName) ?: throw IOException("Dolphin's folder is not open to this app"))
                val folder = tree.folder("GameSettings")
                val old = tree.read(folder, "$id.ini")
                if (old != null && !tree.has(folder, "$id.ini.before")) tree.replace(folder, "$id.ini.before", old)
                tree.replace(folder, "$id.ini", GameSettingsFiles.merge(old?.decodeToString().orEmpty(), GameSettingsFiles.dolphin(report.values)).toByteArray())
                null
            }
            else -> throw IOException("${emulator.label} takes no settings from other apps")
        }
    }

    /** Puts what [change] makes of [target]'s content into it. The user's own file stays beside it. */
    private fun change(target: File, change: (String) -> String) {
        target.parentFile?.mkdirs()
        val before = File(target.path + ".before")
        if (target.isFile && !before.exists()) target.copyTo(before)
        target.writeText(change(if (target.isFile) target.readText() else ""))
    }

    /** Shared storage and the memory cards. */
    private fun volumes(): List<File> =
        (listOf(shared) + context.getExternalFilesDirs(null).filterNotNull().filter { "/Android/" in it.path }.map { File(it.path.substringBefore("/Android/")) }).distinct()

    companion object {
        private const val DolphinRoot = "root"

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

        /** The folder PPSSPP keeps its settings in, below whichever folder the user gave it; the last used one when there are several. */
        fun ppssppFolder(volumes: List<File>): File? {
            fun inside(dir: File) = dir.listFiles { it: File -> it.isDirectory && it.name != "Android" && !it.name.startsWith(".") }.orEmpty().toList()
            return volumes.flatMap { volume ->
                val top = inside(volume)
                (listOf(volume) + top + top.flatMap(::inside)).flatMap { listOf(File(it, "PSP/SYSTEM/ppsspp.ini"), File(it, "SYSTEM/ppsspp.ini")) }
            }.filter { it.isFile }.maxByOrNull { it.lastModified() }?.parentFile
        }
    }
}
