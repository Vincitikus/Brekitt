package com.vincitikus.brekitt.data.download

import com.vincitikus.brekitt.data.emulators.IisuShortcuts
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.library.FolderScanner
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameFiles
import com.vincitikus.brekitt.data.systems.GameName
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** Where games live on the device, and the file work around them. */
object RomStorage {

    /** The folder name for a system: the user's choice, else what a source calls it, else its slug. */
    fun folderName(settings: AppSettings, system: String): String =
        settings.options(system).folder?.takeIf { it.isNotBlank() }
            ?: settings.prefs.suggestedFolders[system]
            ?: system

    /**
     * The folder of a system's games. A folder that is already there under the same name in
     * other capitals ("Xbox" for "xbox") is that folder, spelled the way it is on the storage.
     */
    fun systemDir(settings: AppSettings, system: String): File =
        ownDir(settings, system) ?: defaultDir(settings, system)

    /** The system's folder inside the ROM folder, where its games are unless the user picked another place. */
    fun defaultDir(settings: AppSettings, system: String): File =
        onDisk(File(settings.romRoot, safeName(folderName(settings, system))))

    /**
     * The folder the user picked for this system's games, which may be on another storage than
     * the ROM folder. Every path of a system (games here, BIOS in BiosStorage) is worked out from
     * the settings in these two objects and nowhere else.
     */
    fun ownDir(settings: AppSettings, system: String): File? =
        settings.options(system).gamesFolder?.takeIf { it.isNotBlank() }?.let(::File)

    /**
     * [file] under the name its folder really lists it by. An SD card finds "xbox" when the
     * folder is called "Xbox", but Android refuses to rename or move anything through a path
     * whose capitals differ from the real ones, so paths are always built from the real name.
     */
    fun onDisk(file: File): File {
        val parent = file.parentFile ?: return file
        val name = nameOnDisk(parent.list()?.asList().orEmpty(), file.name)
        return if (name == file.name) file else File(parent, name)
    }

    /** The entry of [listed] that is [wanted]: spelled the same, else the same in other capitals, else [wanted] itself. */
    fun nameOnDisk(listed: List<String>, wanted: String): String =
        if (wanted in listed) wanted else listed.firstOrNull { it.equals(wanted, ignoreCase = true) } ?: wanted

    /** Where a downloaded game ends up: a file, or a folder for a multi-file game. */
    fun target(settings: AppSettings, system: String, fileName: String): File =
        File(systemDir(settings, system), safeName(fileName))

    /**
     * The game's file or folder on this device, if it is there: an exact name match, or
     * something with the same name and another extension (an unpacked zip, a .chd of a .cue).
     * A save or a picture under the game's name is not the game. Without either, a file whose
     * name differs only in the way it is written, or that is another version of the game, unless
     * it could as well be one of [siblings], the other games of the library with that title.
     * A folder with nothing but updates and DLC in it is not the game either.
     */
    fun findInstalled(settings: AppSettings, system: String, fileName: String, siblings: List<String> = emptyList()): File? {
        val dir = systemDir(settings, system)
        File(dir, safeName(fileName)).takeIf { it.exists() && !ExtraFolders.isWithoutGame(it) }?.let { return it }
        val base = matchName(FileNameTags.stripExtension(fileName))
        val games = dir.listFiles()?.filter { !isPartial(it.name) && !IisuShortcuts.isShortcut(it) }.orEmpty()
        games.firstOrNull { baseOf(it, system) == base && !ExtraFolders.isWithoutGame(it) }?.let { return it }
        // Only a folder that would be the game is looked into: a console can have thousands.
        var others = games.filter { isGame(it, system) }
        while (true) {
            val found = sameGame(fileName, siblings, others, { it.name }) { GameName.of(it.name) } ?: return null
            if (!ExtraFolders.isWithoutGame(found)) return found
            others = others - found
        }
    }

    /** Whether [file] can be a game under some other name than the one asked for. */
    fun isGame(file: File, system: String? = null): Boolean = baseOf(file, system) != null && (file.isDirectory || GameFiles.isGameFile(file.name, system))

    /** The one of [found] that is the game [fileName]: written another way, else the newest other version of it. */
    fun <T> sameGame(fileName: String, siblings: List<String>, found: List<T>, nameOf: (T) -> String, parsed: (T) -> GameName): T? {
        val wanted = GameName.of(fileName)
        found.filter { wanted.sameAs(parsed(it)) }.minByOrNull(nameOf)?.let { return it }
        val others = siblings.map { GameName.of(it) }
        return found.filter { one -> parsed(one).let { name -> wanted.sameGame(name) && others.none { it.sameGame(name) } } }
            .reduceOrNull { best, one -> if (parsed(one).newerThan(parsed(best))) one else best }
    }

    /** [name] the way it is compared: as it would be written to the storage, whatever its capitals. */
    fun matchName(name: String): String = safeName(name).lowercase()

    /**
     * The name [file] stands for without its ending, for comparing. A folder has no ending to
     * take off, and a save, a picture or the like stands for no game: null.
     */
    fun baseOf(file: File, system: String? = null): String? {
        val base = FileNameTags.stripExtension(file.name)
        return when {
            base == file.name -> matchName(file.name)
            GameFiles.isGameFile(file.name, system) && !file.isDirectory -> matchName(base)
            file.isDirectory -> matchName(file.name)
            GameFiles.isCompanion(file.name) -> null
            else -> matchName(base)
        }
    }

    fun delete(file: File): Boolean = if (file.isDirectory) file.deleteRecursively() else file.delete()

    /** Deletes [game] with its updates and DLC, which for a game of a single file are in a folder beside it. */
    fun deleteGame(game: File): Boolean {
        val extras = ExtraFolders.home(game).takeIf { it != game && ExtraFolders.isWithoutGame(it) }
        return delete(game).also { if (it) extras?.deleteRecursively() }
    }

    fun isPartial(name: String): Boolean = name.endsWith(PartSuffix) || name.endsWith(StagingSuffix)

    /**
     * Makes a server-provided name safe to use as a single path element: no separators,
     * no "..", no characters that FAT/exFAT SD cards reject.
     */
    fun safeName(name: String): String {
        val leaf = name.replace('\\', '/').substringAfterLast('/')
        val cleaned = leaf.replace(Regex("""[\u0000-\u001f<>:"|?*]"""), "_").trim().trimEnd('.')
        return when {
            cleaned.isEmpty() || cleaned == "." || cleaned == ".." -> "_"
            else -> cleaned
        }
    }

    /**
     * Unpacks [zip] into [destination], refusing entries that would escape it (zip slip).
     * [onProgress] receives the bytes written so far and may throw to stop.
     *
     * The archive's own list says how much room it needs. When the storage has less than that
     * free, nothing is unpacked and [ArchiveTooBigException] says how much is needed.
     */
    fun extractZip(zip: File, destination: File, freeSpace: (File) -> Long = { it.usableSpace }, onProgress: (Long) -> Unit = {}) {
        val root = destination.canonicalFile
        root.mkdirs()
        var written = 0L
        // Read through the archive's list of contents, which copes with every way of writing a zip;
        // reading it front to back fails on archives that RomM makes.
        ZipFile(zip).use { archive ->
            val needed = archive.entries().asSequence().sumOf { maxOf(it.size, 0L) }
            if (needed > freeSpace(root)) {
                root.delete()
                throw ArchiveTooBigException(needed)
            }
            val buffer = ByteArray(BufferSize)
            for (entry in archive.entries()) {
                val out = StreamedZip.resolve(root, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    archive.getInputStream(entry).use { input ->
                        out.outputStream().buffered().use { sink ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                sink.write(buffer, 0, read)
                                written += read
                                // An archive that holds more than its list admits is not to be trusted.
                                if (written > needed) throw IOException("The archive is larger than it says")
                                onProgress(written)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Moves what was unpacked into [staging] to its place in [systemDir] and returns it.
     *
     * A single file takes the archive's name ([baseName]) and keeps its own extension, so the
     * game is found again under the name the library knows. Several files (a disc image in
     * parts) stay together in a folder called [baseName]. A lone wrapping folder is ignored.
     */
    fun installExtracted(staging: File, systemDir: File, baseName: String, system: String? = null): File {
        var root = staging
        while (true) {
            val only = root.listFiles()?.singleOrNull()?.takeIf { it.isDirectory && it.name.lowercase() !in GameParts } ?: break
            root = only
        }
        matchKeyToDisc(root)
        nameQuakeFolder(root, system)
        val children = root.listFiles().orEmpty()
        if (children.isEmpty()) throw IOException("The archive is empty.")
        // A readme packed beside a game does not make it a game of several files.
        val single = children.singleOrNull()?.takeIf(File::isFile) ?: children.filterNot(::isNote).singleOrNull()?.takeIf(File::isFile)
        val from = single ?: root
        val name = if (single != null && single.extension.isNotEmpty()) "$baseName.${single.extension}" else baseName
        val target = File(systemDir, safeName(name))
        // The updates and DLC in the folder that is replaced belong to the new copy as well.
        if (target.isDirectory && from.isDirectory) ExtraFolders.move(target, from)
        if (target.exists()) target.deleteRecursively()
        if (!from.renameTo(target)) {
            from.copyRecursively(target, overwrite = true)
        }
        staging.deleteRecursively()
        return target
    }

    /**
     * A disc image that comes with its key as the only other file: emulators look for the key
     * under the image's own name, so a key called something else is renamed to match.
     */
    fun matchKeyToDisc(folder: File) {
        val files = folder.listFiles()?.takeIf { it.size == 2 && it.all(File::isFile) } ?: return
        val disc = files.singleOrNull { it.extension.equals("iso", ignoreCase = true) } ?: return
        val key = files.singleOrNull { it.extension.lowercase() in KeyExtensions } ?: return
        if (key.nameWithoutExtension == disc.nameWithoutExtension) return
        key.renameTo(File(folder, disc.nameWithoutExtension + "." + key.extension))
    }

    /** An archive of a Quake game's bare data files: they go into the folder the game looks for them in. */
    private fun nameQuakeFolder(root: File, system: String?) {
        val name = QuakeFolders[system] ?: return
        val files = root.listFiles().orEmpty()
        if (files.none { it.isFile && QuakeData.matches(it.name) }) return
        val folder = File(root, name).apply { mkdirs() }
        for (file in files) {
            val to = File(folder, if (QuakeData.matches(file.name)) file.name.lowercase() else file.name)
            if (!file.renameTo(to)) throw IOException("Could not move ${file.name} into $name")
        }
    }

    private val QuakeFolders = mapOf("quake" to "id1", "quake2" to "baseq2", "quake3" to "baseq3")
    private val QuakeData = Regex("""pak\d+\.(pak|pk3)""", RegexOption.IGNORE_CASE)

    private fun isNote(file: File): Boolean = file.isFile && file.extension.lowercase() in NoteExtensions

    /** Folders that are a part of a game under exactly this name, so they are never a mere wrapping. */
    private val GameParts = setOf("ps3_game", "psp_game", "exefs", "romfs", "code", "content", "meta") + FolderScanner.QuakeParts

    private val NoteExtensions = setOf("txt", "nfo", "diz", "url")
    private val KeyExtensions = setOf("key", "dkey")
    const val PartSuffix = ".part"
    const val StagingSuffix = ".staging"
    private const val BufferSize = 64 * 1024
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (value >= 100) "%.0f %s".format(value, units[unit]) else "%.1f %s".format(value, units[unit])
}
