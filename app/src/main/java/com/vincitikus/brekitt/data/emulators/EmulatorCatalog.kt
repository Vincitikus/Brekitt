package com.vincitikus.brekitt.data.emulators

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.vincitikus.brekitt.data.controllers.EmulatorPlayers
import com.vincitikus.brekitt.data.extras.ExtraFolders
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.systems.GameFiles
import com.vincitikus.brekitt.data.systems.SystemCatalog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * An emulator the app can start a game in.
 *
 * Emulators are started the way they ask other apps to start them. Each of these ways was taken
 * from the emulator's own description of it and still has to be seen working on a device; an
 * emulator without a known way is handed the file like any app that opens files.
 */
class Emulator(
    val id: String,
    val name: String,
    val packages: List<String>,
    val systems: Set<String>,
    /** How it is asked for a game. Null when it has no way to be asked for this one: then it is opened as it is. */
    private val start: (Start) -> Intent?,
) {
    /** What an emulator is started with: its package, the game's file, and the same file as an address other apps may read. */
    class Start(val packageName: String, val file: File, val uri: Uri, val system: String, private val context: Context) {
        /** The file's address for an emulator that also opens the files beside it. */
        fun uriInFolder(): Uri = GameFolderProvider.share(context, packageName, file)

        /**
         * The file's address for an emulator that takes every update and DLC it finds in the
         * folder of the game it is started with. A game without any gets its plain address.
         */
        fun uriWithExtras(): Uri {
            val parent = file.parentFile ?: return uri
            val beside = ExtraFolders.home(file)
            return when {
                ExtraFolders.of(beside).isNotEmpty() -> GameFolderProvider.share(context, packageName, File(beside, file.name))
                // The console's own folder is not a game's: the emulator would open every game in it.
                SystemCatalog.find(parent.name)?.slug != system && ExtraFolders.of(parent).isNotEmpty() -> uriInFolder()
                else -> uri
            }
        }
    }

    fun intent(context: Context, packageName: String, file: File, system: String): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        // The leave given with an intent ends with the screen that got it, and some emulators open the game from their next one.
        runCatching { context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val asked = start(Start(packageName, file, uri, system, context))
            ?: checkNotNull(context.packageManager.getLaunchIntentForPackage(packageName)) { "$name has no screen to open" }
        return asked
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}

/** An emulator that is on this device, under the package it is installed as. */
class InstalledEmulator(val emulator: Emulator, val packageName: String) {
    /**
     * Starts [file] in it. RetroArch with another game still open only closes when it is asked for
     * a new one, so when the app is in front again at once it is asked a second time. [players] are
     * the controllers by their descriptors, the first one Player 1, for an emulator that takes them.
     */
    fun start(context: Context, file: File, system: String, players: Array<String>? = null) {
        val intent = emulator.intent(context, packageName, file, system)
        if (players != null) intent.putExtra(EmulatorPlayers.Extra, players)
        context.startActivity(intent)
        val activity = context as? ComponentActivity ?: return
        if (emulator.id == "retroarch") activity.lifecycleScope.launch {
            delay(ClosesWithinMs)
            if (activity.lifecycle.currentState == Lifecycle.State.RESUMED) runCatching { context.startActivity(intent) }
        }
    }

    companion object {
        /** Coming back sooner than this after a start means that an earlier game was closed. */
        const val ClosesWithinMs = 900L
    }
}

object EmulatorCatalog {
    private fun view(start: Emulator.Start, activity: String? = null, action: String = Intent.ACTION_VIEW): Intent =
        Intent(action).setDataAndType(start.uri, "application/octet-stream").apply {
            if (activity != null) component = ComponentName(start.packageName, activity) else setPackage(start.packageName)
        }

    private fun extra(start: Emulator.Start, activity: String, name: String, action: String = Intent.ACTION_MAIN): Intent =
        Intent(action).setComponent(ComponentName(start.packageName, activity)).putExtra(name, start.uri.toString())
            .apply { clipData = android.content.ClipData.newRawUri(null, start.uri) }

    /** The RetroArch core that plays each console. A core the user has not downloaded in RetroArch makes RetroArch say so. */
    val RetroArchCores = mapOf(
        "nes" to "fceumm", "fds" to "fceumm", "snes" to "snes9x",
        "gb" to "gambatte", "gbc" to "gambatte", "gba" to "mgba", "nds" to "melondsds", "virtualboy" to "mednafen_vb",
        "g-and-w" to "gw", "pokemon-mini" to "pokemini",
        "atari-st" to "hatari", "philips-cd-i" to "same_cdi", "fairchild-channel-f" to "freechaf", "pc-9800-series" to "np2kai", "x68000" to "px68k",
        "psx" to "swanstation", "psp" to "ppsspp",
        "sg1000" to "genesis_plus_gx", "sms" to "genesis_plus_gx", "genesis" to "genesis_plus_gx", "gamegear" to "genesis_plus_gx",
        "segacd" to "genesis_plus_gx", "sega32" to "picodrive", "saturn" to "yabasanshiro", "dc" to "flycast", "naomi" to "flycast", "atomiswave" to "flycast",
        "atari2600" to "stella", "atari5200" to "a5200", "atari7800" to "prosystem", "lynx" to "handy", "jaguar" to "virtualjaguar",
        "tg16" to "mednafen_pce_fast", "turbografx-cd" to "mednafen_pce_fast", "pc-fx" to "mednafen_pcfx",
        "neogeoaes" to "fbneo", "neogeomvs" to "fbneo", "neo-geo-cd" to "neocd", "neo-geo-pocket" to "mednafen_ngp", "neo-geo-pocket-color" to "mednafen_ngp",
        "wonderswan" to "mednafen_wswan", "wonderswan-color" to "mednafen_wswan", "3do" to "opera",
        "colecovision" to "bluemsx", "intellivision" to "freeintv", "vectrex" to "vecx", "odyssey-2" to "o2em", "supervision" to "potator",
        "msx" to "bluemsx", "msx2" to "bluemsx", "acpc" to "cap32", "c64" to "vice_x64", "amiga" to "puae", "zxs" to "fuse",
        "dos" to "dosbox_pure", "scummvm" to "scummvm", "arcade" to "fbneo", "cps1" to "fbneo", "cps2" to "fbneo", "cps3" to "fbneo",
        "sega-pico" to "genesis_plus_gx", "atari-jaguar-cd" to "virtualjaguar", "atari800" to "atari800", "vic-20" to "vice_xvic", "amiga-cd32" to "puae",
        "daphne" to "daphne", "mega-duck-slash-cougar-boy" to "sameduck", "arduboy" to "ardens", "fm-towns" to "geartowns", "appleii" to "applewin",
        "pico" to "retro8", "tic-80" to "tic80", "wasm-4" to "wasm4", "lowresnx" to "lowresnx", "lutro" to "lutro", "vircon32" to "vircon32",
        "gametank" to "gametank", "uzebox" to "uzem", "symbian" to "eka2l1", "ngage" to "eka2l1", "ngage2" to "eka2l1",
        "palm-os" to "mu", "ti-83" to "numero", "amstrad-gx4000" to "cap32", "arcadia-2001" to "amiarcadia", "vc-4000" to "amiarcadia",
        "creativision" to "jollycv", "epoch-cassette-vision" to "pd777", "epoch-super-cassette-vision" to "emuscv", "game-dot-com" to "cubspielecom",
        "hyperscan" to "hyperscanemu", "laseractive" to "geargrafx", "multivision" to "genesis_plus_gx", "nuon" to "nuance",
        "playdia" to "playdiaemu", "pocket-challenge-v2" to "mednafen_wswan", "pocketstation" to "pokket", "segacd32" to "picodrive",
        "sufami-turbo" to "snes9x", "super-acan" to "funacan", "e-reader-slash-card-e-reader" to "mgba", "handheld-electronic-lcd" to "gw",
        "vflash" to "flashem", "videopac-g7400" to "o2em", "vmu" to "vemulator", "bbcmicro" to "b2", "bk" to "bk", "c-plus-4" to "vice_xplus4",
        "c16" to "vice_xplus4", "cpet" to "vice_xpet", "colecoadam" to "gearcoleco", "commander-x16" to "x16emu", "amiga-cd" to "puae",
        "commodore-cdtv" to "puae", "enterprise" to "ep128emu_core", "galaksija" to "galaksija", "mac" to "minivmac", "p2000t" to "m2000",
        "pc-8000" to "quasi88", "pc-8800-series" to "quasi88", "sc3000" to "picodrive", "spectravideo" to "bluemsx", "thomson-mo5" to "theodore",
        "thomson-to" to "theodore", "x1" to "x1", "zx81" to "81", "intel-8086" to "virtualxt", "pc-jr" to "virtualxt",
        "win3x" to "dosbox_pure", "win9x" to "dosbox_pure", "chihiro" to "xemu", "stv" to "mednafen_saturn", "model2" to "mame",
        "model3" to "supermodel", "gaelco" to "mame", "hyper-neo-geo-64" to "mame", "mame-advmame" to "mame", "zinc" to "mame", "dice" to "dice",
        "bennugd" to "bennugd", "rpg-maker" to "easyrpg", "z-machine" to "mojozork", "vgmplay" to "gme", "doom" to "prboom", "doom3" to "boom3",
        "quake" to "tyrquake", "quake2" to "vitaquake2", "quake3" to "vitaquake3", "ecwolf" to "ecwolf", "eduke32" to "eduke32",
        "cavestory" to "nxengine", "reminiscence" to "reminiscence", "openlara" to "openlara", "xrick" to "xrick", "mrboom" to "mrboom",
        "superbroswar" to "superbroswar", "dinothawr" to "dinothawr", "cannonball" to "cannonball", "gong" to "gong",
    )

    /**
     * The core for a game: the console's, except that a laserdisc game comes in two kinds that need
     * different ones, and that the best Saturn core starts nothing without a BIOS. Then the one that can do without plays.
     */
    fun retroArchCore(system: String, file: File?, shared: () -> File = Environment::getExternalStorageDirectory): String? = when {
        system == "daphne" && file?.extension?.lowercase() in setOf("ogv", "dirksimple") -> "dirksimple"
        system == "saturn" && !EmulatorBios.hasSaturnBios(shared()) -> "yabause"
        else -> RetroArchCores[system]
    }

    /** The folder of the unpacked Switch game whose program is [main] ("Game/exefs/main" or "Game/base/exefs/main"), else null. */
    private fun unpackedSwitchGame(main: File): File? {
        val exefs = main.parentFile?.takeIf { main.name == "main" && it.name.equals("exefs", ignoreCase = true) } ?: return null
        val folder = exefs.parentFile ?: return null
        return if (folder.name.equals("base", ignoreCase = true)) folder.parentFile else folder
    }

    /** The folder of the unpacked PS3 disc whose program is [eboot] ("Game/PS3_GAME/USRDIR/EBOOT.BIN"), else null. */
    private fun unpackedPs3Disc(eboot: File): File? =
        eboot.parentFile?.parentFile?.takeIf { eboot.name.equals("EBOOT.BIN", ignoreCase = true) && it.name == "PS3_GAME" }?.parentFile

    private val VitaId = Regex("PCS[A-Z][0-9]{5}")

    /**
     * The title ID (such as PCSE00001) of a Vita game: from the name of its file or folder, from
     * the names inside its zip, or from the start of the package it holds, whose name says nothing.
     */
    private fun vitaTitleId(file: File): String? {
        VitaId.find(file.absolutePath)?.let { return it.value }
        return runCatching {
            when (file.extension.lowercase()) {
                "pkg" -> file.inputStream().use(::vitaPackageId)
                "zip", "vpk" -> java.util.zip.ZipFile(file).use { zip ->
                    zip.entries().asSequence().take(200).firstNotNullOfOrNull { VitaId.find(it.name)?.value }
                        ?: zip.entries().asSequence().take(200).filter { it.name.endsWith(".pkg", ignoreCase = true) }
                            .firstNotNullOfOrNull { zip.getInputStream(it).use(::vitaPackageId) }
                }
                else -> null
            }
        }.getOrNull()
    }

    /** A package begins with a short plain header that holds its content ID, such as "UP0000-PCSE00001_00-...". */
    private fun vitaPackageId(content: java.io.InputStream): String? {
        val header = ByteArray(0x60)
        var read = 0
        while (read < header.size) read += content.read(header, read, header.size - read).takeIf { it > 0 } ?: break
        return VitaId.find(String(header, 0, read, Charsets.ISO_8859_1))?.value
    }

    private val retroArch = Emulator(
        "retroarch", "RetroArch", listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32"), RetroArchCores.keys,
    ) { start ->
        Intent(Intent.ACTION_MAIN).setComponent(ComponentName(start.packageName, "com.retroarch.browser.retroactivity.RetroActivityFuture"))
            .putExtra("ROM", start.file.absolutePath)
            .putExtra("LIBRETRO", "/data/data/${start.packageName}/cores/${retroArchCore(start.system, start.file)}_libretro_android.so")
            .putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/${start.packageName}/files/retroarch.cfg")
            .putExtra("DATADIR", "/data/data/${start.packageName}")
            .putExtra("IME", "com.android.inputmethod.latin/.LatinIME")
    }

    val all: List<Emulator> = listOf(
        retroArch,
        Emulator("armsx2", "ARMSX2", listOf("com.armsx2"), setOf("ps2")) { view(it, "com.armsx2.Main") },
        Emulator("ppsspp", "PPSSPP", listOf("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp"), setOf("psp")) { view(it, "org.ppsspp.ppsspp.PpssppActivity") },
        Emulator("dolphin", "Dolphin", listOf("org.dolphinemu.dolphinemu"), setOf("ngc", "wii", "triforce")) { extra(it, "org.dolphinemu.dolphinemu.ui.main.MainActivity", "AutoStartFile") },
        // Its activities keep the name of the project, not of the package it is installed as.
        Emulator("dufolium", "Dufolium", listOf("io.github.vincitikus.dufolium"), setOf("switch-2")) { start ->
            val activity = "io.github.dufolium.activities.EmulationActivity"
            // An unpacked game is started by the plain path of its folder, never by a file in it.
            unpackedSwitchGame(start.file)?.let {
                Intent(Intent.ACTION_VIEW).setComponent(ComponentName(start.packageName, activity)).putExtra("exefs_path", it.absolutePath)
            } ?: view(start, activity).setDataAndType(start.uriWithExtras(), "application/octet-stream")
        },
        Emulator("eden", "Eden", listOf("dev.eden.eden_emulator", "dev.legacy.eden_emulator"), setOf("switch", "switch-2")) {
            view(it, "org.yuzu.yuzu_emu.activities.EmulationActivity", "android.nfc.action.TECH_DISCOVERED").setDataAndType(it.uriWithExtras(), "application/octet-stream")
        },
        Emulator("melonds", "melonDS", listOf("me.magnum.melonds"), setOf("nds")) { extra(it, "me.magnum.melonds.ui.emulator.EmulatorActivity", "uri") },
        Emulator("m64plus", "M64Plus FZ", listOf("org.mupen64plusae.v3.fzurita.pro", "org.mupen64plusae.v3.fzurita", "org.mupen64plusae.v3.alpha"), setOf("n64")) {
            // Older versions keep only the path of an address they are opened with, which leads nowhere.
            extra(it, "paulscode.android.mupen64plusae.SplashActivity", "paulscode.android.mupen64plusae.ActivityHelper.Keys.ROM_PATH")
        },
        Emulator("flycast", "Flycast", listOf("com.flycast.emulator"), setOf("dc", "naomi", "atomiswave")) {
            // A disc is often a cue or gdi file with its tracks beside it.
            view(it, "com.flycast.emulator.MainActivity").setDataAndType(it.uriInFolder(), "application/octet-stream")
        },
        Emulator("azahar", "Azahar", listOf("io.github.azahar_emu.azahar", "org.azahar_emu.azahar"), setOf("3ds")) { view(it) },
        Emulator("cemu", "Cemu", listOf("info.cemu.cemu"), setOf("wiiu")) {
            // Named, because its filter for files misses every name with a dot before the ending, like "Bros. U.wua".
            view(it, "info.cemu.cemu.emulation.EmulationActivity")
        },
        Emulator("armsx3", "ARMSX3", listOf("com.armsx3", "com.armsx3.play"), setOf("ps3")) {
            // It opens games by their plain path only, and an unpacked disc by its folder.
            Intent(Intent.ACTION_VIEW).setComponent(ComponentName(it.packageName, "com.armsx2.Main"))
                .putExtra("path", (unpackedPs3Disc(it.file) ?: it.file).absolutePath)
        },
        Emulator("vita3k", "Vita3K", listOf("org.vita3k.emulator"), setOf("psvita")) { start ->
            // It plays what is installed inside it, by title ID, and takes no files.
            vitaTitleId(start.file)?.let {
                Intent(Intent.ACTION_MAIN).setComponent(ComponentName(start.packageName, "org.vita3k.emulator.Emulator"))
                    .putExtra("AppStartParameters", arrayOf("-r", it))
            }
        },
        Emulator("j2meloader", "J2ME Loader", listOf("ru.playsoftware.j2meloader"), setOf("j2me")) { view(it).setDataAndType(it.uri, "application/java-archive") },
        // It plays what is in its own folder and takes no games from other apps.
        Emulator("openbor", "OpenBOR", listOf("org.openbor.engine"), setOf("openbor")) { null },
        // Its RetroArch core leaves out the arcade games, which the app itself lists from its own folder.
        Emulator("play", "Play!", listOf("com.virtualapplications.play"), setOf("namco2x6")) { null },
        // It takes no games from other apps.
        Emulator("rpcsx", "RPCSX", listOf("net.rpcsx"), setOf("ps4")) { null },
        Emulator("hakux", "HakuX", listOf("com.rfandango.haku_x"), setOf("xbox")) { view(it, "com.rfandango.haku_x.LauncherActivity") },
        // Xendroid+ is installed as the fork and keeps the names of the original. Both ask for the plain path.
        Emulator("xendroid", "Xendroid", listOf("xendroid.compose", "xendroid.compose.fork"), setOf("xbox360")) {
            Intent("xendroid.intent.action.xendroid").setComponent(ComponentName(it.packageName, "xendroid.compose.EmulatorHostActivity"))
                .putExtra("game_uri", it.file.absolutePath)
        },
        Emulator("yabasanshiro", "Yaba Sanshiro 2", listOf("org.devmiyax.yabasanshioro2.pro", "org.devmiyax.yabasanshioro2"), setOf("saturn")) { view(it) },
        Emulator("scummvm", "ScummVM", listOf("org.scummvm.scummvm"), setOf("scummvm")) { null }, // It takes no games from other apps.
    )

    /**
     * Packages found out on this device, by emulator id: an emulator installed from the Emulators
     * page is known by the package its installer turned out to hold. Kept current by the app.
     */
    @Volatile var learned: Map<String, List<String>> = emptyMap()

    /** Every package the app may ask about, for the manifest's list of apps this one may see. */
    val packages: List<String> get() = all.flatMap { it.packages }

    /** The emulators for [system] that are on this device, standalone ones before RetroArch. */
    fun installed(context: Context, system: String): List<InstalledEmulator> =
        all.filter { system in it.systems }.mapNotNull { emulator ->
            (emulator.packages + learned[emulator.id].orEmpty()).firstOrNull { name -> runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess }?.let { InstalledEmulator(emulator, it) }
        }.sortedBy { it.emulator.id == "retroarch" }

    /**
     * The emulator to get for [system] when none is on this device: its own one first, then
     * RetroArch, except that the ScummVM app takes no games from other apps. Null when the app knows none.
     */
    fun preferred(system: String): Emulator? = all.filter { system in it.systems }.minByOrNull { (it.id == "retroarch") != (system == "scummvm") }

    /** The largest track that the cue sheet [sheet] names and that lies beside it. */
    private fun trackOf(sheet: File): File? = runCatching {
        sheet.readLines().mapNotNull { Regex("^\\s*FILE\\s+\"?(.+?)\"?\\s+\\w+\\s*$", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
            .map { File(sheet.parentFile, it.substringAfterLast('/').substringAfterLast('\\')) }.filter { it.isFile }.maxByOrNull { it.length() }
    }.getOrNull()

    /**
     * The file an emulator is given for a game of [system] on this device: the game's file, or for a game
     * kept as a folder its playlist, its cue sheet, its program, else its largest game file. Never an
     * update or DLC, which can be larger than the game.
     */
    fun playFile(game: File, system: String? = null): File? {
        // ARMSX2 reads a disc itself, but not the sheet that lists its tracks.
        val sheets = system != "ps2"
        if (game.isFile) return if (sheets || !game.extension.equals("cue", ignoreCase = true)) game else trackOf(game) ?: game
        // Unpacked Switch and PS3 games are known by their folders. Looking there first also
        // keeps the thousands of files such a game can hold from being walked.
        (listOf(game) + game.listFiles().orEmpty().filter { it.isDirectory && ExtraFolders.kindOf(it.name) == null }.sortedBy { it.name }).forEach { folder ->
            for (path in listOf("exefs/main", "PS3_GAME/USRDIR/EBOOT.BIN")) File(folder, path).takeIf { it.isFile }?.let { return it }
        }
        val files = game.walkTopDown().maxDepth(3).onEnter { it.parentFile != game || ExtraFolders.kindOf(it.name) == null }.filter { it.isFile }.toList()
        for (ending in listOf("m3u", "cue", "gdi", "xex", "xbe", "rpx", "scummvm", "dirksimple", "ogv", "ldb", "dcb")) if (sheets || ending != "cue") files.filter { it.extension.equals(ending, ignoreCase = true) }.minByOrNull { it.name }?.let { return it }
        files.firstOrNull { it.name.equals("EBOOT.PBP", ignoreCase = true) || it.name.equals("EBOOT.BIN", ignoreCase = true) }?.let { return it }
        val games = files.filter { GameFiles.isGameFile(it.name, system) }
        return games.filter { ExtraKind.of(null, emptyList(), it.name) == null }.ifEmpty { games }.maxByOrNull { it.length() }
    }
}
