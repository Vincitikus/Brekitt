package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Where art can be fetched from when the user asks for it. */
enum class ArtSite { LaunchBox, ScreenScraper, SteamGridDb, Folder }

/** Gets the art of one game or a whole console from the place the user picked. Goes on while other pages are open. */
class MissingArt(
    private val art: GameArt, private val picks: ArtPicks, private val screenScraper: ScreenScraper, private val steamGridDb: SteamGridDb,
    private val saved: () -> ArtStore, private val scope: CoroutineScope,
) {
    data class Progress(val done: Int, val total: Int, val found: Int, val failed: Boolean = false, val stopped: Boolean = false) {
        val running: Boolean get() = !failed && !stopped && done < total
    }

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private var job: Job? = null

    /** Pictures that were known already and only had to be downloaded. */
    private var fetched = 0

    /**
     * Fills in what [games] lack from [site], or changes everything it has a picture of with [replace].
     * The large pictures of cartridges and cases are only for the games in [here], which are shown that way.
     */
    fun start(games: List<LibraryGame>, site: ArtSite, replace: Boolean = false, folder: File? = null, here: (LibraryGame) -> Boolean = { true }) {
        if (_progress.value?.running == true || games.isEmpty()) return
        _progress.value = Progress(0, games.size, 0)
        val before = job
        job = scope.launch {
            // A search that was just stopped still saves what it had.
            before?.join()
            var found = 0
            fetched = 0
            val changes = HashMap<String, Map<ArtKind, String?>>()
            try {
                val files = if (site == ArtSite.Folder) withContext(Dispatchers.IO) { ArtFolder.read(folder ?: throw IOException("No folder"), games.first().system) } else null
                for ((done, game) in games.sortedBy { !here(it) }.withIndex()) {
                    val kinds = Kinds.filter { (it != ArtKind.Cartridge && it != ArtKind.Case || here(game)) && (it != ArtKind.Case || cameInCases(game.system)) }
                    val wanted = kinds.filter { replace || lacks(game, it, site) }
                    val offers = if (wanted.isEmpty()) emptyMap() else when (site) {
                        ArtSite.LaunchBox -> firstThere(art.ofLaunchBox(game), wanted)
                        ArtSite.ScreenScraper -> firstThere(screenScraper.find(game.system, game.fileName, game.sizeBytes, game.regions), wanted)
                        ArtSite.SteamGridDb -> wanted.mapNotNull { kind -> steamGridDb.offers(game.title, kind).firstOrNull()?.let { kind to it.url } }.toMap()
                        ArtSite.Folder -> wanted.mapNotNull { kind -> files?.find(game, kind)?.let { kind to picks.keepSmall(it) } }.toMap()
                    }
                    if (offers.isNotEmpty()) changes[ArtKey.game(game.key)] = offers
                    // Saved now, so they are there without a connection too.
                    offers.values.filter { it.startsWith("http") }.forEach { saved().keep(it) }
                    found += offers.size + fetched
                    fetched = 0
                    // Written in portions: every choice ever made is in one file.
                    if (changes.size >= 25) { picks.setAll(changes.toMap()); changes.clear() }
                    if (done + 1 < games.size) _progress.update { it?.copy(done = done + 1, found = found) }
                }
                // Only said once everything is saved.
                if (changes.isNotEmpty()) picks.setAll(changes.toMap())
                changes.clear()
                _progress.update { it?.copy(done = games.size, found = found) }
            } catch (e: IOException) {
                AppLog.warn("Art", "Stopped looking for art", e)
                _progress.update { it?.copy(failed = true) }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) { if (changes.isNotEmpty()) picks.setAll(changes) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        _progress.update { it?.copy(stopped = true) }
    }

    /** Forgets the result of the last search, so it does not show for another game. */
    fun seen() { if (_progress.value?.running != true) _progress.value = null }

    private suspend fun firstThere(offers: Map<ArtKind, List<String>>, wanted: List<ArtKind>): Map<ArtKind, String> =
        wanted.mapNotNull { kind -> offers[kind]?.firstOrNull()?.let { kind to it } }.toMap()

    /** Whether nobody but the thumbnail library or LaunchBox, which only fill gaps themselves, has this picture. */
    private suspend fun lacks(game: LibraryGame, kind: ArtKind, site: ArtSite): Boolean {
        if (picks.choices.value.game(game.key, kind) != null) return false
        val first = art.candidates(game)[kind]?.firstOrNull() ?: return true
        // The thumbnail library's addresses are worked out from the file name, so the picture may not exist.
        if ("thumbnails.libretro.com" in first) return !isHere(first)
        // What LaunchBox fills in by itself is still to be had from the site the user asks for.
        return "images.launchbox-app.com" in first && first !in art.ofServer(game)[kind].orEmpty() && site != ArtSite.LaunchBox || !isHere(first)
    }

    private suspend fun isHere(url: String): Boolean {
        val before = saved().has(url)
        val kept = saved().keep(url)
        if (!before && kept == ArtStore.Kept.Saved) fetched++
        return kept != ArtStore.Kept.Missing
    }

    private companion object { val Kinds = listOf(ArtKind.Cover, ArtKind.Background, ArtKind.Logo, ArtKind.Cartridge, ArtKind.Case) }
}
