package com.vincitikus.brekitt.data.extras

import com.vincitikus.brekitt.data.systems.FileNameTags
import java.io.File
import java.io.IOException

/**
 * The folders of updates and DLC inside a game's own folder, laid out the way RomM lays out a library:
 *
 *     <console>/<Game>/<the game's files>
 *     <console>/<Game>/update/<file>
 *     <console>/<Game>/dlc/<file>
 *
 * A game that is a single file straight in the console's folder has its extras in a folder of
 * its name beside it, which is the folder RomM would keep the game in.
 */
object ExtraFolders {
    /** What a folder called [name] straight inside a game's folder holds, by the names RomM goes by. Null for any other folder. */
    fun kindOf(name: String): ExtraKind? = when (name.lowercase()) {
        "update", "updates", "updatees" -> ExtraKind.Update
        "dlc", "dlcs", "dlces" -> ExtraKind.Dlc
        else -> null
    }

    /** The folders of updates and DLC in the game's folder [folder]. */
    fun of(folder: File): List<File> = folder.listFiles()?.filter { kindOf(it.name) != null && it.isDirectory }.orEmpty().sortedBy { it.name }

    /** The folder that [game]'s extras are in: the game's own, or for a single file the one named after it. */
    fun home(game: File): File = if (game.isDirectory) game else File(game.parentFile, FileNameTags.stripExtension(game.name))

    /** True for a folder with updates or DLC and no game: that one is not here, or is a file beside the folder. */
    fun isWithoutGame(folder: File): Boolean {
        val names = folder.list() ?: return false
        return names.isNotEmpty() && names.all { kindOf(it) != null } && names.all { File(folder, it).isDirectory }
    }

    /** Moves the updates and DLC in the folder [from] to the folder [to]. A file that [to] has already stays as it is there. */
    fun move(from: File, to: File) {
        for (folder in of(from)) {
            val place = of(to).firstOrNull { kindOf(it.name) == kindOf(folder.name) } ?: File(to, folder.name)
            if (!place.exists()) {
                to.mkdirs()
                if (folder.renameTo(place)) continue
            }
            folder.walkTopDown().filter { it.isFile }.toList().forEach { file ->
                val target = File(place, file.relativeTo(folder).path)
                if (target.exists()) return@forEach
                target.parentFile?.mkdirs()
                if (!file.renameTo(target)) {
                    file.copyTo(target)
                    if (target.length() != file.length()) throw IOException("${file.name} could not be moved")
                }
            }
        }
        if (from.list()?.isEmpty() == true) from.delete()
    }
}
