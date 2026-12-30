package com.vincitikus.brekitt.data.emulators

import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.systems.FileNameTags
import java.io.File
import java.io.RandomAccessFile

/**
 * Small text files that let the iiSU launcher list games kept as folders. iiSU only lists files,
 * so each unpacked game gets one beside its folder that says which game to start:
 *
 * - Switch 2: "Game.switch2" holds the full path of the game's folder, the one with exefs in it.
 * - PS3: "Game.ps3" holds the game's title ID, which ARMSX3 finds the game by.
 */
object IisuShortcuts {
    /** What one press did: shortcuts written, those that were right already, old ones removed, games that could not be done. */
    data class Result(val created: Int = 0, val kept: Int = 0, val removed: Int = 0, val failed: Int = 0) {
        operator fun plus(other: Result) =
            Result(created + other.created, kept + other.kept, removed + other.removed, failed + other.failed)
    }

    /** A shortcut this app wrote: what it says, its file name, and the name of its game's folder. */
    private data class Written(val content: String, val file: String, val folder: String)

    private class Kind(val extension: String, val content: (File) -> String?)

    /** The consoles that get shortcuts, with what theirs say. Null for a folder that is no unpacked game. */
    private val Kinds = mapOf(
        "switch-2" to Kind("switch2") { folder -> withFolder(folder, "exefs")?.absolutePath },
        "ps3" to Kind("ps3") { folder -> withFolder(folder, "PS3_GAME")?.let { titleId(File(it, "PS3_GAME/PARAM.SFO")) } },
    )

    val systems: Set<String> get() = Kinds.keys

    /**
     * Writes the missing shortcuts for [system]'s games in [dir], corrects those that a moved
     * games folder or an interrupted write left useless, and removes those whose game is gone.
     *
     * [record] is the app's own list of the PS3 shortcuts it wrote. A title ID does not say where
     * the game was, and ARMSX3 can put files like these in the same folder for games it keeps
     * inside itself, so only a PS3 shortcut on this list is ever removed.
     */
    fun create(system: String, dir: File, record: File): Result {
        val kind = Kinds[system] ?: return Result()
        val listed = dir.listFiles() ?: return Result()
        val shortcuts = listed.filter { isShortcut(it) && it.extension.equals(kind.extension, ignoreCase = true) }.associateWith(::read).toMutableMap()
        val games = listed.filter { it.isDirectory && !it.name.startsWith(".") && !RomStorage.isPartial(it.name) }
            .sortedBy { it.name.lowercase() }
            .mapNotNull { folder -> kind.content(folder)?.let { folder to it } }
        val written = if (system == "ps3") readRecord(record) else emptyList()
        val added = mutableListOf<Written>()
        var result = Result()

        for ((folder, content) in games) {
            // One the user renamed still counts.
            if (content in shortcuts.values) { result += Result(kept = 1); continue }
            val names = listOf(displayName(folder.name), folder.name).map { File(dir, RomStorage.safeName("$it.${kind.extension}")) }
            val file = shortcuts.keys.firstOrNull { system == "switch-2" && isMoved(shortcuts.getValue(it), content, dir) }
                ?: names.firstOrNull { !it.exists() || shortcuts[it]?.isEmpty() == true }
            val done = file != null && write(file, content)
            if (done) {
                shortcuts[file!!] = content
                added += Written(content, file.name, folder.name)
            }
            result += if (done) Result(created = 1) else Result(failed = 1)
        }

        val present = games.mapTo(HashSet()) { it.second }
        val old = if (system == "switch-2") {
            shortcuts.filter { (_, path) -> isGone(path, dir) }.keys
        } else {
            written.filter { it.content !in present && !File(dir, it.folder).exists() }
                .mapNotNull { gone -> shortcuts.keys.firstOrNull { it.name == gone.file && shortcuts[it] == gone.content } }
        }
        val removed = old.filter(File::delete)
        result += Result(removed = removed.size)
        if (system == "ps3") {
            val names = removed.mapTo(HashSet()) { it.name }
            val now = (written + added).filter { it.file !in names }.associateBy { it.file }.values
            if (now.toList() != written) write(record, now.joinToString("\n") { "${it.content}\t${it.file}\t${it.folder}" })
        }
        return result
    }

    /** Removes the shortcuts of the unpacked game in [folder], which is about to be deleted. */
    fun removeFor(system: String, folder: File) {
        val content = Kinds[system]?.takeIf { folder.isDirectory }?.content?.invoke(folder) ?: return
        folder.parentFile?.listFiles()?.filter { isShortcut(it) && read(it) == content }?.forEach { it.delete() }
    }

    /** True for a shortcut file, which is never the game itself. */
    fun isShortcut(file: File): Boolean =
        file.extension.lowercase().let { ending -> Kinds.values.any { it.extension == ending } } && file.isFile && file.length() <= MaxLength

    /** The folder's name without IDs and versions in square brackets: "Game [0400…][v0]" is "Game". */
    fun displayName(folderName: String): String =
        folderName.replace(Regex("""\s*\[[^\]]*]"""), "").trim().ifEmpty { folderName }

    /** The TITLE_ID a PARAM.SFO file names, such as BLUS30787. Null when the file is damaged or missing. */
    fun titleId(sfo: File): String? = runCatching {
        RandomAccessFile(sfo, "r").use { file ->
            require(file.length() in 20..MaxSfo)
            val data = ByteArray(file.length().toInt()).also(file::readFully)
            fun number(at: Int, bytes: Int) = (0 until bytes).sumOf { (data[at + it].toInt() and 0xff) shl (8 * it) }
            fun text(at: Int): String {
                val end = (at until data.size).firstOrNull { data[it] == 0.toByte() } ?: data.size
                return String(data, at, end - at, Charsets.UTF_8)
            }
            require(String(data, 0, 4, Charsets.ISO_8859_1) == "\u0000PSF")
            val keys = number(8, 4)
            val values = number(12, 4)
            (0 until number(16, 4)).map { 20 + it * 16 }
                .firstOrNull { text(keys + number(it, 2)) == "TITLE_ID" }
                ?.let { text(values + number(it + 12, 4)).trim() }
        }
    }.getOrNull()?.takeIf { it.matches(Regex("[A-Z0-9]{9}")) }

    /** [folder], or the one folder level inside it, whichever holds a folder called [name]. */
    private fun withFolder(folder: File, name: String): File? =
        (listOf(folder) + folder.listFiles().orEmpty().filter { it.isDirectory && ExtraFolders.kindOf(it.name) == null }.sortedBy { it.name }).firstOrNull { File(it, name).isDirectory }

    /** Only paths into this very folder are judged: a card that is not in the device is not a deleted game. */
    private fun isGone(path: String, dir: File): Boolean = path.startsWith(dir.absolutePath + File.separator) && !File(path).exists()

    /** True when [old] leads nowhere and names the game that is now at [now] in [dir]: the games folder was moved or renamed. */
    private fun isMoved(old: String, now: String, dir: File): Boolean =
        old.endsWith(now.removePrefix(dir.absolutePath)) && !File(old).exists()

    /** Writes [file] in one step, so that a full storage never leaves half of it behind. */
    private fun write(file: File, content: String): Boolean {
        val part = File(file.parentFile, file.name + RomStorage.PartSuffix)
        val done = runCatching { part.writeText(content); part.renameTo(file) }.getOrDefault(false)
        if (!done) part.delete()
        return done
    }

    private fun readRecord(record: File): List<Written> =
        read(record).lines().map { it.split('\t') }.filter { it.size == 3 }.map { (content, file, folder) -> Written(content, file, folder) }

    private fun read(file: File): String = runCatching { file.readText().trim() }.getOrDefault("")

    private const val MaxLength = 4096L
    private const val MaxSfo = 1L shl 20
}
