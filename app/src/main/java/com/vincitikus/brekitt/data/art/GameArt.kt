package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.steam.Steam
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the pictures of a game. What its own server collected comes first; LaunchBox, the art sites that were asked
 * before (see [ArtFinder]) and the libretro thumbnail library only fill in what the server lacks.
 */
class GameArt(
    private val library: LibraryRepository, private val store: ArtPicks, private val found: FoundArt,
    private val launchBox: LaunchBox, private val useLaunchBox: () -> Boolean, scope: CoroutineScope,
) {
    private val known = ConcurrentHashMap<String, Map<ArtKind, List<String>>>()

    init {
        // A sync can bring new pictures, and so can a look at the art sites.
        scope.launch { library.library.drop(1).collect { known.clear() } }
        scope.launch { found.notes.drop(1).collect { known.clear() } }
    }

    /** Forgets what was worked out, after a source of art was switched on or off. */
    fun again() = known.clear()

    /** Every picture found for [game], the best first. */
    suspend fun candidates(game: LibraryGame): Map<ArtKind, List<String>> = known[game.key] ?: withContext(Dispatchers.IO) {
        read(game).also { if (known.size > 400) known.clear(); known[game.key] = it }
    }

    /** The picture to show for [game]: the user's own, else the first one found. */
    suspend fun picture(game: LibraryGame, kind: ArtKind): String? =
        store.choices.value.game(game.key, kind) ?: candidates(game)[kind]?.firstOrNull()

    /** What LaunchBox has of [game], whether or not it is switched on. */
    suspend fun ofLaunchBox(game: LibraryGame): Map<ArtKind, List<String>> = launchBox.find(game.system, game.fileName, game.title, game.regions)

    /** What [game]'s own server has of it, and the thumbnail library, whose addresses are worked out from the file name. */
    suspend fun ofServer(game: LibraryGame): Map<ArtKind, List<String>> = withContext(Dispatchers.IO) {
        val own = own(game)
        ArtKind.entries.associateWith { (own[it].orEmpty() + thumbnails(game, it)).distinct() }
    }

    private suspend fun own(game: LibraryGame): Map<ArtKind, List<String>> {
        Steam.appId(game.key)?.let { return Steam.art(it) }
        val copies = library.copies(game.key)
        fun of(kind: ArtKind) = copies.flatMap { copy -> copy.detail.art[kind].orEmpty().mapNotNull { library.resolveUrl(copy.source, it) } }
        val screenshots = copies.flatMap { copy -> copy.detail.screenshots.mapNotNull { library.resolveUrl(copy.source, it) } }
        val covers = copies.filter { it.row.cover?.startsWith(LibraryRepository.Stopgap) == false }.mapNotNull { library.resolveUrl(it.source, it.row.cover) }
        return ArtKind.entries.associateWith {
            when (it) {
                ArtKind.Cover -> covers + of(it)
                ArtKind.Screenshot -> screenshots + of(it)
                // No screenshot stands in for a missing background: the moving waves show then.
                else -> of(it)
            }
        }
    }

    private fun thumbnails(game: LibraryGame, kind: ArtKind): List<String> {
        val folder = when (kind) { ArtKind.Logo -> "Named_Logos"; ArtKind.Cover -> "Named_Boxarts"; ArtKind.Screenshot -> "Named_Snaps"; else -> return emptyList() }
        return if (Steam.appId(game.key) != null) emptyList() else listOfNotNull(LibraryRepository.thumbnailUrl(game.system, game.fileName, folder))
    }

    private suspend fun read(game: LibraryGame): Map<ArtKind, List<String>> {
        val own = own(game)
        val box = if (useLaunchBox() && Steam.appId(game.key) == null) ofLaunchBox(game) else emptyMap()
        return ArtKind.entries.associateWith { kind ->
            val sites = box[kind].orEmpty() + listOfNotNull(found.of(game.key, kind))
            // The thumbnail library names its covers after the very file, but may not have them; ArtFinder finds that out.
            (own[kind].orEmpty() + if (kind == ArtKind.Cover) thumbnails(game, kind) + sites else sites + thumbnails(game, kind)).distinct()
        }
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
