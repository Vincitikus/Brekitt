package com.vincitikus.emulationstore.data.emulators

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.vincitikus.emulationstore.data.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Puts cores into RetroArch, so that nobody has to download them inside it.
 *
 * RetroArch loads cores only from its private folder. It offers that folder to the system's
 * folder picker, so the user opens it for this app once and cores can be added from then on. The
 * cores come from the place RetroArch's own core downloader uses.
 */
class CoreInstaller(
    private val context: Context, private val client: OkHttpClient, private val cores: String = "https://buildbot.libretro.com/nightly/android/latest",
    private val support: String = "https://buildbot.libretro.com/assets/system",
    private val shared: () -> File = Environment::getExternalStorageDirectory,
) {

    /** [Unknown]: the user has not opened RetroArch's folder for this app, so it cannot look. */
    enum class CoreState { Ready, Missing, Unknown }

    private fun authority(packageName: String) = "$packageName.documents"

    /**
     * Where the folder picker should open: RetroArch's private folder. As a root, because Android
     * opens an app's folder by its document only when the app can tell the way to it, and RetroArch cannot.
     */
    fun start(packageName: String): Uri {
        val dir = runCatching { context.packageManager.getApplicationInfo(packageName, 0).dataDir }.getOrNull() ?: "/data/user/0/$packageName"
        return DocumentsContract.buildRootUri(authority(packageName), dir)
    }

    /** The path from the picked folder to the cores folder, or null when the pick is neither RetroArch's folder nor its cores folder. */
    private fun coresIn(packageName: String, tree: Uri): String? {
        if (tree.authority != authority(packageName)) return null
        val picked = DocumentsContract.getTreeDocumentId(tree).trimEnd('/')
        return when {
            // Its folder on shared storage has the same name, but no core is loaded from there.
            "/Android/" in picked -> null
            picked.endsWith("/$packageName") -> CoresFolder
            picked.endsWith("/$packageName/$CoresFolder") -> ""
            else -> null
        }
    }

    /** Keeps the user's permission for the folder [tree]. False when it is not the one RetroArch loads cores from. */
    fun accept(packageName: String, tree: Uri): Boolean {
        if (coresIn(packageName, tree) == null) return false
        return runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.onFailure { AppLog.warn("Cores", "The permission for RetroArch's folder could not be kept", it) }.isSuccess
    }

    private fun opened(packageName: String): Uri? =
        context.contentResolver.persistedUriPermissions.firstOrNull { it.isWritePermission && coresIn(packageName, it.uri) != null }?.uri

    suspend fun state(packageName: String, core: String): CoreState = withContext(Dispatchers.IO) {
        val tree = opened(packageName) ?: return@withContext CoreState.Unknown
        runCatching {
            val folder = DocumentTree(context.contentResolver, tree)
            if (folder.has(folder.folder(coresIn(packageName, tree)!!), fileName(core)) && supportFile(core)?.isFile != false) CoreState.Ready else CoreState.Missing
        }.getOrElse {
            AppLog.warn("Cores", "RetroArch's folder could not be read", it)
            CoreState.Unknown
        }
    }

    /** The file [core] starts nothing without and that comes with RetroArch, not with the games; null when it needs none. */
    private fun supportFile(core: String): File? = Support[core]?.let { (_, name) -> File(File(shared(), EmulatorBios.RetroArchFolder), name) }

    /** Downloads [core] and puts it into RetroArch. [progress] runs from 0 to 1. Throws when either fails. */
    suspend fun install(packageName: String, core: String, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val tree = opened(packageName) ?: throw IOException("RetroArch's folder is not open to this app")
        val folder = DocumentTree(context.contentResolver, tree)
        val into = folder.folder(coresIn(packageName, tree)!!)
        if (!folder.has(into, fileName(core))) {
            fetch("$cores/${abi(packageName)}/${fileName(core)}.zip", core, fileName(core), progress) { open -> folder.writeWhole(into, fileName(core), open) }
        }
        supportFile(core)?.takeIf { !it.isFile }?.let { file ->
            fetch("$support/${Support.getValue(core).first}", core, file.name, progress) { open ->
                val part = File(file.apply { parentFile?.mkdirs() }.path + ".part")
                open().use { input -> part.outputStream().use { input.copyTo(it) } }
                if (!part.renameTo(file)) throw IOException("${file.name} could not be put in place")
            }
        }
        AppLog.info("Cores", "Installed $core in $packageName")
    }

    /** Downloads the zip at [url] and hands the file [name] in it to [use]. */
    private suspend fun fetch(url: String, core: String, name: String, progress: (Float) -> Unit, use: (() -> InputStream) -> Unit) {
        val zip = File(File(context.cacheDir, "cores").apply { mkdirs() }, "$core.zip")
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
                val total = response.body.contentLength()
                val input = response.body.byteStream()
                zip.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            ZipFile(zip).use { packed ->
                val entry = packed.getEntry(name) ?: throw IOException("$name is not in its zip")
                use { packed.getInputStream(entry) }
            }
        } finally {
            zip.delete()
        }
    }

    /** The processor type [packageName] was installed for; a 32-bit RetroArch cannot load 64-bit cores. */
    private fun abi(packageName: String): String {
        val folder = runCatching { context.packageManager.getApplicationInfo(packageName, 0).nativeLibraryDir }.getOrNull()?.substringAfterLast('/')
        return when (folder) {
            "arm64" -> "arm64-v8a"
            "arm" -> "armeabi-v7a"
            "x86", "x86_64" -> folder
            else -> Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        }
    }

    private fun fileName(core: String) = "${core}_libretro_android.so"

    private companion object {
        const val CoresFolder = "cores"

        /** By core: the zip among RetroArch's own system files, and the file in it that belongs in RetroArch's system folder. */
        val Support = mapOf("ecwolf" to ("ECWolf.zip" to "ecwolf.pk3"))
    }
}
