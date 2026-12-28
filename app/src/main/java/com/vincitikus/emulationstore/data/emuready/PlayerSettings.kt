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

/** An emulator's own file with the settings of one game. */
private interface SettingsPlace {
    fun read(): String?
    fun write(text: String)
    fun delete()

    /** Keeps [text] beside the file. */
    fun copy(text: String)
}

private class OwnFile(private val file: File) : SettingsPlace {
    override fun read() = file.takeIf { it.isFile }?.readText()
    override fun write(text: String) { file.parentFile?.mkdirs(); file.writeText(text) }
    override fun delete() { if (!file.delete()) throw IOException("${file.name} could not be removed") }
    override fun copy(text: String) = File(file.path + ".before").writeText(text)
}

/** The file [name] in [path], in a folder the user opened for the app. */
private class InFolder(private val tree: DocumentTree, path: String, private val name: String) : SettingsPlace {
    private val folder = tree.folder(path)
    override fun read() = tree.read(folder, name)?.decodeToString()
    override fun write(text: String) = tree.replace(folder, name, text.toByteArray())
    override fun delete() = tree.delete(folder, name)
    override fun copy(text: String) = tree.replace(folder, "$name.before", text.toByteArray())
}

/** Hands the settings of a [PlayerReport] to the emulator a game is played in. */
class PlayerSettings(private val context: Context, private val emuReady: EmuReady, private val shared: File, val memory: SettingsMemory) {

    /** What [game] is played in, when players report settings for it. */
    fun emulator(game: LibraryGame, with: InstalledEmulator?): ReadyEmulator? = when {
        game.system == Steam.System -> ReadyEmulator.GameNative
        with == null -> null
        else -> ReadyEmulator.entries.firstOrNull { it.type == with.emulator.id && game.system in it.consoles }
    }

    /** The emulator's whole folder. It calls it "root", but "root/" once the user has picked it. */
    private fun isWholeFolder(packageName: String, tree: Uri): Boolean =
        tree.authority == "$packageName.user" && DocumentsContract.getTreeDocumentId(tree).trimEnd('/') == WholeFolder

    private fun openFolder(packageName: String): Uri? =
        context.contentResolver.persistedUriPermissions.firstOrNull { it.isWritePermission && isWholeFolder(packageName, it.uri) }?.uri

    /** Whether the user still has to open the folder of [emulator], installed as [packageName], for the app. */
    fun needsFolder(emulator: ReadyEmulator, packageName: String?): Boolean =
        emulator == ReadyEmulator.Dolphin && packageName != null && openFolder(packageName) == null

    /** Where the folder picker should open. */
    fun folderStart(packageName: String): Uri = DocumentsContract.buildRootUri("$packageName.user", WholeFolder)

    /** Keeps the user's permission for the folder [tree]. False when it is not the emulator's own. */
    fun acceptFolder(packageName: String, tree: Uri): Boolean = isWholeFolder(packageName, tree) && runCatching {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }.onFailure { AppLog.warn("EmuReady", "The permission for the emulator's folder could not be kept", it) }.isSuccess

    /**
     * Uses [report]'s settings for [game]. Eden and GameNative take them together with the start of
     * the game, so what comes back starts it; both let the user decide about settings the game
     * already has. The others read a file, which is put in place, and null comes back.
     */
    suspend fun use(emulator: ReadyEmulator, report: PlayerReport, game: LibraryGame, file: File?, packageName: String): Intent? = withContext(Dispatchers.IO) {
        val settings = if (emulator.changes == null) emuReady.settings(emulator, report) else ""
        AppLog.info("EmuReady", "Using settings of report ${report.id} for ${game.title} in ${emulator.label}")
        val place = lazy { place(emulator, game, file, packageName) }
        when (emulator) {
            ReadyEmulator.Eden -> {
                val id = switchId(game.fileName) ?: emuReady.switchId(game.title) ?: throw IOException("The game's id is not known")
                // Eden writes the file itself. What it holds now can only be read when the user opened Eden's folder for the app before.
                runCatching {
                    edenPlace(packageName, id)?.let { memory.keep(key(emulator, game), OldSettings(original(emulator, game, it.read()), settings, id)) }
                }.onFailure { AppLog.warn("EmuReady", "Eden's settings for ${game.title} could not be read", it) }
                Intent("dev.eden.eden_emulator.LAUNCH_WITH_CUSTOM_CONFIG")
                    .setComponent(ComponentName(packageName, "org.yuzu.yuzu_emu.activities.EmulationActivity"))
                    .putExtra("title_id", id)
                    .putExtra("custom_settings", settings)
            }
            ReadyEmulator.GameNative -> Steam.intent(packageName, Steam.appId(game.key) ?: throw IOException("Not a Steam game")).putExtra("container_config", settings)
            ReadyEmulator.Azahar -> { change(emulator, game, place.value) { settings }; null }
            ReadyEmulator.Ppsspp, ReadyEmulator.Dolphin -> { change(emulator, game, place.value) { GameSettingsFiles.merge(it, report.changes) }; null }
        }
    }

    private fun key(emulator: ReadyEmulator, game: LibraryGame) = "${emulator.type}/${game.key}"

    /** What the game had before any settings from the app, when its file holds [now]. */
    private fun original(emulator: ReadyEmulator, game: LibraryGame, now: String?): String? =
        memory.old(key(emulator, game)).let { if (it != null) it.original else now }

    /** Where [emulator] keeps its settings for [game]. */
    private fun place(emulator: ReadyEmulator, game: LibraryGame, file: File?, packageName: String): SettingsPlace {
        fun id(read: (File) -> String?) = file?.let(read) ?: throw IOException("The game's id could not be read")
        return when (emulator) {
            ReadyEmulator.Azahar -> OwnFile(File(azaharFolder(shared) ?: throw IOException("Azahar's folder was not found"), "config/custom/${id(::threeDsId)}.ini"))
            ReadyEmulator.Ppsspp -> OwnFile(File(ppssppFolder(volumes()) ?: throw IOException("PPSSPP's folder was not found"), "${id(DiscIds::psp)}_ppsspp.ini"))
            ReadyEmulator.Dolphin -> InFolder(
                DocumentTree(context.contentResolver, openFolder(packageName) ?: throw IOException("Dolphin's folder is not open to this app")), "GameSettings", "${id(DiscIds::dolphin)}.ini",
            )
            ReadyEmulator.Eden -> memory.old(key(emulator, game))?.id?.let { edenPlace(packageName, it) } ?: throw IOException("Eden's folder is not open to this app")
            ReadyEmulator.GameNative -> throw IOException("GameNative keeps its settings to itself")
        }
    }

    private fun edenPlace(packageName: String, id: String): SettingsPlace? =
        openFolder(packageName)?.let { InFolder(DocumentTree(context.contentResolver, it), "config/custom", "$id.ini") }

    /**
     * Puts what [make] makes of the game's own settings into its file, so nothing is left of
     * settings used earlier. Changes the user made since stay beside it as a copy.
     */
    private fun change(emulator: ReadyEmulator, game: LibraryGame, place: SettingsPlace, make: (String) -> String) {
        val key = key(emulator, game)
        val before = memory.old(key)
        val now = place.read()
        if (now != null && now != before?.written) place.copy(now)
        val original = original(emulator, game, now)
        val text = make(original.orEmpty())
        memory.keep(key, OldSettings(original, text))
        try {
            place.write(text)
        } catch (e: Exception) {
            if (before == null && now != null) runCatching { place.write(now) }
            memory.keep(key, before)
            throw e
        }
    }

    /** Whether [undo] can put back what [game] had in [emulator], installed as [packageName]. */
    fun canUndo(emulator: ReadyEmulator, game: LibraryGame, packageName: String?): Boolean =
        packageName != null && memory.old(key(emulator, game)) != null && (emulator != ReadyEmulator.Eden || openFolder(packageName) != null)

    /** Puts back the settings [game] had before the app wrote any. Without settings of its own, the file goes. */
    suspend fun undo(emulator: ReadyEmulator, game: LibraryGame, file: File?, packageName: String) = withContext(Dispatchers.IO) {
        val key = key(emulator, game)
        val old = memory.old(key) ?: throw IOException("There are no old settings")
        val place = place(emulator, game, file, packageName)
        val now = place.read()
        if (now != null && now != old.written && now != old.original) place.copy(now)
        if (old.original != null) place.write(old.original) else if (now != null) place.delete()
        memory.keep(key, null)
        AppLog.info("EmuReady", "Put back the old settings of ${game.title} in ${emulator.label}")
    }

    /** Shared storage and the memory cards. */
    private fun volumes(): List<File> =
        (listOf(shared) + context.getExternalFilesDirs(null).filterNotNull().filter { "/Android/" in it.path }.map { File(it.path.substringBefore("/Android/")) }).distinct()

    companion object {
        private const val WholeFolder = "root"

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
