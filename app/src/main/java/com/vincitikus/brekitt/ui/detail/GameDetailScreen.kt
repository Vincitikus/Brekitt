package com.vincitikus.brekitt.ui.detail

import com.vincitikus.brekitt.ui.components.padScroll
import com.vincitikus.brekitt.ui.components.takePageFocus
import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.data.emuready.ReadyEmulator
import com.vincitikus.brekitt.data.emuready.SettingsTrial
import com.vincitikus.brekitt.ui.components.requestPageFocus
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.vincitikus.brekitt.ui.LocalContainer
import androidx.compose.foundation.layout.size
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.data.ra.GameAchievements
import com.vincitikus.brekitt.data.ra.Achievement
import com.vincitikus.brekitt.data.download.Archives
import com.vincitikus.brekitt.data.download.UnzipAdvice
import com.vincitikus.brekitt.data.model.SystemOptions
import kotlinx.coroutines.flow.first
import com.vincitikus.brekitt.data.extras.GamePage
import com.vincitikus.brekitt.data.steam.Steam
import com.vincitikus.brekitt.data.emuready.PlayerReport
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.util.AppLog
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vincitikus.brekitt.ui.components.PadDialog
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.updates.Installable
import com.vincitikus.brekitt.data.updates.AppInstaller
import com.vincitikus.brekitt.ui.components.PopupOption
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.TextInputDialog
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.emulators.AndroidGames
import com.vincitikus.brekitt.data.emulators.AndroidPackage
import com.vincitikus.brekitt.data.emulators.IisuShortcuts
import com.vincitikus.brekitt.data.emulators.RetroArchGames
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.data.db.DownloadEntity
import com.vincitikus.brekitt.data.db.DownloadStatus
import com.vincitikus.brekitt.data.db.GameDetail
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.download.formatBytes
import com.vincitikus.brekitt.data.library.GameBadges
import com.vincitikus.brekitt.data.library.GameCopy
import com.vincitikus.brekitt.data.library.Library
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.Shelf
import com.vincitikus.brekitt.feedback.Tones.Effect
import com.vincitikus.brekitt.ui.appViewModel
import com.vincitikus.brekitt.ui.bios.BiosOfferController
import com.vincitikus.brekitt.ui.bios.BiosOfferDialog
import com.vincitikus.brekitt.ui.components.ConfirmDialog
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.GameCard
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.MessageState
import com.vincitikus.brekitt.ui.components.NeonTopBar
import com.vincitikus.brekitt.data.controllers.PlayersQuestion
import com.vincitikus.brekitt.ui.controllers.PlayersQuestionDialog
import com.vincitikus.brekitt.ui.controllers.controllersReady
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.SectionTitle
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.systemLook
import com.vincitikus.brekitt.ui.shelves.ShelvesDialog
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

data class DetailUi(
    val loading: Boolean = true,
    val game: LibraryGame? = null,
    val copies: List<GameCopy> = emptyList(),
    val badges: GameBadges = GameBadges(),
    val shelves: List<Shelf> = emptyList(),
    /** Ids of the shelves this game is on. */
    val onShelves: Set<String> = emptySet(),
    /** The same title in other regions or revisions. */
    val otherVersions: List<LibraryGame> = emptyList(),
    val screenshots: List<String> = emptyList(),
    val message: String? = null,
)

class GameDetailViewModel(private val container: AppContainer, private val gameKey: String) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)

    val biosOffer = BiosOfferController(container.biosInstaller, viewModelScope)

    val ui: StateFlow<DetailUi> = combine(
        container.library.library, container.library.observeCopies(gameKey), container.badges, container.shelves.shelves, message,
    ) { library, copies, badges, shelves, message ->
        if (library == null) return@combine DetailUi()
        val game = library.byKey[gameKey]
        DetailUi(
            loading = false,
            game = game,
            copies = copies,
            badges = badges,
            shelves = shelves,
            onShelves = if (game == null) emptySet() else shelves.filter { it.contains(game, library) }.mapTo(HashSet()) { it.id },
            otherVersions = if (game == null) emptyList() else otherVersions(game, library),
            screenshots = copies.firstOrNull { it.detail.screenshots.isNotEmpty() }
                ?.let { copy -> copy.detail.screenshots.mapNotNull { container.library.resolveUrl(copy.source, it) } }.orEmpty(),
            message = message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailUi())

    private fun otherVersions(game: LibraryGame, library: Library): List<LibraryGame> =
        library.games.filter { it.system == game.system && it.sortKey == game.sortKey && it.key != game.key }

    /** The console's first packed game: asked once whether such games are unpacked, with what the app recommends. */
    val unzipQuestion = MutableStateFlow<UnzipAdvice.Advice?>(null)

    /** True while the app looks inside the archive before it asks. */
    val lookingInside = MutableStateFlow(false)

    /** Downloads the library's newer version of the game; [replace] deletes the older one here once that is done. */
    fun updateGame(notOffered: String, replace: Boolean) {
        val game = ui.value.game ?: return
        viewModelScope.launch {
            val old = if (replace) withContext(Dispatchers.IO) { RomStorage.findInstalled(container.settings.current, game.system, game.fileName, game.siblings) } else null
            if (container.downloads.enqueue(game, replacing = old)) container.feedback.play(Effect.Success) else say(notOffered)
        }
    }

    fun download(notOffered: String) {
        if (lookingInside.value) return
        val game = ui.value.game ?: return
        val current = container.settings.current
        if (!game.isFolder && Archives.isArchive(game.fileName) && current.options(game.system).autoExtract == null && game.system !in current.prefs.unzipAsked) {
            // The question waits a moment for a look inside the archive on its source.
            lookingInside.value = true
            viewModelScope.launch {
                try {
                    unzipQuestion.value = container.downloads.advice(game.system, game.fileName, container.archivePeek.names(game))
                } finally {
                    lookingInside.value = false
                }
            }
            return
        }
        start(notOffered)
    }

    /** The answer to [unzipQuestion]: [unpack], or null to leave it and not download. */
    fun answerUnzip(unpack: Boolean?, notOffered: String) {
        val game = ui.value.game ?: return
        unzipQuestion.value = null
        // Leaving the question leaves the download too.
        if (unpack == null) return
        viewModelScope.launch {
            container.settings.updatePrefs {
                it.copy(systems = it.systems + (game.system to (it.systems[game.system] ?: SystemOptions()).copy(autoExtract = unpack)), unzipAsked = it.unzipAsked + game.system)
            }
            // The queue reads the choice from the settings, which hear of it a moment later.
            container.settings.settings.first { it.options(game.system).autoExtract == unpack }
            start(notOffered)
        }
    }

    private fun start(notOffered: String) {
        val game = ui.value.game ?: return
        viewModelScope.launch {
            if (container.downloads.enqueue(game)) {
                container.feedback.play(Effect.Success)
                biosOffer.check(game.system, game.systemName)
            } else {
                message.value = notOffered
                container.feedback.play(Effect.Error)
            }
        }
    }

    fun cancel() {
        viewModelScope.launch { container.downloads.cancel(gameKey) }
    }

    fun pause() {
        viewModelScope.launch { container.downloads.pause(gameKey) }
    }

    fun resume() {
        viewModelScope.launch { container.downloads.retry(gameKey) }
    }

    /** Gives up a paused download and deletes what it had. */
    fun remove() {
        viewModelScope.launch { container.downloads.remove(gameKey) }
    }

    fun toggleFavorite() {
        viewModelScope.launch { container.library.toggleFavorite(gameKey) }
    }

    fun toggleShelf(shelfId: String) {
        val library = container.library.library.value ?: return
        viewModelScope.launch { container.shelves.toggle(shelfId, gameKey, library) }
    }

    /** Makes a shelf called [name] with this game on it. */
    fun createShelf(name: String, onCreated: () -> Unit) {
        viewModelScope.launch {
            val shelf = container.shelves.create(name)
            container.library.library.value?.let { container.shelves.toggle(shelf.id, gameKey, it) }
            onCreated()
        }
    }

    /** Removes the game's file or folder from this device. */
    fun delete() {
        val game = ui.value.game ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                RomStorage.findInstalled(container.settings.current, game.system, game.fileName, game.siblings)?.let {
                    IisuShortcuts.removeFor(game.system, it)
                    RomStorage.deleteGame(it)
                }
            }
            container.downloads.remove(gameKey)
            container.installed.refreshNow()
            container.extras.gameDeleted()
        }
    }

    /** What Android makes of a downloaded Android game; null when it is not here or cannot be read. */
    suspend fun androidGame(context: android.content.Context): AndroidGames.State? = withContext(Dispatchers.IO) {
        val game = ui.value.game?.takeIf { it.system == AndroidGames.System } ?: return@withContext null
        game.fileHere(container.settings.current)?.let { AndroidGames.read(context, it) }
    }

    /** How far the parts of an Android game are copied; null when none is being installed. */
    val androidProgress = MutableStateFlow<Float?>(null)

    /** Starts an Android game that is installed, else installs it; [update] installs over the one that is there. Android asks first. */
    fun playAndroid(context: android.content.Context, update: Boolean = false) {
        val game = ui.value.game ?: return
        if (androidProgress.value != null) return
        val failed = context.getString(R.string.play_failed, game.title)
        viewModelScope.launch {
            val state = androidGame(context)
            when {
                state == null -> say(context.getString(R.string.android_unreadable))
                state.installed && !update -> if (AndroidGames.start(context, state.packageName)) container.playTimes.started(game.key) else say(failed)
                !state.sameSigner -> say(context.getString(R.string.android_other_signer))
                state.inParts -> installParts(context, state)
                else -> runCatching { AndroidGames.install(context, state.file) }.onFailure { AppLog.warn("Play", "Android's installer did not open", it); say(context.getString(R.string.android_failed)) }
            }
        }
    }

    private suspend fun installParts(context: android.content.Context, state: AndroidGames.State) {
        message.value = null
        androidProgress.value = 0f
        val text = try {
            when (AndroidPackage.install(context.applicationContext, state.file, state.packageName) { androidProgress.value = it }) {
                AndroidPackage.Outcome.Installed, AndroidPackage.Outcome.Cancelled -> null
                AndroidPackage.Outcome.NoDataAccess -> R.string.android_no_data_access
                AndroidPackage.Outcome.WrongDevice -> R.string.android_wrong_device
                AndroidPackage.Outcome.OtherSigner -> R.string.android_other_signer
                AndroidPackage.Outcome.Failed -> R.string.android_failed
            }?.let(context::getString)
        } catch (e: AndroidPackage.NoSpace) {
            context.getString(R.string.error_no_space, formatBytes(e.missing))
        } catch (e: java.io.IOException) {
            AppLog.warn("Play", "${state.file.name} could not be installed", e)
            context.getString(R.string.android_failed)
        } finally {
            androidProgress.value = null
        }
        text?.let(::say)
    }

    /** The emulators on this device that play this game's console. */
    fun emulators(context: android.content.Context): List<InstalledEmulator> =
        ui.value.game?.let { EmulatorCatalog.installed(context, it.system) }.orEmpty()

    /** The console's chosen emulator when it is still installed, else the only one there is. */
    fun defaultEmulator(found: List<InstalledEmulator>): InstalledEmulator? {
        val chosen = ui.value.game?.let { container.settings.current.emulatorFor(it.key, it.system) }
        return found.firstOrNull { it.emulator.id == chosen } ?: found.singleOrNull()
    }

    /**
     * Starts the game in [with] and remembers it as the console's emulator. Nothing here waits
     * for a server. [failed] is shown when the emulator does not take the request. With
     * [newSettings] an emulator that closes at once is answered by the question about those.
     */
    fun play(context: android.content.Context, with: InstalledEmulator, failed: String, newSettings: Boolean = false) {
        val game = ui.value.game ?: return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                game.fileHere(container.settings.current)?.let { EmulatorCatalog.playFile(it, game.system) }
            }
            val retroArch = with.emulator.id == "retroarch"
            if (retroArch) withContext(Dispatchers.IO) { RetroArchGames.placeBios(container.settings.current, game.system) }
            container.missingCore(with, game.system, file)?.let { missing ->
                missingCore.value = missing
                return@launch
            }
            if (container.players.question(with) != null || !container.players.prepare(with, game.system, file)) {
                playersQuestion.value = container.players.question(with)?.let { with to it }
                return@launch
            }
            if (container.players.worksAgain()) controllersReady(context)
            // A setup left half way is not what the person wants now.
            container.guide.stop()
            val given = if (retroArch && file != null) withContext(Dispatchers.IO) { RetroArchGames.prepare(game.system, file) } else file
            val started = given != null && runCatching { with.start(context, given, game.system, container.players.sentAlong(with)) }
                .onFailure { AppLog.warn("Play", "${with.emulator.name} did not start ${game.fileName}", it) }.isSuccess
            if (started) {
                AppLog.info("Play", "Started ${game.fileName} in ${with.emulator.name} (${with.packageName})")
                container.playTimes.started(game.key)
                vitaStartedAt = if (with.emulator.id == "vita3k") android.os.SystemClock.elapsedRealtime() else null
                trustedStart = with.takeIf { it.emulator.id == "retroarch" }?.let { EmulatorCatalog.retroArchCore(game.system, file) }
                    ?.takeIf { it in container.settings.current.prefs.trustedCores }?.let { it to android.os.SystemClock.elapsedRealtime() }
                // These three have an answer of their own when the emulator closes at once.
                if (vitaStartedAt == null && trustedStart == null && !newSettings) container.earlyClose.started(with, game.title, game.systemName, emulators(context).size > 1)
                // Only a choice is remembered: with one emulator there was none, and another one installed later is asked about.
                if (emulators(context).size > 1) container.settings.updatePrefs { it.copy(emulators = it.emulators + (game.system to with.emulator.id)) }
            } else {
                message.value = failed
                container.feedback.play(Effect.Error)
            }
        }
    }

    /** Settings were looked up for this game, so Play starts it at once from now on. */
    suspend fun settingsSeen() {
        val key = ui.value.game?.key ?: return
        container.settings.updatePrefs { it.copy(playerSettingsSeen = it.playerSettingsSeen + key) }
        container.settings.settings.first { key in it.prefs.playerSettingsSeen }
    }

    /** Starts the game with [report]'s settings. [refused] is shown when the emulator could not be given them. */
    suspend fun playWithSettings(context: android.content.Context, ask: PlayerSettingsAsk, report: PlayerReport, refused: String, failed: String) {
        val game = ui.value.game ?: return
        val packageName = ask.with?.packageName ?: Steam.launcher(context) ?: return
        val file = withContext(Dispatchers.IO) { game.fileHere(container.settings.current)?.let { EmulatorCatalog.playFile(it, game.system) } }
        val start = runCatching { container.playerSettings.use(ask.emulator, report, game, file, packageName) }
            .onFailure { AppLog.warn("EmuReady", "Settings could not be used for ${game.title}", it) }
            .getOrElse {
                // The next Play starts the game instead of offering the same again.
                settingsSeen()
                say(refused)
                return
            }
        settingsSeen()
        // GameNative asks by itself, after the game, whether to keep the settings.
        if (ask.emulator != ReadyEmulator.GameNative) withContext(Dispatchers.IO) {
            runCatching { container.playerSettings.memory.started(SettingsTrial(game.key, ask.emulator.type, ask.tried + report.id, System.currentTimeMillis())) }
        }
        when {
            start == null -> ask.with?.let { play(context, it, failed, newSettings = ask.emulator != ReadyEmulator.GameNative) }
            runCatching { context.startActivity(start) }.isSuccess -> container.playTimes.started(game.key)
            else -> say(failed)
        }
    }

    /** The start with new settings the user came back from a moment ago. */
    val settingsTrial = MutableStateFlow<SettingsTrial?>(null)

    /** Puts back the settings the game had before. False when that did not work. */
    suspend fun undoSettings(ask: PlayerSettingsAsk): Boolean {
        val game = ui.value.game ?: return false
        val packageName = ask.with?.packageName ?: return false
        val file = withContext(Dispatchers.IO) { game.fileHere(container.settings.current)?.let { EmulatorCatalog.playFile(it, game.system) } }
        return runCatching { container.playerSettings.undo(ask.emulator, game, file, packageName) }
            .onFailure { AppLog.warn("EmuReady", "The old settings of ${game.title} could not be put back", it) }.isSuccess
    }

    private var vitaStartedAt: Long? = null

    /** The core a game was started with on the user's word, and when. */
    private var trustedStart: Pair<String, Long>? = null

    /** The RetroArch core to get before the game can start. */
    val missingCore = MutableStateFlow<MissingCore?>(null)

    /** The emulator whose folder is needed to set the players before the game can start. */
    val playersQuestion = MutableStateFlow<Pair<InstalledEmulator, PlayersQuestion>?>(null)

    /**
     * Vita3K closes again without a word when the game is not installed inside it, so the app
     * says [why]. RetroArch does the same without its core, so then the user's word that the core
     * is there no longer counts and [noCore] is shown.
     */
    fun cameBack(why: String, noCore: String) {
        container.playerSettings.memory.cameBack(gameKey)?.let { settingsTrial.value = it }
        trustedStart?.let { (core, at) ->
            val away = android.os.SystemClock.elapsedRealtime() - at
            if (away < InstalledEmulator.ClosesWithinMs) return@let
            trustedStart = null
            if (away < 6_000) {
                viewModelScope.launch { container.settings.updatePrefs { it.copy(trustedCores = it.trustedCores - core) } }
                say(noCore)
            }
        }
        val since = vitaStartedAt ?: return
        vitaStartedAt = null
        if (android.os.SystemClock.elapsedRealtime() - since < 10_000) say(why)
    }

    /** The game's file on this device, when it is a single file that can be shared. */
    suspend fun installedFile(): File? = withContext(Dispatchers.IO) {
        val game = ui.value.game ?: return@withContext null
        game.fileHere(container.settings.current)?.takeIf { it.isFile }
    }

    fun say(text: String) {
        message.value = text
        container.feedback.play(Effect.Error)
    }

    fun clearMessage() {
        message.value = null
    }
}

private fun shareFile(context: Context, file: File, chooserTitle: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, chooserTitle))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameDetailScreen(gameKey: String, onBack: () -> Unit, onOpenGame: (String) -> Unit, onDownloads: () -> Unit) {
    val vm = appViewModel(key = "detail/$gameKey") { GameDetailViewModel(it, gameKey) }
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    /** The name of the older copy here while the update question is open. */
    var updateFrom by remember { mutableStateOf<String?>(null) }
    var shelfPicker by remember { mutableStateOf(false) }
    var newShelf by remember { mutableStateOf(false) }
    var fullScreenshot by remember { mutableStateOf<String?>(null) }
    var achievement by remember { mutableStateOf<Achievement?>(null) }
    var extrasOpen by remember { mutableStateOf<ExtraKind?>(null) }
    var calendarOpen by remember { mutableStateOf(false) }
    var playWith by remember { mutableStateOf<List<InstalledEmulator>?>(null) }
    val played by LocalContainer.current.playTimes.played.collectAsState()
    val noEmulator = str(R.string.play_none_known)
    val androidProgress by vm.androidProgress.collectAsState()
    // Android's installer comes in front of the app, so what is installed is read again on the way back.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose { }
    }
    var playerSettings by remember { mutableStateOf<PlayerSettingsAsk?>(null) }
    var installOffer by remember { mutableStateOf<Installable?>(null) }
    var manualOpen by rememberSaveable { mutableStateOf<String?>(null) }
    val playTimes = LocalContainer.current.playTimes
    val playFailed = context.getString(R.string.play_failed)
    val vitaNotInstalled = str(R.string.play_vita_install)
    val settingsFailed = str(R.string.player_settings_not_used)
    val container = LocalContainer.current
    val coreClosed = str(R.string.core_closed)
    LifecycleResumeEffect(vm) {
        vm.cameBack(vitaNotInstalled, coreClosed)
        onPauseOrDispose { }
    }
    val extras = LocalContainer.current.extras
    val missingCore by vm.missingCore.collectAsState()
    val playersQuestion by vm.playersQuestion.collectAsState()
    val settingsTrial by vm.settingsTrial.collectAsState()
    val settings by LocalContainer.current.settings.settings.collectAsState()
    val retro = LocalContainer.current.retro
    val biosOffer by vm.biosOffer.offer.collectAsState()
    val unzipQuestion by vm.unzipQuestion.collectAsState()
    val lookingInside by vm.lookingInside.collectAsState()
    val notOffered = str(R.string.detail_no_source)
    val shareTitle = str(R.string.action_share)
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    PadHandler(enabled = !confirmDelete && updateFrom == null && !shelfPicker && !newShelf && biosOffer == null && achievement == null && extrasOpen == null && !calendarOpen && unzipQuestion == null && playWith == null && installOffer == null && playerSettings == null && missingCore == null && playersQuestion == null && settingsTrial == null && manualOpen == null) {
        when (it) {
            PadButton.Select -> vm.toggleFavorite()
            PadButton.X -> onDownloads()
            else -> Unit
        }
    }

    /** The first Play of a game looks for settings of other players, unless the user turned that off. */
    fun askFirst(game: LibraryGame, with: InstalledEmulator?): Boolean {
        val prefs = container.settings.current.prefs
        if (prefs.playerSettings == false || game.key in prefs.playerSettingsSeen) return false
        val emulator = container.playerSettings.emulator(game, with) ?: return false
        playerSettings = PlayerSettingsAsk(emulator, with, beforePlay = true)
        return true
    }

    /** Play: starts the game, or asks which emulator, or offers to install one. */
    fun startGame(game: LibraryGame) {
        if (game.system == AndroidGames.System) {
            vm.playAndroid(context)
            return
        }
        if (!canPlay(context, game.system)) {
            installOffer = AppInstaller.forSystem(game.system)
            if (installOffer == null) vm.say(noEmulator)
            return
        }
        if (askFirst(game, if (game.system == Steam.System) null else vm.defaultEmulator(vm.emulators(context)))) return
        if (game.system == Steam.System) {
            if (!Steam.start(context, playTimes, game.key)) vm.say(playFailed.format("GameNative"))
            return
        }
        val found = vm.emulators(context)
        val one = vm.defaultEmulator(found)
        if (one != null) vm.play(context, one, playFailed.format(one.emulator.name)) else playWith = found
    }

    val game = ui.game
    val settingsFor = remember(game, visits, settings.prefs.emulators) {
        val with = if (game == null || game.system == Steam.System) null else vm.defaultEmulator(vm.emulators(context))
        game?.takeIf { it.system != Steam.System || Steam.launcher(context) != null }
            ?.let { container.playerSettings.emulator(it, with) }?.let { PlayerSettingsAsk(it, with, beforePlay = false) }
    }
    Column(Modifier.fillMaxSize()) {
        NeonTopBar(title = game?.title ?: "", subtitle = game?.systemName, onBack = onBack, selectBelow = false)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                ui.loading -> LoadingState()
                game == null -> MessageState(str(R.string.detail_gone), str(R.string.action_back), onBack)
                else -> {
                    val installed = ui.badges.isInstalled(game)
                    val androidGame by produceState<AndroidGames.State?>(null, game.key, installed, visits, androidProgress == null) {
                        value = if (installed && game.system == AndroidGames.System) vm.androidGame(context) else null
                    }
                    val favorite = ui.badges.isFavorite(game)
                    val download = ui.badges.download(game)
                    // The best source that knows anything about the game describes it.
                    val detail = (ui.copies.firstOrNull { it.detail != GameDetail() } ?: ui.copies.firstOrNull())?.detail
                    val older = remember(ui.badges, game) { ui.badges.olderCopy(game) }
                    val primary = remember { FocusRequester() }
                    // Asked once per visit; a source without updates or DLC simply has none to show.
                    val page by produceState(GamePage(), game.key) {
                        value = runCatching { extras.page(game) }.onFailure { AppLog.warn("Extras", "The game's page on the server could not be read", it) }.getOrDefault(GamePage())
                    }
                    val extraFiles = page.extras
                    // RomM counts updates and DLC into a game's size, but Download leaves them out.
                    val extraBytes = remember(extraFiles) { extraFiles.groupBy { it.sourceId }.mapValues { (_, files) -> files.filter { it.pieces.isEmpty() }.sumOf { it.sizeBytes } } }
                    val ownSizes = ui.copies.associateWith { ownSize(it.row.sizeBytes, extraBytes[it.source.id] ?: 0) }
                    val extraStates by remember(extraFiles) { extras.observe(extraFiles) }.collectAsState(emptyList())
                    val keys = keysInUse()
                    LaunchedEffect(keys) { primary.takePageFocus() }
                    val active = download?.status?.isActive == true
                    val paused = download?.status == DownloadStatus.Paused
                    // Cancel and Delete go away with what they end, and the selector then belongs on the main button.
                    var backToMain by remember { mutableStateOf(false) }
                    LaunchedEffect(active || paused, installed) {
                        if (backToMain) { backToMain = false; primary.requestPageFocus() }
                    }
                    Row(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                        Column(Modifier.width(210.dp).padding(top = 16.dp)) {
                            CoverImage(
                                game.coverUrl, game.title,
                                Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(16.dp)).background(Neon.Panel),
                            )
                        }
                        Column(
                            Modifier.weight(1f).padding(start = 20.dp).padScroll(rememberScrollState()).padding(top = 16.dp, bottom = 40.dp),
                        ) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val look = systemLook(game.system, game.systemName)
                                Pill(look.short, look.color)
                                if (installed) Pill(str(if (game.system == AndroidGames.System && androidGame?.installed != true) R.string.badge_downloaded else R.string.tab_installed), Neon.Success)
                                game.regions.forEach { Pill(it, Neon.Accent) }
                                game.languages.forEach { Pill(it, Neon.Third) }
                                detail?.tags?.forEach { Pill(it, Neon.TextDim) }
                                detail?.revision?.let { Pill(it, Neon.TextDim) }
                            }
                            if (game.fileName.isNotBlank()) Text(
                                listOfNotNull(
                                    game.fileName,
                                    (ownSizes.values.maxOrNull() ?: game.sizeBytes).takeIf { it > 0 }?.let(::formatBytes),
                                ).joinToString(" · "),
                                color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp),
                            )
                            played[game.key]?.takeIf { it.lastPlayedAt > 0 }?.let { times ->
                                Text(
                                    str(R.string.played_line, playedFor(times.totalMs), DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(times.lastPlayedAt))),
                                    color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            if (download != null && (download.status.isActive || download.status == DownloadStatus.Failed || download.status == DownloadStatus.Paused)) {
                                DownloadProgress(download)
                            }
                            FlowRow(
                                Modifier.padding(top = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val failed = download?.status == DownloadStatus.Failed
                                val toInstall = androidGame?.installed == false
                                // One button that changes, not one for each state: a button that is taken away drops the selector.
                                val main: Triple<ImageVector, Int, () -> Unit>? = when {
                                    active -> Triple(Icons.Filled.Pause, R.string.action_pause) { vm.pause() }
                                    paused -> Triple(Icons.Filled.PlayArrow, R.string.action_resume) { vm.resume() }
                                    game.system == Steam.System -> Triple(Icons.Filled.PlayArrow, R.string.action_play) { startGame(game) }
                                    installed -> Triple(
                                        if (toInstall) Icons.Filled.SystemUpdateAlt else Icons.Filled.PlayArrow,
                                        if (toInstall) R.string.action_install else R.string.action_play,
                                    ) { startGame(game) }
                                    game.downloadable -> Triple(
                                        if (failed) Icons.Filled.Refresh else Icons.Filled.Download, if (failed) R.string.action_retry else R.string.action_download,
                                    ) { vm.download(notOffered) }
                                    else -> null
                                }
                                main?.let { (icon, label, act) -> ActionButton(icon, str(label), Modifier.focusRequester(primary), filled = true, onClick = act) }
                                if (active || paused) {
                                    ActionButton(Icons.Filled.Close, str(R.string.action_cancel)) { backToMain = true; if (active) vm.cancel() else vm.remove() }
                                } else if (installed && game.system != Steam.System) {
                                    if (androidGame?.newer == true) {
                                        ActionButton(Icons.Filled.SystemUpdateAlt, str(R.string.action_update)) { vm.playAndroid(context, update = true) }
                                    }
                                    if (older != null && game.downloadable) ActionButton(Icons.Filled.SystemUpdateAlt, str(R.string.action_update)) { updateFrom = older }
                                    if (ui.badges.isInRomFolder(game)) ActionButton(Icons.Filled.Delete, str(R.string.action_delete)) { backToMain = true; confirmDelete = true }
                                }
                                ActionButton(
                                    if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    str(if (favorite) R.string.action_unfavorite else R.string.action_favorite),
                                    if (main == null) Modifier.focusRequester(primary) else Modifier,
                                ) { vm.toggleFavorite() }
                                if (installed || game.system == Steam.System) settingsFor?.let { ask ->
                                    ActionButton(Icons.Filled.Tune, str(R.string.player_settings)) { playerSettings = ask }
                                }
                                ActionButton(Icons.Filled.Bookmarks, str(R.string.action_shelves)) { shelfPicker = true }
                                ExtraKind.entries.forEach { kind ->
                                    val count = extraFiles.count { it.kind == kind }
                                    if (count > 0) ActionButton(
                                        if (kind == ExtraKind.Update) Icons.Filled.SystemUpdateAlt else Icons.Filled.Extension,
                                        str(R.string.extras_count, str(if (kind == ExtraKind.Update) R.string.extras_updates else R.string.extras_dlc), count),
                                    ) { extrasOpen = kind }
                                }
                                page.manualUrl?.let { url ->
                                    ActionButton(Icons.AutoMirrored.Filled.MenuBook, str(R.string.action_manual)) { manualOpen = url }
                                }
                                if (installed && !game.isFolder) ActionButton(Icons.Filled.Share, shareTitle) {
                                    scope.launch { vm.installedFile()?.let { runCatching { shareFile(context, it, shareTitle) } } }
                                }
                            }
                            androidProgress?.let { Text(str(R.string.android_preparing, (it * 100).toInt()), color = Neon.Text, modifier = Modifier.padding(top = 8.dp)) }
                            if (lookingInside) Text(str(R.string.emulators_checking), color = Neon.Text, modifier = Modifier.padding(top = 8.dp))
                            ui.message?.let { Text(it, color = Neon.Error, modifier = Modifier.padding(top = 8.dp)) }
                            extrasOpen?.let { kind ->
                                ExtrasDialog(kind, extraStates, settings, onDownload = { files -> scope.launch { extras.download(files, game) } }) { extrasOpen = null }
                            }

                            val raId = ui.copies.firstNotNullOfOrNull { it.detail.raId }
                            val achievements by produceState<GameAchievements?>(null, raId) {
                                value = raId?.let { id -> runCatching { retro.achievements(id) }.getOrNull() }
                            }
                            achievements?.takeIf { it.total > 0 }?.let { AchievementRow(it) { shown -> achievement = shown } }

                            detail?.summary?.let {
                                SectionTitle(str(R.string.detail_about))
                                Text(it, color = Neon.Text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                            }
                            val facts = listOfNotNull(
                                game.releaseDate?.let { str(R.string.detail_released) to DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) },
                                detail?.developer?.let { str(R.string.detail_developer) to it },
                                detail?.publisher?.let { str(R.string.detail_publisher) to it },
                                detail?.genres?.takeIf { it.isNotEmpty() }?.let { str(R.string.detail_genres) to it.joinToString(", ") },
                                detail?.franchises?.takeIf { it.isNotEmpty() }?.let { str(R.string.detail_franchise) to it.joinToString(", ") },
                                detail?.gameModes?.takeIf { it.isNotEmpty() }?.let { str(R.string.detail_modes) to it.joinToString(", ") },
                                detail?.players?.let { str(R.string.detail_players) to it },
                                detail?.rating?.let { str(R.string.detail_rating) to "%.0f / 100".format(it) },
                                detail?.ageRatings?.takeIf { it.isNotEmpty() }?.let { str(R.string.detail_age) to it.joinToString(", ") },
                            )
                            if (facts.isNotEmpty()) {
                                SectionTitle(str(R.string.detail_info))
                                facts.forEach { (label, value) ->
                                    Row(Modifier.padding(top = 4.dp)) {
                                        Text(label, color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(130.dp))
                                        Text(value, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            val sittings = played[game.key]?.sessions.orEmpty()
                            val earned = achievements?.achievements.orEmpty().filter { it.earnedAt != null }
                            if (sittings.isNotEmpty() || earned.isNotEmpty()) {
                                SectionTitle(str(R.string.detail_play_calendar))
                                val shape = RoundedCornerShape(12.dp)
                                PlayCalendar(sittings, Modifier.padding(top = 8.dp).neonClickable(shape, zoom = 1.01f) { calendarOpen = true }.padding(8.dp), earned)
                                if (calendarOpen) PlayCalendarDialog(sittings, earned, { calendarOpen = false })
                            }
                            if (page.notes.isNotEmpty()) {
                                SectionTitle(str(R.string.detail_reviews))
                                page.notes.take(5).forEach { note ->
                                    Text(
                                        listOf(note.title, note.author).filter { it.isNotBlank() }.joinToString(" · "),
                                        color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                                    )
                                    if (note.text.isNotBlank()) Text(note.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (ui.screenshots.isNotEmpty()) {
                                SectionTitle(str(R.string.detail_screenshots))
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ui.screenshots.forEach { url ->
                                        CoverImage(
                                            url, "",
                                            Modifier.height(140.dp).aspectRatio(16f / 10f)
                                                .neonClickable(RoundedCornerShape(10.dp)) { fullScreenshot = url }
                                                .clip(RoundedCornerShape(10.dp)).background(Neon.Panel),
                                        )
                                    }
                                }
                            }
                            SectionTitle(str(R.string.sources))
                            ui.copies.forEach { copy ->
                                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Pill(copy.source.type.name, Neon.Third)
                                    Text(
                                        copy.source.name + (ownSizes[copy]?.takeIf { it > 0 }?.let { " · " + formatBytes(it) } ?: ""),
                                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp),
                                    )
                                }
                            }
                            if (ui.otherVersions.isNotEmpty()) {
                                SectionTitle(str(R.string.detail_other_versions))
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ui.otherVersions.forEach { other ->
                                        Column(Modifier.width(120.dp)) {
                                            GameCard(other, ui.badges, showSystem = false, onClick = { onOpenGame(other.key) })
                                            Text(
                                                (other.regions + other.languages).joinToString(", ").ifEmpty { other.fileName },
                                                color = Neon.TextDim, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                                modifier = Modifier.padding(top = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            ControllerHints(
                listOf(
                    Hint(PadButton.A, str(R.string.hint_select)),
                    Hint(PadButton.Select, str(R.string.hint_favorite)),
                    Hint(PadButton.X, str(R.string.downloads_title)),
                    Hint(PadButton.B, str(R.string.action_back)),
                ),
                Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
            )
        }
    }

    if (confirmDelete && game != null) ConfirmDialog(
        str(R.string.delete_title), str(R.string.delete_text, ui.badges.nameHere(game) ?: game.title) +
            if (remember(game.key) { game.fileHere(settings)?.let { ExtraFolders.of(ExtraFolders.home(it)) }.orEmpty().isNotEmpty() }) " " + str(R.string.delete_text_extras) else "",
        str(R.string.action_delete),
        onConfirm = { confirmDelete = false; vm.delete() }, onDismiss = { confirmDelete = false }, destructive = true,
    )
    updateFrom?.let { old ->
        if (game != null) UpdateGamePopup(game, old, { replace -> updateFrom = null; vm.updateGame(notOffered, replace) }) { updateFrom = null }
    }
    // One press puts the game on the shelf (or takes it off) and closes the popup.
    if (shelfPicker) ShelvesDialog(
        ui.shelves,
        onPick = { shelf -> vm.toggleShelf(shelf.id); shelfPicker = false },
        onDismiss = { shelfPicker = false },
        checked = ui.onShelves,
        emptyText = str(R.string.shelf_hint),
        onCreate = { shelfPicker = false; newShelf = true },
    )
    // The list comes back afterwards, with the new shelf ticked in it.
    if (newShelf) TextInputDialog(
        str(R.string.shelf_new), "", str(R.string.shelf_name),
        onSave = { name -> if (name.isNotBlank()) { newShelf = false; vm.createShelf(name) { shelfPicker = true } } },
        onDismiss = { newShelf = false; shelfPicker = true },
        hint = str(R.string.shelf_hint),
    )
    biosOffer?.let { BiosOfferDialog(it, vm.biosOffer::accept, vm.biosOffer::decline) }
    installOffer?.let { app ->
        if (game != null) InstallOffer(
            app, game.system, game.systemName, File(game.fileName),
            onReady = { installOffer = null; startGame(game) }, onDismiss = { installOffer = null },
        )
    }
    playerSettings?.let { ask ->
        if (game != null) PlayerSettingsDialog(
            ask, game.title, game.system,
            onUse = { report ->
                vm.playWithSettings(context, ask, report, settingsFailed, playFailed.format(ask.emulator.label))
                playerSettings = null
            },
            onPlay = {
                scope.launch {
                    vm.settingsSeen()
                    playerSettings = null
                    startGame(game)
                }
            },
            onDismiss = { playerSettings = null },
            onUndo = suspend { vm.undoSettings(ask) }.takeIf { container.playerSettings.canUndo(ask.emulator, game, ask.with?.packageName) },
        )
    }
    LaunchedEffect(settingsTrial, game, settingsFor) {
        // The game is played in another emulator by now.
        if (game != null && settingsTrial != null && settingsFor?.emulator?.type != settingsTrial?.emulator) vm.settingsTrial.value = null
    }
    settingsTrial?.let { trial ->
        val ask = settingsFor?.takeIf { it.emulator.type == trial.emulator } ?: return@let
        val undo = suspend { vm.undoSettings(ask) }.takeIf { game != null && container.playerSettings.canUndo(ask.emulator, game, ask.with?.packageName) }
        SettingsTrialDialog(
            ask.with?.emulator?.name ?: ask.emulator.label, undo,
            onAnother = {
                scope.launch {
                    // The next settings start from the user's own, and those stay if none is picked.
                    val restored = undo?.invoke() == true
                    vm.settingsTrial.value = null
                    playerSettings = ask.copy(tried = trial.tried, restored = restored)
                }
            },
            onDismiss = { vm.settingsTrial.value = null },
        )
    }
    playersQuestion?.let { (with, what) ->
        PlayersQuestionDialog(
            with, what, onPlay = {
                vm.playersQuestion.value = null
                vm.play(context, with, playFailed.format(with.emulator.name))
            },
            onDismiss = { vm.playersQuestion.value = null },
        )
    }
    missingCore?.let { missing ->
        CoreOffer(
            missing, onReady = {
                vm.missingCore.value = null
                vm.play(context, missing.emulator, playFailed.format(missing.emulator.emulator.name))
            },
            onDismiss = { vm.missingCore.value = null },
        )
    }
    playWith?.let { found ->
        val focus = remember { FocusRequester() }
        NeonPopup(str(R.string.play_with), onDismiss = { playWith = null }, confirm = PopupChoice(PadButton.A, str(R.string.action_play)), text = str(R.string.play_with_hint)) {
            PopupFocus(focus, found.size)
            Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                found.forEachIndexed { index, one ->
                    PopupOption(one.emulator.name, false, if (index == 0) Modifier.focusRequester(focus) else Modifier) {
                        playWith = null
                        vm.play(context, one, playFailed.format(one.emulator.name))
                    }
                }
            }
        }
    }
    unzipQuestion?.let { advice -> UnzipQuestionDialog(ui.game?.systemName.orEmpty(), advice) { answer -> vm.answerUnzip(answer, notOffered) } }
    achievement?.let { one ->
        NeonPopup(
            one.title, onDismiss = { achievement = null },
            text = listOf(one.description, str(R.string.retro_points, one.points), str(if (one.earned) R.string.retro_earned else R.string.retro_locked))
                .filter { it.isNotBlank() }.joinToString("\n"),
        )
    }
    manualOpen?.let { url ->
        if (game != null) ManualDialog(game.title, load = { extras.manual(game, url, File(context.cacheDir, "manuals")) }) { manualOpen = null }
    }
    fullScreenshot?.let { url ->
        PadDialog(onDismissRequest = { fullScreenshot = null }) {
            CoverImage(
                url, "",
                Modifier.fillMaxWidth().aspectRatio(16f / 10f).neonClickable(RoundedCornerShape(12.dp)) { fullScreenshot = null }.clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** "Achievements · 12 / 40" and the game's badges in a row: earned ones in colour first, the rest greyed. */
@Composable
private fun AchievementRow(achievements: GameAchievements, onOpen: (Achievement) -> Unit) {
    SectionTitle(str(R.string.retro_achievements, achievements.earned, achievements.total))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        achievements.achievements.forEach { one ->
            val shape = RoundedCornerShape(8.dp)
            CoverImage(
                if (one.earned) one.badgeUrl else one.lockedBadgeUrl, "",
                Modifier.size(46.dp).neonClickable(shape) { onOpen(one) }.clip(shape).background(Neon.Panel),
            )
        }
    }
}

@Composable
private fun DownloadProgress(download: DownloadEntity) {
    Column(Modifier.padding(top = 12.dp).widthIn(max = 460.dp)) {
        if (download.status == DownloadStatus.Failed) {
            Text(download.error ?: str(R.string.status_failed), color = Neon.Error, style = MaterialTheme.typography.bodySmall)
            return
        }
        LinearProgressIndicator(
            progress = { download.progress },
            color = when (download.status) { DownloadStatus.Extracting -> Neon.Highlight; DownloadStatus.Paused -> Neon.TextDim; else -> Neon.Accent }, trackColor = Neon.PanelHigh,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        )
        Text(downloadLine(download), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** "Downloading · 12 MB of 40 MB · 3 MB/s" for the current state of a queue item. */
@Composable
fun downloadLine(download: DownloadEntity): String {
    val status = str(
        when (download.status) {
            DownloadStatus.Queued -> R.string.status_queued
            DownloadStatus.Downloading -> R.string.status_downloading
            DownloadStatus.Extracting -> R.string.status_extracting
            DownloadStatus.Completed -> R.string.status_completed
            DownloadStatus.Failed -> R.string.status_failed
            DownloadStatus.Cancelled -> R.string.status_cancelled
            DownloadStatus.Paused -> R.string.status_paused
        },
    )
    // A finished download with something to tell (a zip kept packed) says that in place of "Completed".
    if (download.status == DownloadStatus.Completed && !download.error.isNullOrBlank()) return download.error
    return listOfNotNull(
        status,
        when {
            download.status == DownloadStatus.Failed -> download.error
            download.status == DownloadStatus.Completed -> download.bytesTotal.takeIf { it > 0 }?.let(::formatBytes)
            download.bytesTotal > 0 -> str(R.string.bytes_of, formatBytes(download.bytesDone), formatBytes(download.bytesTotal))
            download.bytesDone > 0 -> formatBytes(download.bytesDone)
            else -> null
        },
        download.bytesPerSecond.takeIf { it > 0 && download.status == DownloadStatus.Downloading }?.let { formatBytes(it) + "/s" },
    ).joinToString(" · ")
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val tint = if (filled) Neon.Night else Neon.Text
    Row(
        modifier.neonClickable(shape, onClick = onClick)
            .background(if (filled) Neon.Accent else Neon.PanelHigh, shape)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.padding(end = 8.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Asked at a console's first packed download: unpack such games, or keep them packed? The
 * recommended answer is on the confirm button with the reason above it; Back decides another
 * time and goes by the recommendation for this one game.
 */
@Composable
fun UnzipQuestionDialog(systemName: String, advice: UnzipAdvice.Advice, onAnswer: (Boolean?) -> Unit) {
    val reason = when (advice.reason) {
        UnzipAdvice.Reason.ArcadeSet -> str(R.string.unzip_reason_arcade)
        UnzipAdvice.Reason.RarNeedsUnpacking -> str(R.string.unzip_reason_rar)
        UnzipAdvice.Reason.HoldsDiscFiles -> str(R.string.unzip_reason_disc_files)
        UnzipAdvice.Reason.EmulatorNeedsFiles -> str(R.string.unzip_reason_emulator_needs, advice.emulator.orEmpty())
        UnzipAdvice.Reason.ConsoleNeedsFiles -> str(R.string.unzip_reason_console_needs)
        UnzipAdvice.Reason.EmulatorOpensPacked -> str(R.string.unzip_reason_emulator_opens, advice.emulator.orEmpty())
        UnzipAdvice.Reason.ConsoleOpensPacked -> str(R.string.unzip_reason_console_opens)
    }
    val unpack = str(R.string.action_unpack)
    val keep = str(R.string.action_keep_packed)
    NeonPopup(
        str(R.string.unzip_ask_title, systemName), onDismiss = { onAnswer(null) },
        confirm = PopupChoice(PadButton.A, str(R.string.recommended, if (advice.unpack) unpack else keep)) { onAnswer(advice.unpack) },
        extras = listOf(PopupChoice(PadButton.X, if (advice.unpack) keep else unpack) { onAnswer(!advice.unpack) }),
        backLabel = str(R.string.action_not_now),
        text = reason + "\n" + str(R.string.unzip_ask_later),
        maxWidth = 600.dp,
    )
}

/** What a game takes without its [extras]. Sizes that do not add up are left as the server said. */
internal fun ownSize(total: Long, extras: Long): Long = if (extras in 0 until total) total - extras else total

/** "3 h 20 min", or "45 min" under an hour. */
@Composable
internal fun playedFor(ms: Long): String {
    // Less than a minute is still played.
    val minutes = maxOf(ms / 60_000, if (ms > 0) 1 else 0).toInt()
    return if (minutes >= 60) str(R.string.duration_hours, minutes / 60, minutes % 60) else str(R.string.duration_minutes, minutes)
}

/** Asks whether the newer version takes the place of the older one on this device, or comes beside it. */
@Composable
internal fun UpdateGamePopup(game: LibraryGame, old: String, onUpdate: (replace: Boolean) -> Unit, onDismiss: () -> Unit) {
    NeonPopup(
        str(R.string.update_game_title, game.title), onDismiss,
        confirm = PopupChoice(PadButton.A, str(R.string.action_update)) { onUpdate(true) },
        extras = listOf(PopupChoice(PadButton.X, str(R.string.update_keep_both)) { onUpdate(false) }),
        text = listOf(
            str(R.string.update_game_here, old), str(R.string.update_game_new, game.fileName + if (game.sizeBytes > 0) " · " + formatBytes(game.sizeBytes) else ""),
            "", str(R.string.update_game_text),
        ).joinToString("\n"),
        maxWidth = 640.dp,
    )
}
