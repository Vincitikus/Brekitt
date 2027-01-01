package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** SteamGridDB did not accept the user's key. */
class ArtKeyException : IOException("SteamGridDB did not accept the key")

/** One picture on offer: [url] is used, [thumb] is shown while choosing. */
data class ArtOffer(val url: String, val thumb: String = url)

/** Reads pictures from steamgriddb.com with the user's own free API key. */
class SteamGridDb(private val client: OkHttpClient, private val settings: SettingsRepository, site: String = Site) {
    private val base = site.toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true }

    val signedIn: Boolean get() = settings.current.prefs.sgdbKeySealed.isNotEmpty()

    /** Checks [key] and saves it; a blank one removes it. */
    suspend fun signIn(key: String) {
        val clean = key.trim()
        if (clean.isNotEmpty()) search("Tetris", clean)
        settings.setArtKey(clean)
    }

    /** Pictures of [kind] for the game or console called [title]; empty when the site knows none, or has no such kind. */
    suspend fun offers(title: String, kind: ArtKind): List<ArtOffer> {
        val key = settings.artKey ?: throw ArtKeyException()
        val list = when (kind) {
            ArtKind.Logo -> "logos"
            ArtKind.Background -> "heroes"
            ArtKind.Cover -> "grids"
            // The site has none of these.
            ArtKind.Screenshot, ArtKind.Cartridge, ArtKind.Case -> return emptyList()
        }
        val game = search(title, key) ?: return emptyList()
        val url = base.newBuilder().addPathSegments("api/v2/$list/game/$game").addQueryParameter("types", "static").addQueryParameter("nsfw", "false")
            .apply { if (kind == ArtKind.Cover) addQueryParameter("dimensions", "600x900,342x482,660x930") }.build()
        return get(url, key, Pictures.serializer())?.data.orEmpty().map { ArtOffer(it.url, it.thumb ?: it.url) }
    }

    private suspend fun search(title: String, key: String): Int? =
        get(base.newBuilder().addPathSegments("api/v2/search/autocomplete").addPathSegment(title).build(), key, Games.serializer())?.data?.firstOrNull()?.id

    /** Null when the site knows nothing under this address. */
    private suspend fun <T> get(url: HttpUrl, key: String, format: KSerializer<T>): T? = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).header("Authorization", "Bearer $key").build()).execute().use { response ->
            when {
                response.code == 401 || response.code == 403 -> throw ArtKeyException()
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("HTTP ${response.code}")
                else -> try {
                    json.decodeFromString(format, response.body.string())
                } catch (e: IllegalArgumentException) {
                    throw IOException("SteamGridDB answered with something else", e)
                }
            }
        }
    }

    @Serializable private data class Games(val data: List<Game> = emptyList())
    @Serializable private data class Game(val id: Int)
    @Serializable private data class Pictures(val data: List<Picture> = emptyList())
    @Serializable private data class Picture(val url: String, val thumb: String? = null)

    companion object {
        const val Site = "https://www.steamgriddb.com"
    }
}
