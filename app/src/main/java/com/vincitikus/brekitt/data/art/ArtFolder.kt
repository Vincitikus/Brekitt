package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameName
import com.vincitikus.brekitt.data.systems.SystemCatalog
import java.io.File

/**
 * Pictures in a folder on this device, matched to games by their names. A picture is named like the game's file, or
 * like the game. What it shows is told by the folder it is in ("covers", "marquees", "fanart", as other apps keep them)
 * or by the end of its name ("Tetris-logo.png"); without either it is a cover.
 */
class ArtFolder private constructor(private val exact: Map<Pair<ArtKind, String>, File>, private val loose: Map<Pair<ArtKind, String>, File>) {
    val size: Int get() = exact.size

    fun find(game: LibraryGame, kind: ArtKind): File? {
        val file = FileNameTags.stripExtension(game.fileName)
        return exact[kind to file.lowercase()] ?: loose[kind to GameName.words(FileNameTags.parse(game.fileName).title)] ?: loose[kind to GameName.words(game.title)]
    }

    companion object {
        private val Pictures = setOf("png", "jpg", "jpeg", "webp")
        private const val MaxFiles = 60_000
        private val Names = mapOf(
            ArtKind.Cover to listOf("cover", "covers", "boxart", "boxarts", "box2d", "box2dfront", "2dboxes", "boxfront", "namedboxarts", "image", "images", "thumbnail", "thumb", "thumbnails"),
            ArtKind.Logo to listOf("logo", "logos", "marquee", "marquees", "wheel", "wheels", "clearlogo", "namedlogos", "title logo", "titlelogo"),
            ArtKind.Background to listOf("fanart", "fanarts", "background", "backgrounds", "hero", "heroes"),
            ArtKind.Screenshot to listOf("screenshot", "screenshots", "snap", "snaps", "ss", "namedsnaps", "titlescreens", "namedtitles"),
            ArtKind.Cartridge to listOf("cartridge", "cartridges", "cart", "carts", "cartfront", "disc", "discs", "physicalmedia", "physical", "support", "supports"),
            ArtKind.Case to listOf("case", "cases", "box3d", "3dbox", "3dboxes", "boxes3d"),
        ).flatMap { (kind, names) -> names.map { it to kind } }.toMap()

        private fun kindOf(name: String): ArtKind? = Names[name.lowercase().filter { it.isLetterOrDigit() }]

        /**
         * Reads the pictures in [folder] and the folders in it. Where it has a folder for each console, only the one for
         * [system] is read.
         */
        fun read(folder: File, system: String): ArtFolder {
            val own = folder.listFiles().orEmpty().firstOrNull { it.isDirectory && SystemCatalog.find(it.name)?.slug == system } ?: folder
            val exact = HashMap<Pair<ArtKind, String>, File>()
            val loose = HashMap<Pair<ArtKind, String>, File>()
            own.walkTopDown().maxDepth(4).filter { it.isFile && it.extension.lowercase() in Pictures }.take(MaxFiles).forEach { file ->
                val around = generateSequence(file.parentFile) { it.parentFile }.takeWhile { it != own.parentFile }.firstNotNullOfOrNull { kindOf(it.name) }
                val name = file.nameWithoutExtension
                val cut = name.lastIndexOfAny(charArrayOf('-', '_', '.'))
                val told = if (around == null && cut > 0) kindOf(name.substring(cut + 1)) else null
                val game = if (told != null) name.substring(0, cut).trim() else name
                val kind = around ?: told ?: ArtKind.Cover
                exact.putIfAbsent(kind to game.lowercase(), file)
                loose.putIfAbsent(kind to GameName.words(FileNameTags.parse("$game.x").title), file)
            }
            return ArtFolder(exact, loose)
        }
    }
}
