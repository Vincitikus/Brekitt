package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * Remembers which pictures the art sites had for games whose own source has none, so that no site is asked about the
 * same game over and over. These are not the user's choices: a picture from the game's own source comes before them.
 */
class FoundArt(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    @Serializable
    data class Notes(
        /** Web addresses by game key. */
        val pictures: Map<String, Map<ArtKind, String>> = emptyMap(),
        /** When the sites that take an account were last asked about a game. */
        val asked: Map<String, Long> = emptyMap(),
    )

    private val _notes = MutableStateFlow(read())
    val notes: StateFlow<Notes> = _notes.asStateFlow()
    private val writing = Mutex()
    @Volatile private var saved = _notes.value

    fun of(gameKey: String, kind: ArtKind): String? = notes.value.pictures[gameKey]?.get(kind)

    fun put(gameKey: String, pictures: Map<ArtKind, String>) = _notes.update { it.copy(pictures = it.pictures + (gameKey to it.pictures[gameKey].orEmpty() + pictures)) }

    fun wasAsked(gameKey: String): Boolean = now() - (notes.value.asked[gameKey] ?: 0) in 0 until AskAgainAfterMs

    fun asked(gameKey: String) = _notes.update { it.copy(asked = it.asked + (gameKey to now())) }

    /** After an account was added: every site has not been asked then. */
    suspend fun askAgain() { _notes.update { it.copy(asked = emptyMap()) }; save() }

    suspend fun clear() { _notes.value = Notes(); save() }

    suspend fun save() = writing.withLock {
        val now = _notes.value
        if (now === saved) return@withLock
        withContext(Dispatchers.IO) {
            try {
                val part = File(file.path + ".part")
                part.writeText(Codec.encodeToString(Notes.serializer(), now))
                if (!part.renameTo(file)) { part.copyTo(file, overwrite = true); part.delete() }
                saved = now
            } catch (e: IOException) {
                AppLog.warn("Art", "What was found could not be saved", e)
            }
        }
    }

    private fun read(): Notes = if (!file.exists()) Notes() else
        runCatching { Codec.decodeFromString(Notes.serializer(), file.readText()) }.getOrDefault(Notes())

    private companion object {
        val Codec = Json { ignoreUnknownKeys = true }
        const val AskAgainAfterMs = 30L * 24 * 60 * 60_000
    }
}
