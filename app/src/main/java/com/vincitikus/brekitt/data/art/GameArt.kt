package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.steam.Steam
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Finds the pictures a game comes with: what its RomM server collected, else the libretro thumbnail library. */
class GameArt(private val library: LibraryRepository, private val store: ArtPicks, scope: CoroutineScope) {
    private val known = ConcurrentHashMap<String, Map<ArtKind, List<String>>>()

    init {
        // A sync can bring new pictures.
        scope.launch { library.library.drop(1).collect { known.clear() } }
    }

    /** Every picture found for [game], the best first. */
    suspend fun candidates(game: LibraryGame): Map<ArtKind, List<String>> = known[game.key] ?: withContext(Dispatchers.IO) {
        read(game).also { if (known.size > 400) known.clear(); known[game.key] = it }
    }

    /** The picture to show for [game]: the user's own, else the first one found. */
    suspend fun picture(game: LibraryGame, kind: ArtKind): String? =
        store.choices.value.game(game.key, kind) ?: candidates(game)[kind]?.firstOrNull()

    private suspend fun read(game: LibraryGame): Map<ArtKind, List<String>> {
        Steam.appId(game.key)?.let { return Steam.art(it) }
        val copies = library.copies(game.key)
        fun of(kind: ArtKind) = copies.flatMap { copy -> copy.detail.art[kind].orEmpty().mapNotNull { library.resolveUrl(copy.source, it) } }
        val screenshots = copies.flatMap { copy -> copy.detail.screenshots.mapNotNull { library.resolveUrl(copy.source, it) } }
        val covers = copies.mapNotNull { library.resolveUrl(it.source, it.row.cover) }
        fun thumbnail(folder: String) = listOfNotNull(LibraryRepository.thumbnailUrl(game.system, game.fileName, folder))
        return mapOf(
            ArtKind.Logo to (of(ArtKind.Logo) + thumbnail("Named_Logos")).distinct(),
            // No screenshot stands in for a missing background: the moving waves show then.
            ArtKind.Background to of(ArtKind.Background).distinct(),
            ArtKind.Cover to (covers + of(ArtKind.Cover) + thumbnail("Named_Boxarts")).distinct(),
            ArtKind.Screenshot to (screenshots + of(ArtKind.Screenshot) + thumbnail("Named_Snaps")).distinct(),
            ArtKind.Cartridge to of(ArtKind.Cartridge).distinct(),
        )
    }

    /** Backgrounds of up to [limit] of a console's games, to pick the console's own background from. */
    suspend fun backgroundsOf(system: String, limit: Int = 30): List<String> = withContext(Dispatchers.IO) {
        val all = library.library.first { it != null }!!
        val found = LinkedHashSet<String>()
        // A look at the details of every game would take long on a large console.
        for (game in all.games.asSequence().filter { it.system == system }.take(limit * 6)) {
            candidates(game)[ArtKind.Background]?.firstOrNull()?.let(found::add)
            if (found.size >= limit) break
        }
        found.toList()
    }
}
