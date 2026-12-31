package com.vincitikus.brekitt.data.library

import com.vincitikus.brekitt.data.db.DownloadEntity
import com.vincitikus.brekitt.data.systems.GameName

/** What every game card needs to know besides the game itself. */
class GameBadges(
    private val installed: InstalledIndex.Snapshot = InstalledIndex.Snapshot.Empty,
    val favorites: Set<String> = emptySet(),
    val downloads: Map<String, DownloadEntity> = emptyMap(),
) {
    /** Whether it is on this device: in the ROM folder, or in another folder the user added as a source. */
    fun isInstalled(game: LibraryGame): Boolean = isInRomFolder(game) || game.localPath != null

    /** Whether it can be played without a download: installed, or a game of the user's Steam account. */
    fun isHere(game: LibraryGame): Boolean = isInstalled(game) || game.system == com.vincitikus.brekitt.data.steam.Steam.System

    /** Only what is in the ROM folder is the app's to delete. */
    fun isInRomFolder(game: LibraryGame): Boolean = installed.find(game.system, game.fileName, game.siblings) != null

    /** What the copy here is called when that is not the library's name for it. */
    fun nameHere(game: LibraryGame): String? = installed.find(game.system, game.fileName, game.siblings)?.takeIf { it != game.fileName }

    /** The file name of the copy here when it is an older version than the library's; null when it is not, or its name does not tell. */
    fun olderCopy(game: LibraryGame): String? = installed.find(game.system, game.fileName, game.siblings)
        ?.takeIf { it != game.fileName && GameName.of(game.fileName).newerThan(GameName.of(it)) }

    fun isFavorite(game: LibraryGame): Boolean = game.key in favorites
    fun download(game: LibraryGame): DownloadEntity? = downloads[game.key]
}

/** A console's games that can be played on this device right now, in the library's order, and whether its sources have any to download. */
class ConsoleGames(val here: List<LibraryGame>, val shop: Boolean) {
    companion object {
        val None = ConsoleGames(emptyList(), false)

        fun of(library: Library, badges: GameBadges): Map<String, ConsoleGames> =
            library.games.groupBy { it.system }.mapValues { (_, games) -> ConsoleGames(games.filter(badges::isHere), games.any { it.downloadable }) }
    }
}
