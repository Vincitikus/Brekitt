package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Fills in the pictures games lack from SteamGridDB. Goes on while other pages are open. */
class MissingArt(
    private val client: OkHttpClient, private val art: GameArt, private val store: ArtPicks,
    private val site: SteamGridDb, private val scope: CoroutineScope,
) {
    data class Progress(val done: Int, val total: Int, val found: Int, val failed: Boolean = false) {
        val running: Boolean get() = !failed && done < total
    }

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()
    private var job: Job? = null

    fun start(games: List<LibraryGame>) {
        if (job?.isActive == true) return
        _progress.value = Progress(0, games.size, 0)
        job = scope.launch {
            var found = 0
            var done = 0
            try {
                for (game in games) {
                    val picks = HashMap<ArtKind, String?>()
                    for (kind in Kinds) if (lacks(game, kind)) site.offers(game.title, kind).firstOrNull()?.let { picks[kind] = it.url }
                    if (picks.isNotEmpty()) store.setAll(mapOf(ArtKey.game(game.key) to picks))
                    found += picks.size
                    _progress.value = Progress(++done, games.size, found)
                }
            } catch (e: IOException) {
                AppLog.warn("Art", "Stopped looking for missing pictures", e)
                _progress.value = Progress(done, games.size, found, failed = true)
            }
        }
    }

    /** Forgets the result of the last search, so it does not show for another game. */
    fun seen() { if (job?.isActive != true) _progress.value = null }

    private suspend fun lacks(game: LibraryGame, kind: ArtKind): Boolean {
        if (store.choices.value.game(game.key, kind) != null) return false
        val first = art.candidates(game)[kind]?.firstOrNull() ?: return true
        // The thumbnail library's addresses are worked out from the file name, so the picture may not exist.
        if ("thumbnails.libretro.com" !in first) return false
        return withContext(Dispatchers.IO) { client.newCall(Request.Builder().url(first).head().build()).execute().use { it.code == 404 } }
    }

    private companion object { val Kinds = listOf(ArtKind.Cover, ArtKind.Background, ArtKind.Logo) }
}
