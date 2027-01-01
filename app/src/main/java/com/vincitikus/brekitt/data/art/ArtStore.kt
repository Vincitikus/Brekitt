package com.vincitikus.brekitt.data.art

import coil3.disk.DiskCache
import coil3.disk.directory
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps covers, screenshots and other pictures on the device, so they show at once, also with
 * the server off. Each is shrunk when it arrives (see [ArtShrinker]).
 *
 * It lies outside the system's cache folder: Android empties that when storage runs low, which
 * is the normal state of a device full of games. When its own limit is reached, the pictures
 * not looked at for the longest time go first.
 */
class ArtStore(
    private val client: OkHttpClient,
    directory: File,
    private val sources: () -> List<Source>,
    private val scope: CoroutineScope,
    private val maxBytes: Long = limitFor(directory),
    private val drawing: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val disk = DiskCache.Builder().directory(directory).maxSizeBytes(maxBytes).build()
    private val refreshing = ConcurrentHashMap.newKeySet<String>()
    private val shrinking = Semaphore(2)

    /** Told the key of a picture that turned out to have changed on the server. */
    @Volatile var onChanged: (String) -> Unit = {}

    val sizeBytes: Long get() = disk.size

    /** False when pictures fetched ahead would soon push out others. */
    val hasRoom: Boolean get() = disk.size < maxBytes / 10 * 9

    enum class Kept { Saved, Missing, Failed }

    /**
     * What a picture is kept under. One from the user's own server is named after the server and
     * its path there, so it stays the same on every address of that server and after every scan.
     */
    fun keyOf(url: String): String = own(url)?.let { (source, path) -> source.id + "/" + path.replace(ScanDate, "") } ?: url

    /** The picture's bytes, from the device when it is there. Throws when it can't be had. */
    suspend fun load(url: String): ByteArray {
        val key = keyOf(url)
        val saved = withContext(Dispatchers.IO) { read(key) }
        val note = saved?.first
        if (note != null && note.missingSince == null) {
            // The kept one is shown right away; whether the server has a newer one is found out behind it.
            if (note.version != versionOf(url)) refresh(key, url, note)
            return saved.second
        }
        if (note != null && isStillMissing(note, url)) throw NoSuchPicture()
        return fetch(key, url, null) ?: throw IOException("The server sent no picture.")
    }

    /** Whether the picture is on the device. */
    suspend fun has(url: String): Boolean = withContext(Dispatchers.IO) { readNote(keyOf(url))?.let { it.missingSince == null } == true }

    /** Puts the picture on the device without showing it, and says whether it is there now. */
    suspend fun keep(url: String): Kept = try {
        val key = keyOf(url)
        val note = withContext(Dispatchers.IO) { readNote(key) }
        when {
            note == null || note.missingSince != null -> load(url)
            // Asked here and not behind it, so a whole library is not asked about all at once.
            note.version != versionOf(url) -> if (fetch(key, url, note) != null) onChanged(key)
        }
        Kept.Saved
    } catch (e: CancellationException) {
        throw e
    } catch (_: NoSuchPicture) {
        Kept.Missing
    } catch (_: IOException) {
        Kept.Failed
    }

    /** Deletes every picture. They come back as they are looked at. */
    fun clear() = disk.clear()

    fun close() = disk.shutdown()

    private fun isStillMissing(note: Note, url: String) =
        note.version == versionOf(url) && now() - (note.missingSince ?: 0) in 0 until AskAgainAfterMs

    private fun refresh(key: String, url: String, note: Note) {
        if (!refreshing.add(key)) return
        scope.launch {
            try {
                if (fetch(key, url, note) != null) onChanged(key)
            } catch (_: IOException) {
                // The kept picture stays, and the next look at it asks again.
            } finally {
                refreshing.remove(key)
            }
        }
    }

    /** Downloads, shrinks and keeps. Null when the server says that [known] is still the same picture. */
    private suspend fun fetch(key: String, url: String, known: Note?): ByteArray? {
        val address = url.toHttpUrlOrNull() ?: throw IOException("Not a web address.")
        val request = Request.Builder().url(address).header("Accept", "image/webp,image/*,*/*;q=0.8")
        known?.etag?.let { request.header("If-None-Match", it) }
        known?.modified?.let { request.header("If-Modified-Since", it) }
        val version = versionOf(url)
        val (note, raw) = runInterruptible(Dispatchers.IO) {
            client.newCall(request.build()).execute().use { response ->
                when {
                    known != null && (response.code == 304 || response.code in Gone) -> {
                        write(key, known.copy(version = version), null)
                        return@runInterruptible null
                    }
                    response.code in Gone -> {
                        write(key, Note(version, missingSince = now()), ByteArray(0))
                        throw NoSuchPicture()
                    }
                    !response.isSuccessful -> throw IOException("The server answered ${response.code}.")
                }
                if (response.body.contentLength() > MaxDownloadBytes) throw IOException("The picture is too large.")
                val source = response.body.source()
                if (source.request(MaxDownloadBytes + 1)) throw IOException("The picture is too large.")
                Note(version, response.header("ETag"), response.header("Last-Modified")) to source.readByteArray()
            }
        } ?: return null
        val kept = shrinking.withPermit { withContext(drawing) { ArtShrinker.shrink(raw, cutOut = url.endsWith(CutOut)) } }
            ?: throw IOException("The server's answer is not a picture.")
        withContext(Dispatchers.IO) { write(key, note, kept) }
        return kept
    }

    private fun readNote(key: String): Note? = disk.openSnapshot(key)?.use { snapshot ->
        runCatching { disk.fileSystem.read(snapshot.metadata) { Note.parse(readUtf8()) } }.getOrNull()
    }

    private fun read(key: String): Pair<Note, ByteArray>? = disk.openSnapshot(key)?.use { snapshot ->
        runCatching {
            disk.fileSystem.read(snapshot.metadata) { Note.parse(readUtf8()) } to disk.fileSystem.read(snapshot.data) { readByteArray() }
        }.getOrNull()
    }

    /** Null [bytes] leaves the picture as it is. A full device only means that nothing is kept. */
    private fun write(key: String, note: Note, bytes: ByteArray?) {
        val picture = bytes ?: read(key)?.second ?: return
        val editor = disk.openEditor(key) ?: return
        try {
            disk.fileSystem.write(editor.metadata) { writeUtf8(note.toString()) }
            disk.fileSystem.write(editor.data) { write(picture) }
            editor.commit()
        } catch (e: IOException) {
            try { editor.abort() } catch (_: IOException) {}
            AppLog.warn("Art", "A picture could not be kept: ${e.message}")
        }
    }

    /** The source a picture belongs to, and its path there. */
    private fun own(url: String): Pair<Source, String>? = sources().filter { it.type.usesHttp }
        .flatMap { source -> source.endpoints.map { source to it.trimEnd('/') + "/" } }
        .filter { (_, base) -> url.startsWith(base) }
        .maxByOrNull { (_, base) -> base.length }
        ?.let { (source, base) -> source to url.removePrefix(base) }

    /** RomM adds the date of the game's last change, which every scan moves, whether or not the picture changed. */
    private fun versionOf(url: String): String = own(url)?.let { (_, path) -> ScanDate.find(path)?.groupValues?.get(1) }.orEmpty()

    private class NoSuchPicture : IOException("The server has no such picture.")

    /** What is known about a kept picture. [missingSince] is set when the server had none. */
    private data class Note(val version: String, val etag: String? = null, val modified: String? = null, val missingSince: Long? = null) {
        override fun toString() = listOf(version, etag.orEmpty(), modified.orEmpty(), missingSince?.toString().orEmpty()).joinToString("\n")

        companion object {
            fun parse(text: String): Note {
                val lines = text.split('\n')
                fun line(i: Int) = lines.getOrNull(i)?.takeIf { it.isNotEmpty() }
                return Note(line(0).orEmpty(), line(1), line(2), line(3)?.toLongOrNull())
            }
        }
    }

    companion object {
        private val ScanDate = Regex("""[?&]ts=([^&]*)$""")
        private val Gone = setOf(404, 410)
        private const val AskAgainAfterMs = 7L * 24 * 60 * 60_000
        private const val MaxDownloadBytes = 40L * 1024 * 1024
        private const val MB = 1024L * 1024

        private fun limitFor(directory: File): Long =
            limitOf(generateSequence(directory) { it.parentFile }.firstOrNull { it.exists() }?.totalSpace ?: 0L)

        /** 5 GB, or on a device with less than 100 GB of storage a twentieth of it. */
        /** At the end of the address of a cartridge or disc that may have been scanned on white paper, which is then taken away. It is never sent. */
        const val CutOut = "#cut"

        fun limitOf(storage: Long): Long = (storage / 20).coerceIn(256 * MB, 5 * 1024 * MB)
    }
}
