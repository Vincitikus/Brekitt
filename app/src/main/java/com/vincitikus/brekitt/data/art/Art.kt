package com.vincitikus.brekitt.data.art

import kotlinx.serialization.Serializable

/** The pictures a card can have. A console has the first two, a game all of them, except that only discs have a case. */
@Serializable
enum class ArtKind {
    Logo, Background, Cover, Screenshot, Cartridge,

    /** What a disc came in. */
    Case;

    companion object {
        val OfConsole = listOf(Logo, Background)
        val OfGame = listOf(Cover, Background, Logo, Screenshot, Cartridge)
    }
}

private const val GamePrefix = "game:"

/** What the art choices are kept under: one key per console and per game. */
object ArtKey {
    fun console(system: String) = "console:$system"
    fun game(gameKey: String) = GamePrefix + gameKey
}

/** The user's own pictures, by [ArtKey] and kind. What is not in here shows the picture it came with. */
data class ArtChoices(val map: Map<String, Map<ArtKind, String>> = emptyMap()) {
    fun console(system: String, kind: ArtKind): String? = map[ArtKey.console(system)]?.get(kind)
    fun game(gameKey: String, kind: ArtKind): String? = map[ArtKey.game(gameKey)]?.get(kind)

    /** The chosen covers by game key, for the library, whose covers show everywhere. */
    fun covers(): Map<String, String> = buildMap {
        for ((key, kinds) in map) kinds[ArtKind.Cover]?.let { if (key.startsWith(GamePrefix)) put(key.removePrefix(GamePrefix), it) }
    }
}
