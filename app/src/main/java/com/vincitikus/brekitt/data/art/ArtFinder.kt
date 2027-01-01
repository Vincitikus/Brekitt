package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.art.ArtStore.Kept
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.Wanted
import com.vincitikus.brekitt.data.steam.Steam
import com.vincitikus.brekitt.data.systems.DeviceKind
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.data.util.AppLog
import java.io.IOException

/** Whether the games of [system] came on discs in cases. */
fun cameInCases(system: String): Boolean = system == "psp" || SystemCatalog.get(system)?.kind == DeviceKind.Disc

/**
 * Says which pictures the whole library still needs on this device, for the job in the background: the game's own
 * server first, then LaunchBox, then the sites the user has an account at. Every game gets its cover, logo and
 * background. The much larger pictures of cartridges and cases are only for the games on this device, which are the
 * ones shown that way.
 */
class ArtFinder(
    private val art: GameArt, private val picks: ArtPicks, private val found: FoundArt,
    private val screenScraper: ScreenScraper, private val steamGridDb: SteamGridDb,
) {
    /** Sites that refused or were gone are left alone until the next time everything is looked through. */
    @Volatile private var closed = emptySet<Any>()

    /** The pictures of [games] in the order they are needed. [here] are those on this device. */
    fun wanted(games: List<LibraryGame>, here: Set<String>): List<Wanted> {
        closed = emptySet()
        val (installed, others) = games.sortedBy { it.system }.partition { it.key in here }
        fun of(list: List<LibraryGame>, vararg kinds: ArtKind) = kinds.flatMap { kind ->
            list.filter { kind != ArtKind.Case || cameInCases(it.system) }.map { game -> Wanted("${game.key}/$kind") { store -> fetch(game, kind, store) } }
        }
        return of(installed, ArtKind.Cover, ArtKind.Logo, ArtKind.Background, ArtKind.Cartridge, ArtKind.Case) + of(others, ArtKind.Cover, ArtKind.Logo, ArtKind.Background)
    }

    suspend fun save() = found.save()

    private suspend fun fetch(game: LibraryGame, kind: ArtKind, store: ArtStore): Kept {
        picks.choices.value.game(game.key, kind)?.let { return if (it.startsWith("http")) store.keep(it) else Kept.Saved }
        var got: Kept = Kept.Missing
        for (url in art.candidates(game)[kind].orEmpty()) {
            got = store.keep(url)
            if (got == Kept.Missing) continue
            // The library shows the cover its source has. Where it has none it has to be told of this one.
            if (kind == ArtKind.Cover && got == Kept.Saved && !game.coverKnown && url != game.coverUrl) found.put(game.key, mapOf(kind to url))
            return got
        }
        val url = ask(game)[kind] ?: return got
        return store.keep(url)
    }

    /** Asks the sites that take an account about everything [game] lacks, once in a while. */
    private suspend fun ask(game: LibraryGame): Map<ArtKind, String> {
        if (Steam.appId(game.key) != null || found.wasAsked(game.key)) return emptyMap()
        val sites = listOfNotNull(screenScraper.takeIf { it.signedIn && it.knows(game.system) }, steamGridDb.takeIf { it.signedIn }).filter { it !in closed }
        if (sites.isEmpty()) return emptyMap()
        val known = art.candidates(game).filterValues { it.isNotEmpty() }.keys
        val result = HashMap<ArtKind, String>()
        var complete = true
        for (site in sites) try {
            if (site === screenScraper) screenScraper.find(game.system, game.fileName, game.sizeBytes, game.regions).forEach { (kind, urls) -> result.putIfAbsent(kind, urls.first()) }
            else for (kind in listOf(ArtKind.Cover, ArtKind.Logo, ArtKind.Background)) {
                if (kind !in result && kind !in known) steamGridDb.offers(game.title, kind).firstOrNull()?.let { result[kind] = it.url }
            }
        } catch (e: IOException) {
            AppLog.warn("Art", "An art site is left out for now", e)
            closed = closed + site
            complete = false
        }
        if (result.isNotEmpty()) found.put(game.key, result)
        if (complete) found.asked(game.key)
        return result
    }
}
