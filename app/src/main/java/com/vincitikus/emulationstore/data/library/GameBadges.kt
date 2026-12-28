package com.vincitikus.emulationstore.data.library

import com.vincitikus.emulationstore.data.db.DownloadEntity

/** What every game card needs to know besides the game itself. */
class GameBadges(
    private val installed: InstalledIndex.Snapshot = InstalledIndex.Snapshot.Empty,
    val favorites: Set<String> = emptySet(),
    val downloads: Map<String, DownloadEntity> = emptyMap(),
) {
    /** Whether it is on this device: in the ROM folder, or in another folder the user added as a source. */
    fun isInstalled(game: LibraryGame): Boolean = isInRomFolder(game) || game.localPath != null

    /** Only what is in the ROM folder is the app's to delete. */
    fun isInRomFolder(game: LibraryGame): Boolean = installed.has(game.system, game.fileName)
    fun isFavorite(game: LibraryGame): Boolean = game.key in favorites
    fun download(game: LibraryGame): DownloadEntity? = downloads[game.key]
}
