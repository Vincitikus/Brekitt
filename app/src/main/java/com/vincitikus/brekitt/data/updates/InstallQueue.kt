package com.vincitikus.brekitt.data.updates

import com.vincitikus.brekitt.data.bridge.Bridge
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.emulators.AndroidPackage
import com.vincitikus.brekitt.data.romm.friendlyMessage
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** Where one app of the queue stands. */
enum class InstallStep {
    Waiting,
    /** Its installer is being looked up and downloaded. */
    Fetching,
    /** Its release has several installers and none stands out: the person picks one. */
    Choose,
    /** Android has not been told yet that this app may install others. */
    Allow,
    /** Android asks the person, or is installing. */
    Confirm,
    /** Its page in the app store is open. */
    Store,
    /** Its website is open, for an app that has no installer to fetch. */
    Page,
    Installed, Skipped, Failed;

    val isOver: Boolean get() = this == Installed || this == Skipped || this == Failed
}

data class QueuedInstall(
    val app: Installable,
    val step: InstallStep = InstallStep.Waiting,
    /** Why it was not installed. */
    val problem: String? = null,
    val choices: List<ReleaseFile> = emptyList(),
    /** True while the app store is used although the app could be fetched from its own site, or has a page there. */
    val hasBackup: Boolean = false,
)

data class InstallQueueState(val items: List<QueuedInstall>, val index: Int = 0, val finished: Boolean = false) {
    val current: QueuedInstall? get() = items.getOrNull(index)?.takeIf { !finished }
    val installed: Int get() = items.count { it.step == InstallStep.Installed }
    val missing: Int get() = items.size - installed
}

/** What the screen in front has to do for the queue. */
sealed interface InstallRequest {
    /** Open the first of these the device takes, in this app's own task. */
    data class Open(val pages: List<Intent>) : InstallRequest
    /** [name] was installed, or with null Android gave its leave, while the page for it was in front: close the page, so this app is in front again. */
    data class ComeBack(val name: String?) : InstallRequest
}

/** What the queue needs from the device; tests put a stand-in in its place. */
interface InstallPlace {
    fun isInstalled(app: Installable): Boolean
    fun storeFirst(app: Installable): Boolean
    fun storePages(app: Installable): List<Intent>
    fun websitePages(app: Installable): List<Intent>
    /** The newest release; null when there is none. Throws when it cannot be looked up. */
    suspend fun latest(app: Installable): Release?
    suspend fun fetch(app: Installable, release: Release, file: ReleaseFile): File
    fun mayInstall(): Boolean
    fun permissionPages(): List<Intent>
    suspend fun install(file: File): AndroidPackage.Outcome
    fun message(problem: Throwable): String
    fun text(id: Int): String
    /** Keeps the app awake while the queue runs, also while another app is in front. */
    fun keepAwake(on: Boolean)
}

/**
 * Installs several emulators one after the other. Each comes from Google Play or from its own
 * project, as [AppInstaller.playFirst] says. The queue sees for itself when an app has arrived,
 * wherever it was installed from, and goes on to the next one; an app that is cancelled or fails
 * never stops the others. The next installer is fetched while the person answers for this one.
 */
class InstallQueue(
    private val place: InstallPlace,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val checkEveryMs: Long = 700,
) {
    private val _state = MutableStateFlow<InstallQueueState?>(null)
    /** Null when nothing is being installed; a finished queue stays until [close]. */
    val state: StateFlow<InstallQueueState?> = _state.asStateFlow()

    private val _requests = MutableSharedFlow<InstallRequest>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val requests: SharedFlow<InstallRequest> = _requests.asSharedFlow()

    /** Whether this app is in front. Android only lets an app in front open its questions. */
    val inFront = MutableStateFlow(true)

    private var job: Job? = null
    private var step: Job? = null
    private var again = false
    private var picked: CompletableDeferred<ReleaseFile>? = null
    /** Apps the person wants from their own site although the app store comes first. */
    private val fromSite = mutableSetOf<String>()
    private val fetches = mutableMapOf<String, Deferred<Fetched>>()

    private sealed interface Fetched {
        data class Ready(val file: File) : Fetched
        data class Several(val release: Release) : Fetched
    }

    @Synchronized
    fun start(apps: List<Installable>) {
        if (job?.isActive == true || apps.isEmpty()) return
        fromSite.clear()
        run(InstallQueueState(apps.map(::QueuedInstall)))
    }

    /** Tries everything that was not installed once more. */
    @Synchronized
    fun retry() {
        val last = _state.value?.takeIf { it.finished } ?: return
        run(last.copy(items = last.items.map { if (it.step == InstallStep.Installed) it else QueuedInstall(it.app) }, finished = false))
    }

    private fun run(begin: InstallQueueState) {
        _state.value = begin.copy(index = begin.items.indexOfFirst { !it.step.isOver }.coerceAtLeast(0))
        AppLog.info(Tag, "Installing in a row: ${begin.items.filter { !it.step.isOver }.joinToString { it.app.name }}")
        place.keepAwake(true)
        job = scope.launch {
            try {
                begin.items.indices.forEach { index ->
                    if (_state.value!!.items[index].step.isOver) return@forEach
                    _state.update { it?.copy(index = index) }
                    settings.updatePrefs { prefs -> prefs.copy(installQueue = begin.items.drop(index).filter { !it.step.isOver }.map { it.app.id }) }
                    do {
                        again = false
                        step = launch { handle(index) }
                        step?.join()
                    } while (again)
                    val item = _state.value!!.items[index]
                    AppLog.info(Tag, "${item.app.name}: ${item.step}${item.problem?.let { " ($it)" }.orEmpty()}")
                }
                settings.updatePrefs { it.copy(installQueue = emptyList()) }
                _state.update { it?.copy(finished = true) }
            } finally {
                place.keepAwake(false)
            }
        }
    }

    private fun change(index: Int, change: (QueuedInstall) -> QueuedInstall) =
        _state.update { it?.copy(items = it.items.mapIndexed { at, item -> if (at == index) change(item) else item }) }

    private fun move(index: Int, step: InstallStep, problem: String? = null) = change(index) { it.copy(step = step, problem = problem) }

    private suspend fun handle(index: Int) {
        val app = _state.value!!.items[index].app
        try {
            when {
                place.isInstalled(app) -> move(index, InstallStep.Installed)
                place.storeFirst(app) && app.id !in fromSite -> elsewhere(index, app, InstallStep.Store, place.storePages(app))
                app.fetched -> here(index, app)
                else -> elsewhere(index, app, InstallStep.Page, place.websitePages(app))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn(Tag, "${app.name} could not be installed", e)
            fetches.remove(app.id)
            // A store that lost its connection may still have finished meanwhile.
            if (place.isInstalled(app)) move(index, InstallStep.Installed) else move(index, InstallStep.Failed, place.message(e))
        }
    }

    /** Opens the page the app is installed from by hand, and waits until it is on the device. */
    private suspend fun elsewhere(index: Int, app: Installable, step: InstallStep, pages: List<Intent>) {
        if (pages.isEmpty()) return move(index, InstallStep.Failed, place.text(R.string.emulators_no_store))
        change(index) { it.copy(step = step, problem = null, hasBackup = step == InstallStep.Store && (app.fetched || app.website != null)) }
        fetchNext(index)
        inFront.first { it }
        _requests.emit(InstallRequest.Open(pages))
        while (!place.isInstalled(app)) delay(checkEveryMs)
        move(index, InstallStep.Installed)
        _requests.emit(InstallRequest.ComeBack(app.name))
        // The next question can only be asked once this app is in front again.
        inFront.first { it }
    }

    /** Fetches the installer and hands it to Android, which says how it went. */
    private suspend fun here(index: Int, app: Installable) {
        move(index, InstallStep.Fetching)
        val file = when (val fetched = fetching(app).await()) {
            is Fetched.Ready -> fetched.file
            is Fetched.Several -> {
                val wish = CompletableDeferred<ReleaseFile>().also { picked = it }
                change(index) { it.copy(step = InstallStep.Choose, choices = fetched.release.files.sortedByDescending(Release::score)) }
                val chosen = wish.await()
                move(index, InstallStep.Fetching)
                place.fetch(app, fetched.release, chosen).also { fetches[app.id] = CompletableDeferred(Fetched.Ready(it)) }
            }
        }
        fetchNext(index)
        if (!place.mayInstall()) {
            move(index, InstallStep.Allow)
            while (!place.mayInstall()) delay(checkEveryMs)
            _requests.emit(InstallRequest.ComeBack(null))
        }
        inFront.first { it }
        move(index, InstallStep.Confirm)
        val outcome = coroutineScope {
            val answer = async { place.install(file) }
            // Android's answer can get lost, the app on the device cannot.
            while (!answer.isCompleted && !place.isInstalled(app)) delay(checkEveryMs / 4)
            if (answer.isCompleted) answer.await() else AndroidPackage.Outcome.Installed.also { answer.cancel() }
        }
        fetches.remove(app.id)
        file.delete()
        when (outcome) {
            AndroidPackage.Outcome.Installed -> move(index, InstallStep.Installed)
            AndroidPackage.Outcome.Cancelled -> move(index, InstallStep.Skipped, place.text(R.string.queue_cancelled))
            AndroidPackage.Outcome.WrongDevice -> move(index, InstallStep.Failed, place.text(R.string.queue_not_fitting))
            else -> move(index, InstallStep.Failed, place.text(R.string.queue_failed))
        }
    }

    val mayInstall: Boolean get() = place.mayInstall()

    /** Opens the page where Android is told that this app may install others, and comes back once it is. */
    fun askToInstall() = ask(place.permissionPages(), place::mayInstall)

    /** Opens one of Android's permission pages, and closes it again as soon as [allowed]. */
    fun ask(pages: List<Intent>, allowed: () -> Boolean) {
        asking?.cancel()
        asking = scope.launch {
            _requests.emit(InstallRequest.Open(pages))
            // Someone who comes back without allowing it is not waited for any longer.
            inFront.first { !it }
            while (!allowed()) {
                if (inFront.value) return@launch
                delay(checkEveryMs / 4)
            }
            _requests.emit(InstallRequest.ComeBack(null))
        }
    }

    private var asking: Job? = null

    /** The installer of [app], on its way since the last app when there was time. */
    private fun fetching(app: Installable): Deferred<Fetched> = fetches.getOrPut(app.id) {
        scope.async {
            val release = place.latest(app) ?: throw NoReleaseException(place.text(R.string.emulators_no_release))
            val file = release.installer(settings.current.prefs.installerKinds[app.id])
            if (file == null) Fetched.Several(release) else Fetched.Ready(place.fetch(app, release, file))
        }
    }

    private fun fetchNext(index: Int) {
        val next = _state.value?.items?.drop(index + 1)?.firstOrNull { !it.step.isOver && !place.isInstalled(it.app) }?.app ?: return
        if (next.fetched && !(place.storeFirst(next) && next.id !in fromSite)) fetching(next)
    }

    /** Opens the page of the app that is waited for once more. */
    fun openAgain() {
        val item = _state.value?.current ?: return
        val pages = when (item.step) {
            InstallStep.Store -> place.storePages(item.app)
            InstallStep.Page -> place.websitePages(item.app)
            InstallStep.Allow -> place.permissionPages()
            else -> return
        }
        _requests.tryEmit(InstallRequest.Open(pages))
    }

    /** Starts the app the queue is at from the beginning, for a question of Android's that went away unanswered. */
    fun askAgain() {
        again = true
        step?.cancel()
    }

    /** Takes the app the queue is at from its own site instead of the app store. */
    fun useWebsite() {
        fromSite += _state.value?.current?.app?.id ?: return
        askAgain()
    }

    fun pick(file: ReleaseFile) { picked?.complete(file) }

    /** Leaves out the app the queue is at and goes on with the next. */
    fun skip() {
        val now = _state.value ?: return
        val app = now.current?.app ?: return
        fetches.remove(app.id)?.cancel()
        step?.cancel()
        move(now.index, InstallStep.Skipped)
    }

    /** Ends the queue; what is installed stays. */
    fun close() {
        job?.cancel()
        fetches.values.forEach { it.cancel() }
        fetches.clear()
        _state.value = null
        scope.launch { settings.updatePrefs { it.copy(installQueue = emptyList()) } }
    }

    companion object { private const val Tag = "Installs" }
}

class NoReleaseException(message: String) : Exception(message)

/** The queue's [InstallPlace] on a real device. */
class DeviceInstalls(private val context: Context, private val installer: AppInstaller, private val bridge: Bridge) : InstallPlace {
    override fun isInstalled(app: Installable) = installer.isInstalled(app)
    override fun storeFirst(app: Installable) = installer.playFirst(InstallState(app))
    override fun storePages(app: Installable) = listOfNotNull(app.store?.let(::sheet)) + installer.storeOf(app)

    /** Google Play's page as a sheet over this app, on devices where Play offers that; elsewhere it opens Play as usual. */
    private fun sheet(name: String) = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/d?id=$name")).setPackage(AppInstaller.PlayStore)
        .putExtra("overlay", true).putExtra("callerId", context.packageName)
    override fun websitePages(app: Installable) = installer.pageOf(app)

    override suspend fun latest(app: Installable): Release? {
        installer.states.value[app.id]?.latest?.let { return it }
        installer.refresh(app.id, orBeta = true)
        val state = installer.states.value[app.id]
        return state?.latest ?: state?.error?.let { throw java.io.IOException(it) }
    }

    override suspend fun fetch(app: Installable, release: Release, file: ReleaseFile) = installer.fetch(app, release, file)
    override fun mayInstall() = context.packageManager.canRequestPackageInstalls()

    override fun permissionPages() = listOf(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
    )

    /** Without a question after the guided setup; when that does not work out, the usual way. */
    override suspend fun install(file: File): AndroidPackage.Outcome = quietly(file) ?: AndroidPackage.installFile(context, file)

    private suspend fun quietly(file: File): AndroidPackage.Outcome? {
        if (!bridge.reachable) return null
        val said = try { bridge.install(file) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            AppLog.warn("Installs", "The quiet way did not work", e)
            return null
        }
        AppLog.info("Installs", "Android says: $said")
        return if (said.startsWith("Success")) AndroidPackage.Outcome.Installed else null
    }

    override fun message(problem: Throwable) = if (problem is NoReleaseException) problem.message.orEmpty() else problem.friendlyMessage(context)
    override fun text(id: Int) = context.getString(id)

    override fun keepAwake(on: Boolean) {
        val service = Intent(context, InstallWatchService::class.java)
        runCatching {
            when {
                !on -> context.stopService(service)
                Build.VERSION.SDK_INT >= 26 -> context.startForegroundService(service)
            }
        }.onFailure { AppLog.warn("Installs", "The app could not be kept awake while it installs", it) }
    }
}
