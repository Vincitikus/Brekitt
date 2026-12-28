package com.vincitikus.emulationstore.data.emuready

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What an emulator's file for a game held before the app wrote to it (null when there was none), and
 * what the app wrote. [id] is the game's id in the emulator, where the file's name cannot be found out from the game alone.
 */
@Serializable
data class OldSettings(val original: String?, val written: String, val id: String? = null)

/** A game that was started with settings just picked. [tried] are the reports picked for it one after the other. */
@Serializable
data class SettingsTrial(val gameKey: String, val emulator: String, val tried: Set<String>, val startedAt: Long)

/**
 * Remembers how to put a game's own settings back, and which start is the first with new ones. It
 * is kept in a file, because Android may stop the app while a game runs.
 */
class SettingsMemory(private val store: File) {
    @Serializable
    private data class Notes(val old: Map<String, OldSettings> = emptyMap(), val trial: SettingsTrial? = null)

    private val json = Json { ignoreUnknownKeys = true }
    private var notes = runCatching { json.decodeFromString(Notes.serializer(), store.readText()) }.getOrDefault(Notes())

    @Synchronized
    fun old(key: String): OldSettings? = notes.old[key]

    /** Remembers [old] for [key]; null forgets it. */
    @Synchronized
    fun keep(key: String, old: OldSettings?) = save(notes.copy(old = if (old == null) notes.old - key else notes.old + (key to old)))

    @Synchronized
    fun started(trial: SettingsTrial) = save(notes.copy(trial = trial))

    /**
     * The user is back from [gameKey]: the start with new settings, when that was only a moment
     * ago. Each such start is answered once, however long the game was played.
     */
    @Synchronized
    fun cameBack(gameKey: String, now: Long = System.currentTimeMillis()): SettingsTrial? {
        val trial = notes.trial?.takeIf { it.gameKey == gameKey } ?: return null
        save(notes.copy(trial = null))
        return trial.takeIf { now - it.startedAt in 0..Quickly }
    }

    private fun save(next: Notes) {
        if (next == notes) return
        store.parentFile?.mkdirs()
        val fresh = File(store.path + ".new")
        fresh.writeText(json.encodeToString(Notes.serializer(), next))
        if (!fresh.renameTo(store)) throw java.io.IOException("The old settings could not be remembered")
        notes = next
    }

    private companion object {
        const val Quickly = 60_000L
    }
}
