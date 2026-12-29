package com.vincitikus.emulationstore.data.updates

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.vincitikus.emulationstore.data.emulators.EmulatorCatalog
import com.vincitikus.emulationstore.data.settings.SettingsRepository
import com.vincitikus.emulationstore.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** An app this one can install and keep up to date: the app itself, an emulator it knows, or one the person added. */
@Serializable
data class Installable(
    val id: String,
    val name: String,
    /** Where its releases are; null for an app that only an app store offers. */
    val source: ReleaseSource? = null,
    /** The packages it may be installed as; empty until an added app has been installed once. */
    val packages: List<String> = emptyList(),
    /** True for an entry the person added. */
    val added: Boolean = false,
    /** The package that Google Play has it as; null when it is not there. Play is offered first, the other places are the backup. */
    val store: String? = null,
    /** A page to download it from by hand, when the app cannot fetch its installer. */
    val website: String? = null,
) {
    /** True when the app can fetch its installer itself. */
    val fetched: Boolean get() = source != null
}

/** Where an [Installable] stands on this device. */
data class InstallState(
    val app: Installable,
    val installed: String? = null,
    val latest: Release? = null,
    /** Between 0 and 1 while its installer is being fetched. */
    val progress: Float? = null,
    val error: String? = null,
    /** When the installed version was put on the device. */
    val installedAt: Long = 0,
    /** True when Google Play installed it. Its updates come from there too: Android refuses one that another place signed. */
    val fromPlay: Boolean = false,
) {
    val canUpdate: Boolean get() = latest != null && (installed == null || latest.isNewerThan(installed, installedAt))
}

/**
 * Finds new versions of this app and of emulators in their projects' releases, fetches the
 * installer and hands it to Android, which asks the person before it installs anything.
 */
class AppInstaller(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    /** Replaced by a stand-in in tests. */
    internal var feed: ReleaseFeed = ReleaseFeed(client),
) {
    private val _states = MutableStateFlow<Map<String, InstallState>>(emptyMap())
    val states: StateFlow<Map<String, InstallState>> = _states.asStateFlow()

    /** This app first, then the emulators the app knows a project for, then the ones the person added. */
    fun apps(): List<Installable> = listOf(Self) + Known + settings.current.prefs.addedApps

    /** The [state] with what is installed right now. */
    private fun fresh(state: InstallState, app: Installable = state.app): InstallState =
        installedPackage(app).let { state.copy(app = app, installed = it?.versionName, installedAt = it?.lastUpdateTime ?: 0, fromPlay = it != null && installerOf(it.packageName) == PlayStore) }

    private fun installerOf(packageName: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(packageName).installingPackageName
        else @Suppress("DEPRECATION") context.packageManager.getInstallerPackageName(packageName)
    }.getOrNull()

    /** Whether this device has Google Play. It does not tell other apps whether anyone is signed in. */
    fun hasPlay(): Boolean = runCatching { context.packageManager.getApplicationInfo(PlayStore, 0).enabled }.getOrDefault(false)

    /**
     * Whether Google Play is the first place to get [state]'s app from, or to update it. It is the
     * only place for an app that the project publishes nowhere else.
     */
    fun playFirst(state: InstallState): Boolean = when {
        state.installed != null -> state.fromPlay
        state.app.store == null -> false
        else -> hasPlay() || !state.app.fetched
    }

    private fun installedPackage(app: Installable): android.content.pm.PackageInfo? =
        (if (app.id == Self.id) listOf(context.packageName) else app.packages + settings.current.prefs.addedPackages[app.id].orEmpty()).firstNotNullOfOrNull { name ->
            runCatching { context.packageManager.getPackageInfo(name, 0) }.getOrNull()
        }

    /** What is installed, without asking any site. */
    fun local(): List<InstallState> = apps().map { app -> fresh(_states.value[app.id] ?: InstallState(app), app) }

    /** The app is in front again, perhaps from Android's installer: read the installed versions afresh. */
    fun cameBack() = _states.update { all -> all.mapValues { (_, state) -> fresh(state) } }

    /**
     * Asks every project for its newest release. One that cannot be reached keeps what was known
     * and says so. With [orBeta] a project that has only test versions gives its newest one.
     */
    suspend fun refresh(only: String? = null, orBeta: Boolean = false) {
        val betas = settings.current.prefs.betaUpdates
        for (app in apps()) {
            if (only != null && app.id != only) continue
            val source = app.source ?: continue
            val result = runCatching { feed.latest(source, betas) ?: if (orBeta && !betas) feed.latest(source, true) else null }
            _states.update { all ->
                val before = all[app.id] ?: InstallState(app)
                all + (app.id to fresh(before, app).copy(latest = result.getOrNull() ?: before.latest, error = result.exceptionOrNull()?.message))
            }
        }
        // Looking up one emulator says nothing about this app's own updates.
        if (only == null || only == Self.id) settings.updatePrefs { it.copy(updatesCheckedAt = System.currentTimeMillis()) }
    }

    /** The newer version of this app, when one is out and the person has not waved it off. Asked at most once a day. */
    suspend fun selfUpdate(now: Long = System.currentTimeMillis()): Release? {
        val prefs = settings.current.prefs
        if (!prefs.updateChecks) return null
        if (now - prefs.updatesCheckedAt >= DayMs) runCatching { refresh(Self.id) }
        val state = _states.value[Self.id] ?: return null
        return state.latest?.takeIf { state.canUpdate && it.tag != prefs.updateSkipped }
    }

    /** Fetches [file] and opens Android's installer on it. Returns false when it could not be fetched. */
    suspend fun install(app: Installable, release: Release, file: ReleaseFile): Boolean = withContext(Dispatchers.IO) {
        try {
            val target = fetch(app, release, file)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", target)
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            note(app) { it.copy(error = e.message) }
            false
        }
    }

    private fun note(app: Installable, change: (InstallState) -> InstallState) = _states.update { all -> all + (app.id to change(all[app.id] ?: InstallState(app))) }

    /** Fetches [file] and notes which app is in it. [states] carries the progress. Throws when it cannot be fetched. */
    suspend fun fetch(app: Installable, release: Release, file: ReleaseFile): File = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "installers").apply { mkdirs() }
        // The id of an added app is an address, which is no file name.
        val target = File(folder, app.id.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")
        // Old installers are not kept: each one is as large as the app it installs. A recent one may still be arriving or being installed.
        folder.listFiles()?.filter { it == target || System.currentTimeMillis() - it.lastModified() > OldInstallerMs }?.forEach { it.delete() }
        try {
            note(app) { it.copy(progress = 0f, error = null) }
            client.newCall(Request.Builder().url(file.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val total = response.body.contentLength().takeIf { it > 0 } ?: file.size
                target.outputStream().use { out ->
                    val input = response.body.byteStream()
                    val buffer = ByteArray(128 * 1024)
                    var done = 0L
                    var shown = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        if (total > 0 && done - shown > total / 100) { shown = done; note(app) { it.copy(progress = (done.toFloat() / total).coerceIn(0f, 1f)) } }
                    }
                }
            }
            // An added app is known by its package from here on, so its installed version can be shown.
            val packageName = runCatching { context.packageManager.getPackageArchiveInfo(target.path, 0)?.packageName }.getOrNull()
            if (packageName != null && packageName !in app.packages) settings.updatePrefs { it.copy(addedPackages = it.addedPackages + (app.id to listOf(packageName))) }
            settings.updatePrefs { it.copy(installerKinds = it.installerKinds + (app.id to Release.kindOf(file.name))) }
            AppLog.info("Updates", "Fetched ${file.name} (${release.tag}) for ${app.name}")
            target
        } catch (e: Exception) {
            if (e !is CancellationException) AppLog.warn("Updates", "The installer of ${app.name} could not be fetched", e)
            target.delete()
            throw e
        } finally {
            note(app) { it.copy(progress = null) }
        }
    }

    /** Whether [app] is on this device right now. */
    fun isInstalled(app: Installable): Boolean = installedPackage(app) != null

    /** Opens the page with [app]'s releases in the browser. */
    fun openPage(app: Installable): Boolean {
        return pageOf(app).any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    /** Shows [app] in Google Play, or in another app store on a device without it. False when there is none that takes the request. */
    fun openStore(app: Installable): Boolean {
        return storeOf(app).any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    /** What opens the page with [app]'s releases. */
    fun pageOf(app: Installable): List<Intent> = listOfNotNull(app.website ?: app.source?.page).map { Intent(Intent.ACTION_VIEW, android.net.Uri.parse(it)) }

    /** What opens [app] in an app store; the first one a device takes. */
    fun storeOf(app: Installable): List<Intent> {
        val name = installedPackage(app)?.packageName ?: app.store ?: return emptyList()
        return listOf("market://details?id=$name", "https://play.google.com/store/apps/details?id=$name").map { Intent(Intent.ACTION_VIEW, android.net.Uri.parse(it)) }
    }

    suspend fun add(source: ReleaseSource) = settings.updatePrefs { prefs ->
        val id = "added:${source.site}/${source.owner}/${source.project}".lowercase()
        if (prefs.addedApps.any { it.id == id }) prefs else prefs.copy(addedApps = prefs.addedApps + Installable(id, source.project, source, added = true))
    }

    suspend fun remove(app: Installable) {
        settings.updatePrefs { it.copy(addedApps = it.addedApps.filterNot { one -> one.id == app.id }) }
        _states.update { it - app.id }
    }

    companion object {
        const val PlayStore = "com.android.vending"
        const val DayMs = 24 * 60 * 60 * 1000L
        private const val OldInstallerMs = 60 * 60 * 1000L

        val Self = Installable("self", "Brekitt", ReleaseSource("Vincitikus", "Brekitt"))

        private fun emulator(id: String) = EmulatorCatalog.all.first { it.id == id }

        private fun known(
            id: String, owner: String, project: String, site: String = ReleaseSource.GitHub, template: String? = null, template32: String? = null, store: String? = null,
        ): Installable = Installable(id, emulator(id).name, ReleaseSource(owner, project, site, template, template32), emulator(id).packages, store = store)

        /** An emulator without releases the app could follow: Google Play has it. */
        private fun store(id: String, name: String, website: String? = null): Installable =
            Installable(id, emulator(id).name, null, emulator(id).packages, store = name, website = website)

        /** What to install to play [system]'s games when nothing on this device can; null when the app knows of nothing. */
        fun forSystem(system: String): Installable? {
            val id = if (system == com.vincitikus.emulationstore.data.steam.Steam.System) "gamenative" else EmulatorCatalog.preferred(system)?.id
            return Known.firstOrNull { it.id == id }
        }

        /** The emulators the app starts games in, each with the place its installer comes from. */
        val Known: List<Installable> = listOf(
            // RetroArch, ARMSX2 and ARMSX3 are on Google Play too, as other builds that may not take cores or games from this app. So they come from their projects.
            // RetroArch and Dolphin announce versions on GitHub (Dolphin only with tags) and keep the installer on their own sites.
            // The first file is for 64-bit chips, ARM and x86 alike, the second for 32-bit ones.
            known(
                "retroarch", "libretro", "RetroArch", template = "https://buildbot.libretro.com/stable/{version}/android/RetroArch_aarch64.apk",
                template32 = "https://buildbot.libretro.com/stable/{version}/android/RetroArch_ra32.apk",
            ),
            // Its project only publishes a zip of every night's build.
            store("m64plus", "org.mupen64plusae.v3.fzurita"),
            Installable(
                "dolphin", emulator("dolphin").name,
                ReleaseSource("dolphin-emu", "dolphin", template = "https://dl.dolphin-emu.org/releases/{version}/dolphin-{version}.apk", tags = "\\d{4}[a-z]?"),
                emulator("dolphin").packages, store = "org.dolphinemu.dolphinemu",
            ),
            known("cemu", "SSimco", "Cemu"),
            known("eden", "eden-emu", "eden", "https://git.eden-emu.dev"),
            known("dufolium", "Vincitikus", "Dufolium"),
            known("melonds", "rafaelvcaetano", "melonDS-android"),
            known("azahar", "azahar-emu", "azahar"),
            // Its site has beta builds only, with advice to read before installing one.
            store("duckstation", "com.github.stenzek.duckstation", website = "https://downloads.duckstation.org/android-testing/"),
            known("armsx2", "ARMSX2", "ARMSX2"),
            known("armsx3", "ARMSX2", "ARMSX3"),
            known("rpcsx", "RPCSX", "rpcsx-ui-android"),
            // Its Android installer is on its own site. The paid version is another app, which comes from the app store only.
            Installable(
                "ppsspp", emulator("ppsspp").name, ReleaseSource("hrydgard", "ppsspp", template = "https://www.ppsspp.org/files/{version_}/ppsspp.apk"),
                listOf("org.ppsspp.ppsspp"), store = "org.ppsspp.ppsspp",
            ),
            known("vita3k", "Vita3K", "Vita3K-Android"),
            known("hakux", "rfandango", "hakuX"),
            known("xendroid", "phforner0", "Xendroid-Plus"),
            Installable("gamenative", "GameNative", ReleaseSource("utkarshdalal", "GameNative"), com.vincitikus.emulationstore.data.steam.Steam.Launchers, store = "app.gamenative"),
            store("scummvm", "org.scummvm.scummvm", website = "https://www.scummvm.org/downloads/"),
            store("yabasanshiro", "org.devmiyax.yabasanshioro2"),
            store("j2meloader", "ru.playsoftware.j2meloader", website = "https://f-droid.org/packages/ru.playsoftware.j2meloader/"),
            store("play", "com.virtualapplications.play", website = "https://purei.org/downloads.php"),
            known("openbor", "DCurrent", "openbor"),
            known("flycast", "flyinghead", "flycast", store = "com.flycast.emulator"),
        )
    }
}
