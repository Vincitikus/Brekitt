package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.systems.FileNameTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.Semaphore

/** ScreenScraper did not accept the user's name or password. */
class ScreenScraperLoginException : IOException("ScreenScraper did not accept the account")

/** The account has used up what it may ask in a day, or the site takes no more calls for now. */
class ScreenScraperBusyException : IOException("ScreenScraper takes no more calls for now")

/**
 * Reads pictures from screenscraper.fr with the user's own free account. The site also wants to know the app: without
 * the key it gives to developers ([Developer]), nothing about it is shown.
 */
class ScreenScraper(private val client: () -> OkHttpClient, private val settings: SettingsRepository, private val developer: Developer, site: String = Site) {
    class Developer(val id: String, val password: String) { val known: Boolean get() = id.isNotEmpty() && password.isNotEmpty() }

    private val base = site.toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    // A free account may ask for one thing at a time.
    private val asking = Mutex()

    /** Whether this build of the app may use the site at all. */
    val available: Boolean get() = developer.known
    val signedIn: Boolean get() = available && settings.current.prefs.ssUser.isNotEmpty()

    /** Checks the account and saves it. */
    suspend fun signIn(user: String, password: String) {
        val url = address("ssuserInfos.php").addQueryParameter("ssid", user.trim()).addQueryParameter("sspassword", password).build()
        if (get(url, Answer.serializer())?.response?.ssuser?.id.isNullOrEmpty()) throw ScreenScraperLoginException()
        settings.setScreenScraper(user.trim(), password)
    }

    suspend fun signOut() = settings.setScreenScraper("", "")

    fun knows(system: String): Boolean = system in Systems

    /** Every picture the site has of a game, the best first. The addresses hold no account; [signer] adds it when one is loaded. */
    suspend fun find(system: String, fileName: String, sizeBytes: Long, regions: List<String>): Map<ArtKind, List<String>> {
        val number = Systems[system] ?: return emptyMap()
        val url = address("jeuInfos.php").addQueryParameter("systemeid", number.toString()).addQueryParameter("romtype", "rom")
            .addQueryParameter("romnom", fileName).apply { if (sizeBytes > 0) addQueryParameter("romtaille", sizeBytes.toString()) }.build()
        val medias = get(url, Answer.serializer())?.response?.jeu?.medias.orEmpty()
        val order = (FileNameTags.parse(fileName).regions.ifEmpty { regions }.mapNotNull { Regions[it] } + listOf("wor", "us", "eu", "ss", "jp")).distinct()
        return Types.mapValues { (_, types) ->
            medias.filter { it.type in types && it.parent == "jeu" }
                .sortedWith(compareBy({ order.indexOf(it.region).let { at -> if (at < 0) order.size else at } }, { types.indexOf(it.type) }))
                .mapNotNull { withoutAccount(it.url) }.distinct()
        }.filterValues { it.isNotEmpty() }
    }

    private fun address(call: String): HttpUrl.Builder = base.newBuilder().addPathSegments("api2/$call").addQueryParameter("output", "json")

    private fun withoutAccount(url: String): String? = url.toHttpUrlOrNull()?.newBuilder()?.apply { Secret.forEach(::removeAllQueryParameters) }?.build()?.toString()

    /** Null when the site does not know the game. */
    private suspend fun <T> get(url: HttpUrl, format: KSerializer<T>): T? = asking.withLock {
        withContext(Dispatchers.IO) {
            client().newCall(Request.Builder().url(url).build()).execute().use { response ->
                when (response.code) {
                    404 -> return@withContext null
                    401, 403 -> throw ScreenScraperLoginException()
                    423, 426, 429, 430, 431 -> throw ScreenScraperBusyException()
                }
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                try {
                    json.decodeFromString(format, response.body.string())
                } catch (e: IllegalArgumentException) {
                    throw IOException("ScreenScraper answered with something else", e)
                }
            }
        }
    }

    /** Signs what goes to the site, also when a picture is loaded, so that the account is never part of an address that is kept. */
    val signer = object : Interceptor {
        private val one = Semaphore(1)

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val host = request.url.host
            if (!available || host != base.host && host != "screenscraper.fr" && !host.endsWith(".screenscraper.fr") || !request.url.encodedPath.startsWith("/api2/")) return chain.proceed(request)
            // The account goes out encrypted or not at all, except to a stand-in on this device.
            if (!request.url.isHttps && host != base.host) throw IOException("ScreenScraper is only asked over https")
            val url = request.url.newBuilder().setQueryParameter("devid", developer.id).setQueryParameter("devpassword", developer.password).setQueryParameter("softname", "Brekitt")
            if (request.url.queryParameter("ssid") == null) settings.screenScraperPassword?.let {
                url.setQueryParameter("ssid", settings.current.prefs.ssUser).setQueryParameter("sspassword", it)
            }
            one.acquire()
            try {
                return chain.proceed(request.newBuilder().url(url.build()).build())
            } finally {
                one.release()
            }
        }
    }

    @Serializable private data class Answer(val response: Inside = Inside())
    @Serializable private data class Inside(val ssuser: User? = null, val jeu: Game? = null)
    @Serializable private data class User(val id: String = "")
    @Serializable private data class Game(val medias: List<Media> = emptyList())
    @Serializable private data class Media(val type: String = "", val parent: String = "", val url: String = "", val region: String = "")

    companion object {
        const val Site = "https://api.screenscraper.fr"
        private val Secret = listOf("devid", "devpassword", "softname", "ssid", "sspassword")

        /** The site's names for the kinds, the preferred one first. */
        private val Types = mapOf(
            ArtKind.Logo to listOf("wheel-hd", "wheel"), ArtKind.Background to listOf("fanart"), ArtKind.Cover to listOf("box-2D"),
            ArtKind.Screenshot to listOf("ss", "sstitle"), ArtKind.Cartridge to listOf("support-2D"), ArtKind.Case to listOf("box-3D"),
        )
        private val Regions = mapOf(
            "USA" to "us", "Europe" to "eu", "Japan" to "jp", "World" to "wor", "Germany" to "de", "France" to "fr", "Spain" to "sp", "Italy" to "it",
            "Australia" to "au", "Brazil" to "br", "Korea" to "kr", "China" to "cn", "Asia" to "asi", "Canada" to "ca", "UK" to "uk", "United Kingdom" to "uk",
        )

        /** The site's numbers for Brekitt's consoles. */
        private val Systems: Map<String, Int> = (
            "genesis 1,sms 2,nes 3,snes 4,gb 9,gbc 10,virtualboy 11,gba 12,ngc 13,n64 14,nds 15,wii 16,3ds 17,wiiu 18,sega32 19,segacd 20,gamegear 21,saturn 22," +
                "dc 23,neo-geo-pocket 25,atari2600 26,jaguar 27,lynx 28,3do 29,ngage 30,tg16 31,xbox 32,xbox360 33,atari5200 40,atari7800 41,atari-st 42,atari800 43," +
                "wonderswan 45,wonderswan-color 46,colecovision 48,naomi 56,psx 57,ps2 58,ps3 59,ps4 60,psp 61,psvita 62,amiga 64,acpc 65,c64 66,stv 69,neo-geo-cd 70," +
                "pc-fx 72,vic-20 73,zxs 76,zx81 77,x68000 79,fairchild-channel-f 80,neo-geo-pocket-color 82,appleii 86,colecoadam 89,vectrex 102,odyssey-2 104,videopac-g7400 104," +
                "supergrafx 105,fds 106,sg1000 109,msx 113,turbografx-cd 114,intellivision 115,msx2 116,scummvm 123,amiga-cd32 130,philips-cd-i 133,dos 135,win 138," +
                "neogeoaes 142,neogeomvs 68,atari-jaguar-cd 171,supervision 207,pc-9800-series 208,openbor 214,uzebox 216,x1 220,pc-8800-series 221,switch 225,pico 234,sega-pico 250,fm-towns 253,c16 99,c-plus-4 99,atomiswave 53,amstrad-gx4000 87,pokemon-mini 211,switch-2 296," +
                "commodore-cdtv 129,mac 146,bbcmicro 37,cpet 240,spectravideo 218,win9x 138,win3x 136,g-and-w 52,mega-duck-slash-cougar-boy 90,super-acan 100,creativision 241," +
                "arcadia-2001 94,vc-4000 281,game-dot-com 121,epoch-super-cassette-vision 67,epoch-cassette-vision 300,sufami-turbo 108"
            ).split(',').associate { it.substringBefore(' ') to it.substringAfter(' ').toInt() }
    }
}
