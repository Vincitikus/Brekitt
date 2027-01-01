package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Remembers the pictures the user chose for consoles and games. A choice is a web address, or a
 * file in [pictures]: pictures from this device are copied there, so they stay when the original goes.
 */
class ArtPicks(private val file: File, private val pictures: File) {
    private val _choices = MutableStateFlow(ArtChoices(read()))
    val choices: StateFlow<ArtChoices> = _choices.asStateFlow()
    private val lock = Mutex()

    /** Null as the picture puts the original back. */
    suspend fun set(key: String, kind: ArtKind, picture: String?) = setAll(mapOf(key to mapOf(kind to picture)))

    suspend fun setAll(changes: Map<String, Map<ArtKind, String?>>) = change { before ->
        before + changes.mapValues { (key, kinds) ->
            buildMap {
                putAll(before[key].orEmpty())
                for ((kind, picture) in kinds) if (picture == null) remove(kind) else put(kind, picture)
            }
        }
    }

    /** Puts every original picture of these consoles and games back. */
    suspend fun reset(keys: Collection<String>) = change { it - keys.toSet() }

    suspend fun clear() = change { emptyMap() }

    /** Copies a picture from this device and returns what to pass to [set]. */
    suspend fun keep(input: InputStream): String = withContext(Dispatchers.IO) {
        pictures.mkdirs()
        val target = File(pictures, UUID.randomUUID().toString())
        try {
            input.use { from -> target.outputStream().use(from::copyTo) }
        } catch (e: java.io.IOException) {
            target.delete()
            throw e
        }
        target.path
    }

    /** The same for one of many pictures: made as small as those from the web. */
    suspend fun keepSmall(file: File): String = keep((withContext(Dispatchers.Default) { ArtShrinker.shrink(file.readBytes()) } ?: throw java.io.IOException("Not a picture: ${file.name}")).inputStream())

    private suspend fun change(transform: (Map<String, Map<ArtKind, String>>) -> Map<String, Map<ArtKind, String>>) = lock.withLock {
        val before = _choices.value.map
        val after = transform(before).filterValues { it.isNotEmpty() }
        withContext(Dispatchers.IO) {
            val part = File(file.path + ".part")
            part.writeText(Codec.encodeToString(Format, after))
            if (!part.renameTo(file)) { part.copyTo(file, overwrite = true); part.delete() }
            // Copies nothing points to any more. Only files in the app's own folder are ever deleted.
            val used = after.values.flatMapTo(HashSet()) { it.values }
            before.values.flatMap { it.values }.filter { it !in used && File(it).parentFile == pictures }.forEach { File(it).delete() }
        }
        _choices.value = ArtChoices(after)
    }

    private fun read(): Map<String, Map<ArtKind, String>> {
        if (!file.exists()) return emptyMap()
        return runCatching { Codec.decodeFromString(Format, file.readText()) }
            .onFailure { AppLog.warn("Art", "The chosen pictures could not be read", it) }.getOrDefault(emptyMap())
    }

    private companion object {
        val Codec = Json { ignoreUnknownKeys = true }
        val Format = MapSerializer(String.serializer(), MapSerializer(ArtKind.serializer(), String.serializer()))
    }
}
