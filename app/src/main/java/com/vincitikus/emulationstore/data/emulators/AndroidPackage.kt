package com.vincitikus.emulationstore.data.emulators

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.vincitikus.emulationstore.data.util.AppLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipFile

/**
 * Installs an Android app that comes as a package of several parts (.xapk, .apks, .apkm): a zip
 * with a main app file, further ones for a kind of processor, a screen or a language, and in an
 * .xapk sometimes large data files. All parts are handed to Android together; it asks before it
 * installs.
 */
object AndroidPackage {
    enum class Outcome { Installed, Cancelled, NoDataAccess, WrongDevice, OtherSigner, Failed }

    /** Thrown before anything is written when the storage is too full. */
    class NoSpace(val missing: Long) : Exception()

    /** The main app file among [files] (name to size), or null when there is none. */
    fun main(files: Map<String, Long>): String? {
        val apps = apps(files.keys)
        fun named(name: String) = apps.firstOrNull { it.substringAfterLast('/').equals(name, ignoreCase = true) }
        return named("base.apk") ?: named("base-master.apk") ?: apps.filter { abi(it) == null && !isSplit(it) }.maxByOrNull { files.getValue(it) }
    }

    /**
     * The app files to install on a device with [abis], best first. Parts for a processor are
     * narrowed to the best kind this device has. Parts for screens and languages are all taken:
     * they are small, and Android uses the fitting ones. Null when none is for this device.
     */
    fun parts(files: Map<String, Long>, abis: List<String>): List<String>? {
        val main = main(files) ?: return null
        val rest = apps(files.keys) - main
        val offered = rest.mapNotNull(::abi).toSet()
        val best = abis.map { it.replace('-', '_') }.firstOrNull { it in offered }
        if (offered.isNotEmpty() && best == null) return null
        return listOf(main) + rest.filter { part -> abi(part).let { it == null || it == best } }
    }

    /** App files that belong together. Google's tool adds complete apps for old devices and second forms of the same part, which do not. */
    private fun apps(names: Collection<String>): List<String> = names.filter { name ->
        name.endsWith(".apk", ignoreCase = true) && !name.startsWith("standalones/") && !name.startsWith("instant/") && !SecondForm.containsMatchIn(name)
    }

    private val SecondForm = Regex("_[2-9]\\.apk$", RegexOption.IGNORE_CASE)
    private val Abis = listOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86_64", "x86", "mips64", "mips")

    /** The processor a part is for, by its name: "config.arm64_v8a.apk", "split_config.x86.apk", "base-armeabi_v7a.apk". */
    private fun abi(name: String): String? {
        val stem = name.substringAfterLast('/').dropLast(4).lowercase().replace("arm64-v8a", "arm64_v8a").replace("armeabi-v7a", "armeabi_v7a")
        return Abis.firstOrNull { stem == it || stem.endsWith(".$it") || stem.endsWith("-$it") }
    }

    private fun isSplit(name: String): Boolean = name.substringAfterLast('/').lowercase().let { it.startsWith("config.") || it.startsWith("split_") || "-" in it && it.startsWith("base-") }

    /** The data files of [packageName] in an .xapk, with the names they get in the app's data folder. */
    fun data(files: Collection<String>, packageName: String): Map<String, String> =
        files.filter { it.endsWith(".obb", ignoreCase = true) && ".." !in it }.associateWith { it.substringAfterLast('/') }
            .filterKeys { !it.startsWith("Android/obb/") || it.startsWith("Android/obb/$packageName/") }

    /**
     * Installs [file], which holds [packageName]. The data files go first, so an app is never
     * installed without them. [onProgress] gets the share that was copied.
     */
    suspend fun install(
        context: Context, file: File, packageName: String, shared: File = Environment.getExternalStorageDirectory(), onProgress: (Float) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        ZipFile(file).use { zip ->
            val files = zip.entries().asSequence().filter { !it.isDirectory }.associate { it.name to it.size }
            val parts = parts(files, Build.SUPPORTED_ABIS.toList()) ?: return@withContext Outcome.WrongDevice
            val data = data(files.keys, packageName)
            val total = (parts + data.keys).sumOf { files.getValue(it) }.coerceAtLeast(1)
            val free = minOf(shared.usableSpace, context.filesDir.usableSpace)
            if (free < total + Spare) throw NoSpace(total + Spare - free)

            var done = 0L
            fun copy(input: InputStream, output: OutputStream) {
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }

            if (data.isNotEmpty()) {
                val folder = File(shared, "Android/obb/$packageName")
                val written = runCatching {
                    folder.mkdirs()
                    for ((entry, name) in data) {
                        val target = File(folder, name)
                        if (target.length() == files.getValue(entry)) { done += target.length(); continue }
                        zip.getInputStream(zip.getEntry(entry)).use { input -> target.outputStream().use { copy(input, it) } }
                    }
                }
                ensureActive()
                written.onFailure {
                    AppLog.warn("Play", "The data files of $packageName could not be written", it)
                    return@withContext Outcome.NoDataAccess
                }
            }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(packageName)
            params.setSize(parts.sumOf { files.getValue(it) })
            val id = installer.createSession(params)
            var handedOver = false
            try {
                installer.openSession(id).use { session ->
                    parts.forEachIndexed { index, part ->
                        session.openWrite("part$index.apk", 0, files.getValue(part)).use { out ->
                            zip.getInputStream(zip.getEntry(part)).use { copy(it, out) }
                            session.fsync(out)
                        }
                    }
                    commit(context, session, id) { handedOver = true }
                }
            } finally {
                if (!handedOver) runCatching { installer.abandonSession(id) }
            }
        }
    }

    /** Installs the single installer [apk] and waits until Android says how it went. */
    suspend fun installFile(context: Context, apk: File): Outcome = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        var handedOver = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite("app.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out, 128 * 1024) }
                    session.fsync(out)
                }
                commit(context, session, id) { handedOver = true }
            }
        } finally {
            if (!handedOver) runCatching { installer.abandonSession(id) }
        }
    }

    /** Hands the session to Android, opens its question when it asks one, and waits for the answer. */
    private suspend fun commit(context: Context, session: PackageInstaller.Session, id: Int, onAsked: () -> Unit): Outcome {
        val answer = CompletableDeferred<Outcome>()
        val action = context.packageName + ".PACKAGE_ANSWER." + id
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(from: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    runCatching { context.startActivity(question!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { answer.complete(Outcome.Failed) }
                    return
                }
                AppLog.info("Play", "Android answered $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}")
                answer.complete(
                    when (status) {
                        PackageInstaller.STATUS_SUCCESS -> Outcome.Installed
                        PackageInstaller.STATUS_FAILURE_ABORTED -> Outcome.Cancelled
                        PackageInstaller.STATUS_FAILURE_CONFLICT -> Outcome.OtherSigner
                        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> Outcome.WrongDevice
                        else -> Outcome.Failed
                    },
                )
            }
        }
        // The answer comes from Android itself through the pending intent, so no other app needs to reach this.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val reply = PendingIntent.getBroadcast(context, id, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(reply.intentSender)
            onAsked()
            return answer.await()
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    /** Room Android needs beyond the files themselves. */
    private const val Spare = 100L * 1024 * 1024
}
