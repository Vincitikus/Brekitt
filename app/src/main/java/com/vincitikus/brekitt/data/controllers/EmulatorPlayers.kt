package com.vincitikus.brekitt.data.controllers

import com.vincitikus.brekitt.BuildConfig
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.bridge.Bridge
import com.vincitikus.brekitt.data.emulators.DocumentTree
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** An emulator's own files, by their path in its folder. */
interface EmulatorFiles {
    suspend fun read(path: String): String?
    suspend fun write(path: String, text: String)
    suspend fun delete(path: String)
}

/** What stands between the players and a game, and what the person can do about it. */
enum class PlayersQuestion {
    /** The emulator's folder has to be opened for the app. */
    Folder,
    /** The app's own controllers need Wi-Fi once after a restart. */
    Wifi,
    /** They could not be started. */
    Failed,
    /** A part of the guided setup is missing. */
    Setup,
}

/** Tells an emulator which controller is which player, right before it starts a game. */
class EmulatorPlayers(private val context: Context, private val pads: Pads, private val bridge: Bridge, private val own: OwnPads, private val lights: PlayerLights, private val shared: () -> File) {
    private val kept = context.getSharedPreferences("controllers", Context.MODE_PRIVATE)

    /** The emulators whose players are in files of their own folder, and what that folder's provider is called. */
    private fun authority(with: InstalledEmulator): String? = when (with.emulator.id) {
        "dolphin", "eden" -> "${with.packageName}.user"
        "cemu" -> "${with.packageName}.provider"
        else -> null
    }

    private fun isWholeFolder(authority: String, tree: Uri): Boolean = tree.authority == authority && DocumentsContract.getTreeDocumentId(tree).trimEnd('/') == Root

    private fun opened(authority: String): Uri? = context.contentResolver.persistedUriPermissions.firstOrNull { it.isWritePermission && isWholeFolder(authority, it.uri) }?.uri

    /** Whether there is anything to tell: the built-in controls alone need nothing, unless there were others before. */
    private fun matters(with: InstalledEmulator, now: PadsState): Boolean =
        now.forGame.isNotEmpty() && (now.forGame.any { it.link != PadLink.BuiltIn } || kept.contains(key(with)))

    private fun key(with: InstalledEmulator) = "players/${with.packageName}"

    /** Whether a game of these players needs the app's own controllers in [with]. */
    private fun needsOwn(with: InstalledEmulator, now: PadsState): Boolean = when {
        // Once its players are the app's own controllers, it listens to no other.
        with.emulator.id == "hakux" && settled(with, true) -> now.forGame.isNotEmpty()
        flycastLacks(with, now) -> true
        else -> now.forGame.size > 1 && needsOwnForSeveral(with, now)
    }

    /**
     * Whether Flycast would miss a player's triggers: it knows them only as axes, and has no file for that controller yet that
     * could say otherwise. It makes one as soon as it sees the controller, so this is for the first game.
     */
    private fun flycastLacks(with: InstalledEmulator, now: PadsState): Boolean = with.emulator.id == "flycast" && bridge.supported && bridge.reachable &&
        kept.getStringSet(mappedKey(with), null).orEmpty().let { mapped -> now.forGame.any { it.link != PadLink.BuiltIn && it.triggerKeys && !it.movingTriggers && it.name !in mapped } }
    private fun mappedKey(with: InstalledEmulator) = "mapped/${with.packageName}/${installed(with)?.firstInstallTime}"

    private fun needsOwnForSeveral(with: InstalledEmulator, now: PadsState): Boolean = when (with.emulator.id) {
        in ByFirstPress -> true
        in TakesPlayers -> !takesPlayers(with)
        // RetroArch can't tell two controllers of the same kind apart.
        "retroarch" -> byFirstPress(with) || now.forGame.distinctBy { it.vendor to it.product }.size < now.forGame.size
        else -> false
    }

    /** Whether [with] numbers its players by who presses a button first, whatever it is told. */
    private fun byFirstPress(with: InstalledEmulator): Boolean = when (with.emulator.id) {
        in ByFirstPress -> true
        in TakesPlayers -> !takesPlayers(with)
        "retroarch" -> !atLeast(installed(with)?.versionName.orEmpty(), RetroArchReserves)
        else -> false
    }

    /** Whether an emulator is on this device that only gets its players through the app's own controllers. */
    fun hereForOwnPads(): Boolean = EmulatorCatalog.all.filter { it.id in ByFirstPress || it.id in EmulatorTour.Needed || it.id == "retroarch" }.any { emulator ->
        emulator.packages.any { name -> runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess }
    }

    @Volatile private var failed = false
    /** A question was shown, so it is worth saying once it works again. */
    @Volatile private var troubled = false
    private val playAnyway = HashSet<PlayersQuestion>()

    /** What to ask before a game starts in [with]; null for nothing. None is asked again after "Play Anyway", until the app starts anew. */
    fun question(with: InstalledEmulator): PlayersQuestion? {
        val now = pads.state.value
        val asked = when {
            needsFolder(with) -> PlayersQuestion.Folder
            !bridge.supported || (!needsOwn(with, now) && tourFor(with, now) == null) -> null
            own.runs && !failed && (tourFor(with, now) == null || bridge.reachable) -> null
            !bridge.ready || bridge.lost -> PlayersQuestion.Setup
            !bridge.reachable -> PlayersQuestion.Wifi
            failed -> PlayersQuestion.Failed
            else -> null
        }?.takeIf { it !in playAnyway }
        if (asked != null && asked != PlayersQuestion.Folder) troubled = true
        return asked
    }

    /** The person wants to play without an answer to [question]. */
    fun skip(question: PlayersQuestion, with: InstalledEmulator) { if (question == PlayersQuestion.Folder) askedForFolder(with) else playAnyway += question }

    /** The person wants the app to try again. */
    fun tryAgain() { failed = false }

    /** Whether to say that the controllers work again. True only once. */
    fun worksAgain(): Boolean = (troubled && own.active.value).also { if (it) { troubled = false; playAnyway.clear() } }

    /** Whether the person has to open the folder of [with] for the app before its players can be set. Asked only once. */
    private fun needsFolder(with: InstalledEmulator): Boolean {
        val authority = authority(with) ?: return false
        return matters(with, pads.state.value) && opened(authority) == null && !bridge.reachable && !kept.getBoolean("asked/$authority", false)
    }

    /** The person was asked for the folder of [with], whatever the answer. */
    private fun askedForFolder(with: InstalledEmulator) = kept.edit().putBoolean("asked/${authority(with)}", true).apply()

    /** Where the folder picker should open. */
    fun folderStart(with: InstalledEmulator): Uri = DocumentsContract.buildRootUri(authority(with), Root)

    /** Keeps the permission for the folder [tree]. False when it is not the one of [with]. */
    fun acceptFolder(with: InstalledEmulator, tree: Uri): Boolean = isWholeFolder(authority(with) ?: return false, tree) && runCatching {
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }.onFailure { AppLog.warn(Tag, "The permission for the emulator's folder could not be kept", it) }.isSuccess

    /** What goes along with the start of a game in an emulator that takes its players that way; null for none. */
    fun sentAlong(with: InstalledEmulator): Array<String>? {
        val now = pads.state.value.forGame
        return now.map { it.descriptor }.toTypedArray().takeIf { takesPlayers(with) && now.any { pad -> pad.link != PadLink.BuiltIn } }
    }

    /** Whether [with] is a version that takes the players with the start of a game. The older ones go by who presses first. */
    private fun takesPlayers(with: InstalledEmulator): Boolean = when (val since = TakesPlayers[with.emulator.id]) {
        null -> false
        "" -> true
        else -> atLeast(installed(with)?.versionName.orEmpty(), since)
    }

    private fun settledKey(with: InstalledEmulator) = "settled/${with.packageName}"
    private fun installed(with: InstalledEmulator) = runCatching { context.packageManager.getPackageInfo(with.packageName, 0) }.getOrNull()
    /** Removing an emulator takes its settings along. */
    private fun settled(with: InstalledEmulator, on: Boolean) = kept.getString(settledKey(with), null) == "$on ${installed(with)?.firstInstallTime}"

    /** What a setting of the emulator has to be changed to for these players, where it keeps that to itself; null for nothing to do. */
    private fun tourFor(with: InstalledEmulator, now: PadsState): Boolean? {
        val on = when (with.emulator.id) {
            "hakux", "m64plus" -> true.takeIf { now.forGame.size > 1 }
            // A few games don't start with it, so it is on for three and more only.
            "armsx2" -> (now.forGame.size > 2).takeIf { it || settled(with, true) }
            else -> null
        } ?: return null
        // What did not work twice only will with another version.
        return on.takeIf { !settled(with, on) && kept.getInt(missedKey(with), 0) < 2 }
    }
    private fun missedKey(with: InstalledEmulator) = "missed/${with.packageName}/${installed(with)?.lastUpdateTime}/${BuildConfig.VERSION_CODE}"

    private suspend fun say(text: Int, with: InstalledEmulator) = withContext(Dispatchers.Main) { Toast.makeText(context, context.getString(text, with.emulator.name), Toast.LENGTH_LONG).show() }

    /** Changes that setting through the emulator's own pages, which takes a few seconds and happens once. */
    private suspend fun settle(with: InstalledEmulator, on: Boolean) {
        try {
            val tour = EmulatorTour.of(context, with.emulator.id, with.packageName, on, own::only) ?: return
            say(R.string.pads_tour, with)
            // It can only choose controllers that are there.
            if (with.emulator.id == "hakux" && !own.begin(speak = false)) return
            bridge.tour(with.packageName) { hands ->
                try { withTimeout(TourWithinMs) { tour.walk(hands) } } catch (e: Exception) {
                    tour.undo?.let { undo ->
                        AppLog.info(Tag, "Putting back: ${e.message}")
                        withContext(NonCancellable) { runCatching { withTimeout(TourWithinMs) { undo.walk(hands) } }.onFailure { AppLog.warn(Tag, "It could not be put back", it) } }
                    }
                    throw e
                }
            }
            // Android lets only an app in front open a game.
            delay(BackWithinMs)
            kept.edit().putString(settledKey(with), "$on ${installed(with)?.firstInstallTime}").apply()
            AppLog.info(Tag, "${with.emulator.name} is ready for several controllers")
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            AppLog.warn(Tag, "${with.emulator.name} could not be made ready", e)
            kept.edit().putInt(missedKey(with), kept.getInt(missedKey(with), 0) + 1).apply()
            say(R.string.pads_tour_failed, with)
            delay(BackWithinMs)
        } finally { if (with.emulator.id == "hakux") own.end() }
    }

    /** Gets the players to [with] for a game of [system]. False when there is a [question] first, which is not asked twice. */
    suspend fun prepare(with: InstalledEmulator, system: String, game: File?): Boolean {
        val now = pads.state.value
        if (bridge.supported && bridge.reachable) tourFor(with, now)?.let { settle(with, it) }
        val wanted = bridge.supported && needsOwn(with, now) && own.available && !(failed && PlayersQuestion.Failed in playAnyway)
        val ownPads = wanted && own.begin(speak = byFirstPress(with), plugs = if (with.emulator.id == "armsx2" && settled(with, true)) Plugs.Multitap else Plugs.InOrder)
        failed = wanted && !ownPads
        if (failed && question(with) != null) return false
        // The game before may have been played with them just now.
        if (!ownPads) own.end()
        val decided = ownPads || sentAlong(with) != null
        // A number on a controller that the emulator may count differently would only mislead.
        if (tell(with, now, system, game, ownPads) || decided) withContext(Dispatchers.Main) { lights.begin() } else withContext(Dispatchers.Main) { lights.end() }
        return true
    }

    /** Whether the files of [with] hold the players of [now]. */
    private suspend fun tell(with: InstalledEmulator, now: PadsState, system: String, game: File?, ownPads: Boolean): Boolean {
        // An emulator whose file can be wrong about the built-in controls is told about those too.
        if (!matters(with, now) && (authority(with) == null || now.forGame.isEmpty())) return false
        try {
            return withContext(Dispatchers.IO) {
                if (with.emulator.id == "retroarch") {
                    val core = EmulatorCatalog.retroArchCore(system, game) ?: return@withContext false
                    val asPressed = byFirstPress(with)
                    if (!retroArch(if (asPressed) emptyList() else if (ownPads) now.forGame.mapIndexed { at, pad -> pad.copy(vendor = OwnPads.Vendor, product = OwnPads.Products[at]) } else now.forGame, core)) return@withContext false
                    kept.edit().putString(key(with), "yes").apply()
                    if (asPressed) return@withContext false
                } else {
                    val authority = authority(with)
                    if (authority == null && with.emulator.id != "flycast") return@withContext false
                    val tree = authority?.let(::opened)
                    // Going through Android's Wireless Debugging takes a moment, so only when someone changed or more is known about a controller.
                    // An emulator that was removed in between has lost its files.
                    val told = now.forGame.joinToString("|") { "${it.descriptor},${it.port},${it.number},${it.byName},${it.movingTriggers}" } + " ${installed(with)?.firstInstallTime}"
                    when {
                        // Nobody changed since the last time. Only the folder is quick enough to look again.
                        tree == null && !ownPads && kept.getString(key(with), null) == told -> {
                            AppLog.info(Tag, "${with.emulator.name}: the same players as last time")
                            return@withContext true
                        }
                        // First, as it can stop the emulator, which would otherwise undo it.
                        bridge.reachable && (ownPads || kept.getString(key(with), null) != told) -> bridge.files(with.packageName) { tell(with, it, now.forGame, now.pads, if (ownPads) own.here() else emptyList()) }
                        tree != null -> tell(with, InTree(DocumentTree(context.contentResolver, tree)), now.forGame, now.pads)
                        else -> return@withContext false
                    }
                    kept.edit().putString(key(with), if (ownPads) "own" else told).apply()
                }
                AppLog.info(Tag, "${with.emulator.name}: " + now.forGame.mapIndexed { at, pad -> "${at + 1} ${pad.name}" }.joinToString())
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn(Tag, "The players could not be set in ${with.emulator.name}", e)
            if (matters(with, now)) say(R.string.pads_tour_failed, with)
            return false
        }
    }

    private fun retroArch(players: List<Pad>, core: String): Boolean {
        val name = RetroArchFolders.of(core) ?: return false
        val file = File(shared(), "RetroArch/config/$name/$name.cfg")
        val before = if (file.isFile) file.readText() else ""
        // The built-in controls alone are Player 1 without being told.
        val after = PlayerFiles.retroArch(before, players.takeIf { it.any { pad -> pad.link != PadLink.BuiltIn } }.orEmpty())
        if (after == before || (after.isEmpty() && !file.exists())) return true
        file.parentFile?.mkdirs()
        file.writeText(after)
        return true
    }

    private suspend fun tell(with: InstalledEmulator, files: EmulatorFiles, players: List<Pad>, all: List<Pad>, ours: List<Pad> = emptyList()) {
        suspend fun change(path: String, how: (String) -> String) {
            val before = files.read(path).orEmpty()
            val after = how(before)
            if (after != before) files.write(path, after)
        }
        val before = kept.getString(chosenKey(with), null)
        val chosen: Chosen = before?.let { runCatching { Json.decodeFromString<Map<String, Map<String, String>>>(it) }.getOrNull() }.orEmpty().toMutableMap()
        when (with.emulator.id) {
            "dolphin" -> {
                change("Config/GCPadNew.ini") { PlayerFiles.dolphin(it, players, chosen = chosen) }
                change("Config/WiimoteNew.ini") { PlayerFiles.dolphin(it, players, "Wiimote", chosen) }
                change("Config/Dolphin.ini") { PlayerFiles.dolphinPorts(it, players.size) }
            }
            "eden" -> change("config/config.ini") { PlayerFiles.eden(it, players, chosen) }
            "flycast" -> {
                players.forEach { pad ->
                    val (own, shared) = PlayerFiles.flycastFiles(pad)
                    val (path, old) = files.read(own)?.let { own to it } ?: files.read(shared)?.let { shared to it } ?: return@forEach
                    val new = PlayerFiles.flycastButtons(old, pad)
                    if (new != old) files.write(path, new)
                    kept.edit().putStringSet(mappedKey(with), kept.getStringSet(mappedKey(with), null).orEmpty() + pad.name).apply()
                }
                change("emu.cfg") {
                    // It would take a file with only these for all of its settings.
                    if (it.isBlank()) throw IOException("It was never started")
                    PlayerFiles.flycast(it, ours.ifEmpty { players }, all + ours)
                }
            }
            "cemu" -> {
                fun file(at: Int) = "controllerProfiles/controller$at.xml"
                val made = kept.getStringSet("cemu", null).orEmpty()
                val mine = made.toMutableSet()
                val there = players.indices.map { files.read(file(it)) }
                there.reversed().forEach { if (it != null) PlayerFiles.cemuChosen(it, chosen) }
                players.forEachIndexed { at, pad ->
                    val after = PlayerFiles.cemu(there[at], at, pad, chosen)
                    if (there[at] == null) mine += "$at"
                    if (after != there[at]) files.write(file(at), after)
                }
                // A player nobody is any more would still count as connected in a game.
                for (at in made.map(String::toInt)) if (at >= players.size) { files.delete(file(at)); mine -= "$at" }
                kept.edit().putStringSet("cemu", mine).apply()
            }
        }
        val after = Json.encodeToString<Map<String, Map<String, String>>>(chosen)
        if (chosen.isNotEmpty() && after != before) kept.edit().putString(chosenKey(with), after).apply()
    }

    private fun chosenKey(with: InstalledEmulator) = "chosen/${with.packageName}"

    private class InTree(private val tree: DocumentTree) : EmulatorFiles {
        private fun folder(path: String) = tree.folder(path.substringBeforeLast('/', ""))
        private fun name(path: String) = path.substringAfterLast('/')
        override suspend fun read(path: String) = tree.read(folder(path), name(path))?.decodeToString()
        override suspend fun write(path: String, text: String) = tree.replace(folder(path), name(path), text.toByteArray())
        override suspend fun delete(path: String) = tree.delete(folder(path), name(path))
    }

    companion object {
        private const val Tag = "Controllers"
        private const val Root = "root"
        /** The players of a game in order, by Android's descriptor of each controller. */
        const val Extra = "controller_players"
        /** Emulators that number the players by who presses a button first. */
        private val ByFirstPress = setOf("armsx2", "xendroid", "m64plus")
        private const val TourWithinMs = 90_000L
        private const val BackWithinMs = 1_000L
        /** Emulators that take the players with the start of a game, and since which version. */
        private val TakesPlayers = mapOf("armsx3" to "1.10.5", "dufolium" to "")

        /**
         * The first RetroArch that can give a player another controller than the one that pressed first. In the ones before, the
         * buttons stay with the first player then while the directional pad moves on, so that neither controller works as a whole.
         */
        private const val RetroArchReserves = "1.22.3"

        /** Whether version [name], such as "v1.10.5-beta", is [since] or newer. */
        internal fun atLeast(name: String, since: String): Boolean {
            fun parts(text: String) = Regex("\\d+(?:\\.\\d+)*").find(text)?.value?.split('.')?.map { it.toIntOrNull() ?: 0 }.orEmpty()
            val now = parts(name); val needed = parts(since)
            for (at in needed.indices) (now.getOrElse(at) { 0 } - needed[at]).let { if (it != 0) return it > 0 }
            return true
        }
    }
}
