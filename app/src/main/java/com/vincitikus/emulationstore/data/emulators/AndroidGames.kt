package com.vincitikus.emulationstore.data.emulators

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.vincitikus.emulationstore.data.systems.GameFiles
import com.vincitikus.emulationstore.data.util.AppLog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/**
 * Android games need no emulator: their file is an app. It is handed to Android's own installer
 * once, and started like any other app from then on. An installed app is never removed here,
 * because its saves would go with it.
 */
object AndroidGames {
    const val System = "android"

    /** What a downloaded game holds, and what is on this device under the same name. */
    data class State(val file: File, val packageName: String, val installed: Boolean, val newer: Boolean, val sameSigner: Boolean) {
        /** True for a package of several parts, which [AndroidPackage] installs. */
        val inParts: Boolean get() = !file.extension.equals("apk", ignoreCase = true)
    }

    /** Reads the game in [game], a file or a folder. Null when it holds no app Android can read. Slow: call it off the main thread. */
    fun read(context: Context, game: File): State? {
        val file = if (game.isFile) game
        else game.walkTopDown().maxDepth(3).filter { it.isFile && it.extension.lowercase() in GameFiles.AndroidApps }.maxByOrNull { it.length() } ?: return null
        val packages = context.packageManager
        val offered = offered(context, file) ?: return null
        val here = runCatching { packages.getPackageInfo(offered.packageName, Signers) }.getOrNull()
        return State(
            file, offered.packageName, here != null,
            newer = here != null && PackageInfoCompat.getLongVersionCode(offered) > PackageInfoCompat.getLongVersionCode(here),
            sameSigner = here == null || sameSigner(signers(here), signers(offered)),
        )
    }

    /** The app in a file. A package of parts is asked through its main part, which has to be unpacked for it: that is done once per file. */
    private fun offered(context: Context, file: File): PackageInfo? {
        val packages = context.packageManager
        if (file.extension.equals("apk", ignoreCase = true)) return runCatching { packages.getPackageArchiveInfo(file.path, Signers) }.getOrNull()
        val id = file.path + "|" + file.length() + "|" + file.lastModified()
        known[id]?.let { return it }
        val base = File(context.cacheDir, "android-base.apk")
        return synchronized(this) {
            runCatching {
                ZipFile(file).use { zip ->
                    val main = AndroidPackage.main(zip.entries().asSequence().filter { !it.isDirectory }.associate { it.name to it.size }) ?: return@use null
                    zip.getInputStream(zip.getEntry(main)).use { input -> base.outputStream().use { input.copyTo(it) } }
                    packages.getPackageArchiveInfo(base.path, Signers)
                }
            }.onFailure { AppLog.warn("Play", "${file.name} could not be opened", it) }.getOrNull().also { base.delete() }
        }?.also { known[id] = it }
    }

    private val known = ConcurrentHashMap<String, PackageInfo>()

    /** Android updates an app only from the same maker. Unknown on either side counts as the same: Android decides then. */
    internal fun sameSigner(here: Set<String>, offered: Set<String>): Boolean =
        here.isEmpty() || offered.isEmpty() || here.any { it in offered }

    /** Opens Android's installer, which asks before anything is installed. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Starts the installed app. False when it has nothing to open. */
    fun start(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private val Signers = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0

    private fun signers(app: PackageInfo): Set<String> {
        if (Build.VERSION.SDK_INT < 28) return emptySet()
        val signing = app.signingInfo ?: return emptySet()
        val all = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        return all.orEmpty().mapTo(HashSet()) { it.toCharsString() }
    }
}
