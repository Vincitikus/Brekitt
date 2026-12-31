package com.vincitikus.brekitt.data.drivers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.vincitikus.brekitt.data.emulators.DocumentTree
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.util.AppLog
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** An emulator on this device that can be given a graphics driver. */
data class DriverEmulator(val id: String, val name: String, val packageName: String, val place: DriverPlace) {
    val authority: String get() = packageName + place.suffix

    /** The driver that is recommended for it, by its file. */
    val recommended: String? get() = DriverCatalog.Recommended.file.takeIf { place == DriverPlace.Zip }
}

/** The driver an emulator uses: its file's name without the ending, or null for the device's own driver. */
data class DriverInUse(val stem: String?)

/** Finds, downloads and sets the graphics drivers emulators can use in place of the device's own. */
class GpuDrivers(
    private val context: Context, private val client: OkHttpClient, private val site: String = "https://api.github.com",
    private val shared: () -> File = Environment::getExternalStorageDirectory,
    private val findChip: () -> GpuChip? = GpuChip::ofDevice,
) {
    // Emulators keep their own copy, so Android may clear these when space runs out.
    private val dir get() = File(context.cacheDir, "gpu-drivers").apply { mkdirs() }
    private val known get() = File(dir, "list.json")
    private val working = Mutex()
    private var found: GpuChip? = null

    /** This device's graphics chip; null when it cannot be read. */
    suspend fun chip(): GpuChip? = found ?: withContext(Dispatchers.IO) { findChip() }.also {
        found = it
        AppLog.info("Drivers", "Graphics chip: ${it?.name ?: "unknown"}")
    }

    /** The installed emulators that can be given a driver. */
    fun emulators(): List<DriverEmulator> = Supported.mapNotNull { (id, place) ->
        val emulator = EmulatorCatalog.all.first { it.id == id }
        (emulator.packages + EmulatorCatalog.learned[id].orEmpty()).firstOrNull { name -> runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess }
            ?.let { DriverEmulator(id, emulator.name, it, place) }
    }

    /** The emulator's whole folder. It calls it "root", but "root/" once the user has picked it. */
    private fun isWholeFolder(emulator: DriverEmulator, tree: Uri) =
        tree.authority == emulator.authority && DocumentsContract.getTreeDocumentId(tree).trimEnd('/') == WholeFolder

    private fun opened(emulator: DriverEmulator): Uri? =
        context.contentResolver.persistedUriPermissions.firstOrNull { it.isWritePermission && isWholeFolder(emulator, it.uri) }?.uri

    fun needsFolder(emulator: DriverEmulator): Boolean = opened(emulator) == null

    /** Where the folder picker should open. */
    fun folderStart(emulator: DriverEmulator): Uri = DocumentsContract.buildRootUri(emulator.authority, WholeFolder)

    /** Keeps the user's permission for the folder [tree]. False when it is not the emulator's own. */
    fun acceptFolder(emulator: DriverEmulator, tree: Uri): Boolean = isWholeFolder(emulator, tree) && runCatching {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }.onFailure { AppLog.warn("Drivers", "The permission for the emulator's folder could not be kept", it) }.isSuccess

    /** What [emulator] uses now; null when its folder is not open to this app or cannot be read. */
    suspend fun inUse(emulator: DriverEmulator): DriverInUse? = withContext(Dispatchers.IO) {
        val tree = opened(emulator) ?: return@withContext null
        runCatching {
            val (folder, name) = emulator.place.settings
            val files = DocumentTree(context.contentResolver, tree)
            val path = files.read(files.folder(folder), name)?.decodeToString()?.let(emulator.place::read).orEmpty()
            DriverInUse(path.trimEnd('/').substringAfterLast('/').removeSuffix(".zip").ifEmpty { null })
        }.onFailure { AppLog.warn("Drivers", "The driver of ${emulator.name} could not be read", it) }.getOrNull()
    }

    /** The files of the drivers that need no download. */
    suspend fun downloaded(): Set<String> = withContext(Dispatchers.IO) { dir.list().orEmpty().filter { it.endsWith(".zip", ignoreCase = true) }.toSet() }

    /** The drivers known from earlier, for a start without waiting. */
    private fun remembered(): List<GpuDriver> = runCatching { Json.decodeFromString<List<GpuDriver>>(known.readText()) }.getOrDefault(emptyList())

    /** What a driver by its file's name is called. */
    fun nameOf(stem: String): String = (listOf(DriverCatalog.Recommended) + remembered()).firstOrNull { it.file == "$stem.zip" }?.name ?: DriverCatalog.name(stem)

    /**
     * The drivers [emulator] can use on this device, the recommended one first and then the newest.
     * A project that cannot be reached is shown as it was last time.
     */
    suspend fun list(emulator: DriverEmulator, chip: GpuChip): List<GpuDriver> = withContext(Dispatchers.IO) {
        val before = remembered()
        val current = known.isFile && System.currentTimeMillis() - known.lastModified() in 0..FreshMs
        val all = if (current) before else coroutineScope {
            val answers = DriverCatalog.Projects.map { project ->
                async {
                    runCatching {
                        client.newCall(Request.Builder().url("$site/repos/${project.owner}/${project.name}/releases?per_page=${project.releases}").build()).execute().use { answer ->
                            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
                            DriverCatalog.parse(answer.body.string(), project, Build.MANUFACTURER.orEmpty())
                        }
                    }.onFailure {
                        currentCoroutineContext().ensureActive()
                        AppLog.warn("Drivers", "${project.name} could not be read", it)
                    }.getOrNull()
                }
            }.awaitAll()
            val merged = DriverCatalog.Projects.zip(answers).flatMap { (project, now) -> now ?: before.filter { "/${project.owner}/${project.name}/" in it.url } }
            // Only a full answer is taken for the whole truth; after any other the next visit asks again.
            if (answers.any { it != null }) {
                known.writeText(Json.encodeToString(merged))
                if (answers.any { it == null }) known.setLastModified(1)
            }
            merged
        }
        (listOf(DriverCatalog.Recommended) + all).distinctBy { it.file }
            .filter { it.fits(chip, Build.VERSION.SDK_INT) && (!it.isSet || emulator.place == DriverPlace.Zip) }
            .sortedWith(compareByDescending<GpuDriver> { it.file == emulator.recommended }.thenByDescending { it.published })
    }

    /** Has [emulator] use [driver], or the device's own when it is null. [progress] runs from 0 to 1 while it is downloaded. Throws when it fails. */
    suspend fun use(emulator: DriverEmulator, driver: GpuDriver?, progress: (Float) -> Unit = {}) = withContext(Dispatchers.IO) {
        working.withLock {
            val tree = DocumentTree(context.contentResolver, opened(emulator) ?: throw IOException("${emulator.name}'s folder is not open to this app"))
            val zip = driver?.let { fetch(it, progress) }
            val inside = zip?.let { emulator.place.put(tree, driver.file, it) }
            val base = File(shared(), "Android/data/${emulator.packageName}/files")
            val (path, name) = emulator.place.settings
            val folder = tree.folder(path)
            val before = tree.read(folder, name)?.decodeToString()
            val after = emulator.place.change(before.orEmpty(), if (inside == null) "" else File(base, inside).path)
            if (after != before) try {
                tree.replace(folder, name, after.toByteArray())
            } catch (e: Exception) {
                if (before != null) runCatching { tree.replace(folder, name, before.toByteArray()) }
                throw e
            }
            AppLog.info("Drivers", "${emulator.name} uses ${driver?.name ?: "the device's own driver"}")
        }
    }

    private suspend fun fetch(driver: GpuDriver, progress: (Float) -> Unit): File {
        val zip = File(dir, driver.file)
        if (zip.isFile) return zip
        val part = File(zip.path + ".part")
        try {
            val sum = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(driver.url).build()).execute().use { answer ->
                if (!answer.isSuccessful) throw IOException("HTTP ${answer.code} for ${driver.url}")
                val total = answer.body.contentLength()
                val input = answer.body.byteStream()
                part.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        sum.update(buffer, 0, read)
                        done += read
                        if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (driver.sha256 != null && sum.digest().joinToString("") { "%02x".format(it) } != driver.sha256) throw IOException("${driver.file} arrived damaged")
            DriverPlace.check(part, Build.VERSION.SDK_INT)
            if (!part.renameTo(zip)) throw IOException("${driver.file} could not be kept")
            return zip
        } finally {
            part.delete()
        }
    }

    private companion object {
        const val WholeFolder = "root"
        const val FreshMs = 60 * 60 * 1000L

        /** By emulator id. The others keep the driver where no other app can put one. */
        val Supported = listOf("eden" to DriverPlace.Zip, "cemu" to DriverPlace.Folder, "dufolium" to DriverPlace.Zip)
    }
}
