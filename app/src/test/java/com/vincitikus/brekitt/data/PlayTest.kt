package com.vincitikus.brekitt.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.emulators.GameFolderProvider
import com.vincitikus.brekitt.data.library.PlayTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlayTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun install(vararg packages: String) = packages.forEach { name ->
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = name })
    }

    @Test fun onlyInstalledEmulatorsAreOfferedAndStandaloneOnesComeFirst() {
        assertTrue(EmulatorCatalog.installed(context, "psx").isEmpty())
        install("com.retroarch.aarch64", "org.ppsspp.ppsspp", "org.dolphinemu.dolphinemu")
        assertEquals(listOf("RetroArch"), EmulatorCatalog.installed(context, "psx").map { it.emulator.name })
        assertEquals(listOf("PPSSPP", "RetroArch"), EmulatorCatalog.installed(context, "psp").map { it.emulator.name })
        assertEquals(listOf("RetroArch"), EmulatorCatalog.installed(context, "snes").map { it.emulator.name })
        assertEquals(listOf("Dolphin"), EmulatorCatalog.installed(context, "ngc").map { it.emulator.name })
        // RetroArch has no Switch core, so it is not offered for a Switch game.
        assertTrue(EmulatorCatalog.installed(context, "switch").isEmpty())
    }

    @Test fun theListedEmulatorComesFirstAndOneKnownOnlyOnceInstalledIsFound() {
        install("io.github.vincitikus.dufolium", "dev.eden.eden_emulator", "com.retroarch.aarch64", "org.mupen64plusae.v3.fzurita")
        assertEquals(listOf("Dufolium", "Eden"), EmulatorCatalog.installed(context, "switch-2").map { it.emulator.name })
        assertEquals(listOf("Eden"), EmulatorCatalog.installed(context, "switch").map { it.emulator.name })
        assertEquals(listOf("M64Plus FZ"), EmulatorCatalog.installed(context, "n64").map { it.emulator.name })
        // A build under another name is known by the package its installer turned out to hold.
        assertTrue(EmulatorCatalog.installed(context, "xbox").isEmpty())
        install("example.hakux")
        EmulatorCatalog.learned = mapOf("hakux" to listOf("example.hakux"))
        try {
            assertEquals(listOf("example.hakux"), EmulatorCatalog.installed(context, "xbox").map { it.packageName })
        } finally {
            EmulatorCatalog.learned = emptyMap()
        }
        // Every console of the list has a RetroArch core or an emulator of its own.
        val covered = EmulatorCatalog.all.flatMap { it.systems }.toSet()
        assertTrue(listOf("ps4", "xbox", "xbox360", "saturn", "scummvm", "atari-st", "philips-cd-i", "fairchild-channel-f", "pc-9800-series", "x68000", "ps2", "wiiu").all { it in covered })
    }

    @Test fun theEmulatorToGetIsTheConsolesOwnBeforeRetroArchAndEveryCoreHasTheNameRetroArchLists() {
        assertEquals("RetroArch", EmulatorCatalog.preferred("psx")!!.name)
        assertEquals("ARMSX2", EmulatorCatalog.preferred("ps2")!!.name)
        assertEquals("M64Plus FZ", EmulatorCatalog.preferred("n64")!!.name)
        assertEquals("RetroArch", EmulatorCatalog.preferred("sega-pico")!!.name)
        // The ScummVM app takes no games from other apps.
        assertEquals("RetroArch", EmulatorCatalog.preferred("scummvm")!!.name)
        listOf("playdate", "win", "ports").forEach { assertNull(EmulatorCatalog.preferred(it)) }
        val names = com.vincitikus.brekitt.data.emulators.RetroArchCoreNames
        assertEquals(emptySet<String>(), EmulatorCatalog.RetroArchCores.values.toSet() - names.keys)
        assertTrue("dirksimple" in names && "yabause" in names)
    }

    @Test fun saturnIsPlayedByTheCoreThatNeedsNoBiosUntilRetroArchHasOne() {
        val shared = File(context.cacheDir, "shared").apply { deleteRecursively() }
        assertEquals("yabause", EmulatorCatalog.retroArchCore("saturn", null) { shared })
        File(shared, "RetroArch/system/sega_101.bin").apply { parentFile!!.mkdirs() }.writeText("bios")
        assertEquals("yabasanshiro", EmulatorCatalog.retroArchCore("saturn", null) { shared })
        assertEquals("snes9x", EmulatorCatalog.retroArchCore("snes", null) { shared })
    }

    @Test fun anAndroidGameIsInstalledOnceThenStartedAndAnUpdateNeedsTheSameMaker() {
        val games = com.vincitikus.brekitt.data.emulators.AndroidGames
        val apk = File(context.cacheDir, "Tower.apk").apply { writeText("apk") }
        assertNull(games.read(context, apk))
        val packages = shadowOf(context.packageManager)
        fun app(version: Int) = PackageInfo().apply { packageName = "example.tower"; versionCode = version }
        packages.setPackageArchiveInfo(apk.path, app(5))
        assertFalse(games.read(context, apk)!!.installed)
        packages.installPackage(app(5))
        games.read(context, apk)!!.let { assertTrue(it.installed && !it.newer && it.sameSigner) }
        packages.setPackageArchiveInfo(apk.path, app(6))
        assertTrue(games.read(context, apk)!!.newer)
        assertFalse(games.sameSigner(setOf("a"), setOf("b")))
        assertTrue(games.sameSigner(setOf("a", "old"), setOf("old")))
        // An app file is a game among Android games only.
        assertTrue(com.vincitikus.brekitt.data.systems.GameFiles.isGameFile("Tower.apk", "android"))
        assertFalse(com.vincitikus.brekitt.data.systems.GameFiles.isGameFile("Tower.apk", "psx"))
    }

    @Test fun aPackageOfPartsKeepsThePartsForThisDevice() {
        val packages = com.vincitikus.brekitt.data.emulators.AndroidPackage
        fun files(vararg names: String) = names.associateWith { if ("config" in it) 1L else 9L }
        val arm = listOf("arm64-v8a", "armeabi-v7a")
        val xapk = files("example.tower.apk", "config.arm64_v8a.apk", "config.armeabi_v7a.apk", "config.x86.apk", "config.en.apk", "config.xhdpi.apk", "manifest.json", "icon.png", "Android/obb/example.tower/main.5.example.tower.obb")
        assertEquals("example.tower.apk", packages.main(xapk))
        assertEquals(listOf("example.tower.apk", "config.arm64_v8a.apk", "config.en.apk", "config.xhdpi.apk"), packages.parts(xapk, arm))
        assertNull(packages.parts(files("base.apk", "split_config.x86.apk"), arm))
        assertEquals(mapOf("Android/obb/example.tower/main.5.example.tower.obb" to "main.5.example.tower.obb"), packages.data(xapk.keys, "example.tower"))
        assertTrue(packages.data(listOf("Android/obb/other/main.1.other.obb", "Android/obb/example.tower/../x.obb"), "example.tower").isEmpty())
        // Google's own tool keeps the parts in a folder, with whole apps for old devices beside them.
        val apks = files("toc.pb", "splits/base-master.apk", "splits/base-master_2.apk", "splits/base-arm64_v8a.apk", "splits/base-en.apk", "standalones/standalone-x86.apk")
        assertEquals(listOf("splits/base-master.apk", "splits/base-arm64_v8a.apk", "splits/base-en.apk"), packages.parts(apks, arm))
        assertFalse(com.vincitikus.brekitt.data.download.Archives.isArchive("Tower.xapk"))
        // One that cannot be opened, such as an encrypted .apkm, is not taken for a game to start.
        assertNull(com.vincitikus.brekitt.data.emulators.AndroidGames.read(context, File(context.cacheDir, "Locked.apkm").apply { writeText("locked") }))
    }

    @Test fun aLaserdiscGameGetsTheCoreForItsKind() {
        install("com.retroarch.aarch64")
        val retroArch = EmulatorCatalog.installed(context, "daphne").single()
        fun core(name: String) = retroArch.emulator.intent(context, retroArch.packageName, File(context.cacheDir, name).apply { writeText("rom") }, "daphne").getStringExtra("LIBRETRO")!!
        assertTrue(core("lair.zip").endsWith("/daphne_libretro_android.so"))
        assertTrue(core("lair.dirksimple").endsWith("/dirksimple_libretro_android.so"))
        assertTrue(listOf("lair.ogv", "lair.dirksimple", "game.hex", "game.arduboy", "game.duck").all(com.vincitikus.brekitt.data.systems.GameFiles::isGameFile))
        // Daphne reads the zip itself, whatever is in it.
        assertFalse(com.vincitikus.brekitt.data.download.UnzipAdvice.advise("daphne", "lair.zip", listOf("a.bin", "b.bin")) { true }.unpack)
        assertEquals("geartowns", com.vincitikus.brekitt.data.emulators.EmulatorBios.retroArchFolder("fm-towns"))
        assertTrue(core("lair.ogv").endsWith("/dirksimple_libretro_android.so"))
    }

    @Test fun emulatorsAreFoundUnderTheNamesTheirGitHubBuildsAreInstalledAs() {
        install("org.mupen64plusae.v3.alpha", "com.armsx2", "com.rfandango.haku_x", "xendroid.compose.fork")
        fun only(system: String) = EmulatorCatalog.installed(context, system).single()
        assertEquals("org.mupen64plusae.v3.alpha", only("n64").packageName)
        val rom = File(context.cacheDir, "Game.z64").apply { writeText("rom") }
        val n64 = only("n64").let { it.emulator.intent(context, it.packageName, rom, "n64") }
        assertNull(n64.data)
        assertTrue(n64.getStringExtra("paulscode.android.mupen64plusae.ActivityHelper.Keys.ROM_PATH")!!.startsWith("content://"))
        assertEquals("com.armsx2", only("ps2").packageName)
        assertEquals("com.rfandango.haku_x", only("xbox").packageName)
        val game = File(context.cacheDir, "Game.iso").apply { writeText("iso") }
        val intent = only("xbox360").let { it.emulator.intent(context, it.packageName, game, "xbox360") }
        assertEquals("xendroid.compose.fork", intent.component!!.packageName)
        assertEquals("xendroid.compose.EmulatorHostActivity", intent.component!!.className)
        assertEquals(game.absolutePath, intent.getStringExtra("game_uri"))
    }

    @Test fun retroArchIsStartedWithTheGameAndItsConsolesCore() {
        install("com.retroarch.aarch64")
        val game = File(context.cacheDir, "Game (USA).sfc").apply { writeText("rom") }
        val found = EmulatorCatalog.installed(context, "snes").single()
        val intent = found.emulator.intent(context, found.packageName, game, "snes")
        assertEquals("com.retroarch.aarch64", intent.component!!.packageName)
        assertEquals("com.retroarch.browser.retroactivity.RetroActivityFuture", intent.component!!.className)
        assertEquals(game.absolutePath, intent.getStringExtra("ROM"))
        assertEquals("/data/data/com.retroarch.aarch64/cores/snes9x_libretro_android.so", intent.getStringExtra("LIBRETRO"))
    }

    @Test fun aStandaloneEmulatorIsHandedTheFileWithLeaveToReadIt() {
        install("org.ppsspp.ppsspp")
        val game = File(context.cacheDir, "Game.iso").apply { writeText("iso") }
        val found = EmulatorCatalog.installed(context, "psp").single()
        val intent = found.emulator.intent(context, found.packageName, game, "psp")
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("content", intent.data!!.scheme)
        assertTrue(intent.data!!.path!!.endsWith("Game.iso"))
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("org.ppsspp.ppsspp.PpssppActivity", intent.component!!.className)
    }

    @Test fun aFolderGameIsStartedFromItsPlaylistOrItsProgram() {
        val dir = File(context.cacheDir, "play").apply { deleteRecursively(); mkdirs() }
        fun make(path: String, size: Int = 1) = File(dir, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }
        make("Discs/Game (Disc 1).cue"); make("Discs/Game (Disc 1).bin", 500); make("Discs/Game (Disc 2).cue"); make("Discs/Game.m3u")
        assertEquals("Game.m3u", EmulatorCatalog.playFile(File(dir, "Discs"))!!.name)
        make("Xbox/default.xex"); make("Xbox/data/big.bin", 900)
        assertEquals("default.xex", EmulatorCatalog.playFile(File(dir, "Xbox"))!!.name)
        make("Switch/small.nsp", 10); make("Switch/base.nsp", 800)
        assertEquals("base.nsp", EmulatorCatalog.playFile(File(dir, "Switch"))!!.name)
        assertNull(EmulatorCatalog.playFile(File(dir, "Empty").apply { mkdirs() }))
        assertEquals("small.nsp", EmulatorCatalog.playFile(File(dir, "Switch/small.nsp"))!!.name)
    }

    @Test fun unpackedSwitch2AndPs3GamesAreStartedByTheirFolder() {
        install("io.github.vincitikus.dufolium", "com.armsx3")
        val dir = File(context.cacheDir, "unpacked").apply { deleteRecursively(); mkdirs() }
        fun make(path: String) = File(dir, path).apply { parentFile!!.mkdirs(); writeText("x") }
        fun start(system: String, name: String): Intent {
            val game = EmulatorCatalog.playFile(File(dir, name))!!
            return EmulatorCatalog.installed(context, system).single().let { it.emulator.intent(context, it.packageName, game, system) }
        }
        make("Racer [0400][v0]/exefs/main"); make("Racer [0400][v0]/romfs/big.bin")
        make("Tennis/base/exefs/main"); make("Tennis/updates/2/exefs/main")
        make("Fighter/PS3_GAME/USRDIR/EBOOT.BIN"); make("Fighter/PS3_DISC.SFB")

        val racer = start("switch-2", "Racer [0400][v0]")
        assertEquals("io.github.dufolium.activities.EmulationActivity", racer.component!!.className)
        assertEquals(File(dir, "Racer [0400][v0]").absolutePath, racer.getStringExtra("exefs_path"))
        assertNull(racer.data)
        assertEquals(File(dir, "Tennis").absolutePath, start("switch-2", "Tennis").getStringExtra("exefs_path"))

        val fighter = start("ps3", "Fighter")
        assertEquals("com.armsx2.Main", fighter.component!!.className)
        assertEquals(File(dir, "Fighter").absolutePath, fighter.getStringExtra("path"))
        val disc = make("Disc.iso")
        assertEquals(disc.absolutePath, start("ps3", "Disc.iso").getStringExtra("path"))
    }

    @Test fun aVitaGameIsStartedByItsTitleIdAndOtherwiseVita3kIsOpened() {
        install("org.vita3k.emulator")
        val main = android.content.ComponentName("org.vita3k.emulator", "org.vita3k.emulator.MainActivity")
        shadowOf(context.packageManager).run {
            addActivityIfNotPresent(main)
            addIntentFilterForActivity(main, android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        fun start(file: File) = EmulatorCatalog.installed(context, "psvita").single().let { it.emulator.intent(context, it.packageName, file, "psvita") }
        val named = File(context.cacheDir, "Game [PCSE00001].vpk").apply { writeText("x") }
        assertEquals(listOf("-r", "PCSE00001"), start(named).getStringArrayExtra("AppStartParameters")!!.toList())
        val packed = File(context.cacheDir, "Packed.zip").apply {
            java.util.zip.ZipOutputStream(outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("app/PCSB00002/eboot.bin")); it.closeEntry() }
        }
        assertEquals("PCSB00002", start(packed).getStringArrayExtra("AppStartParameters")!![1])
        // A package has a name that says nothing and its ID in the header.
        val header = ByteArray(0x30) + "UP0000-PCSE00003_00-GAME000000000000".toByteArray() + ByteArray(100)
        val packages = File(context.cacheDir, "Package.zip").apply {
            java.util.zip.ZipOutputStream(outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("sALXkKgU.pkg")); it.write(header); it.closeEntry() }
        }
        assertEquals("PCSE00003", start(packages).getStringArrayExtra("AppStartParameters")!![1])
        assertEquals("PCSE00003", start(File(context.cacheDir, "Bare.pkg").apply { writeBytes(header) }).getStringArrayExtra("AppStartParameters")!![1])
        val unknown = start(File(context.cacheDir, "Unknown.vpk").apply { writeText("x") })
        assertEquals(main, unknown.component)
        assertNull(unknown.getStringArrayExtra("AppStartParameters"))
    }

    @Test fun aWiiUGameWithADotInItsNameIsHandedToCemusGameScreen() {
        install("info.cemu.cemu")
        val game = File(context.cacheDir, "New Super Mario Bros. U (USA).wua").apply { writeText("x") }
        val intent = EmulatorCatalog.installed(context, "wiiu").single().let { it.emulator.intent(context, it.packageName, game, "wiiu") }
        assertEquals(android.content.ComponentName("info.cemu.cemu", "info.cemu.cemu.emulation.EmulationActivity"), intent.component)
        assertEquals("content", intent.data!!.scheme)
        // Cemu tells the kind of game from the ending of the address.
        assertTrue(intent.dataString!!.endsWith(".wua"))
    }

    @Test fun flycastReachesTheTracksBesideACueSheetAndNothingElse() {
        install("com.flycast.emulator")
        val dir = File(context.cacheDir, "dc").apply { deleteRecursively(); mkdirs() }.canonicalFile
        val cue = File(dir, "Game (USA)/Game (USA).cue").apply { parentFile!!.mkdirs(); writeText("cue") }
        val track = File(dir, "Game (USA)/Track 1.bin").apply { writeText("track") }
        val other = File(dir, "Other.bin").apply { writeText("other") }
        val intent = EmulatorCatalog.installed(context, "dc").first().let { it.emulator.intent(context, it.packageName, cue, "dc") }
        val address = intent.data!!
        assertEquals(context.packageName + ".games", address.authority)
        assertEquals(cue.path, DocumentsContract.getDocumentId(address))
        assertEquals(cue.parent, DocumentsContract.getTreeDocumentId(address))

        val provider = GameFolderProvider()
        val folder = cue.parent!!
        assertEquals(listOf(folder, cue.path), provider.findDocumentPath(folder, cue.path).path)
        assertTrue(provider.isChildDocument(folder, "$folder/Track 1.bin"))
        assertFalse(provider.isChildDocument(folder, other.path))
        assertFalse(provider.isChildDocument(folder, "$folder/../Other.bin"))
        assertEquals(listOf(cue.name, track.name), provider.queryChildDocuments(folder, null, null as String?).use { rows ->
            generateSequence { if (rows.moveToNext()) rows.getString(1) else null }.toList()
        })
        assertThrows(java.io.FileNotFoundException::class.java) { provider.openDocument(cue.path, "rw", null) }
    }

    /** The files Eden mounts for the game at [address]: it lists the folder above the game's ID, one level deep. */
    private fun mounted(address: android.net.Uri): List<String> {
        val provider = GameFolderProvider()
        val tree = DocumentsContract.getTreeDocumentId(address)
        val parent = DocumentsContract.getDocumentId(address).substringBeforeLast('/')
        return provider.queryChildDocuments(parent, null, null as String?).use { rows ->
            generateSequence { if (rows.moveToNext()) Triple(rows.getString(0), rows.getString(1), rows.getString(2)) else null }.toList()
        }.filter { it.third != DocumentsContract.Document.MIME_TYPE_DIR && it.second.endsWith(".nsp") }.map { (id, name, _) ->
            assertTrue(id, provider.isChildDocument(tree, id))
            provider.openDocument(id, "r", null).close()
            name
        }
    }

    @Test fun edenGetsTheUpdatesAndDlcInRommsFolders() {
        install("dev.eden.eden_emulator")
        val dir = File(context.cacheDir, "switch").apply { deleteRecursively(); mkdirs() }.canonicalFile
        fun file(path: String, size: Int = 1) = File(dir, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }
        fun start(game: File) = EmulatorCatalog.installed(context, "switch").first().let { it.emulator.intent(context, it.packageName, game, "switch") }.data!!

        val game = file("Kart/Kart.nsp")
        file("Kart/update/v2/Kart v2.nsp", 50); file("Kart/dlc/Pack.nsp"); file("Kart/dlc/Next.nsp.part"); file("Other.nsp")
        // The update is the larger file, and still not the game.
        assertEquals(game, EmulatorCatalog.playFile(File(dir, "Kart"), "switch"))
        assertEquals(listOf("Kart.nsp", "Pack.nsp", "Kart v2.nsp"), mounted(start(game)))

        // A game of a single file has them in the folder of its name.
        val single = file("Tennis.nsp", 7)
        assertEquals(context.packageName + ".files", start(single).authority)
        file("Tennis/dlc/Racket.nsp")
        val address = start(single)
        assertEquals(listOf("Racket.nsp"), mounted(address))
        GameFolderProvider().openDocument(DocumentsContract.getDocumentId(address), "r", null).use { assertEquals(7, it.statSize) }
        assertThrows(java.io.FileNotFoundException::class.java) { GameFolderProvider().openDocument("$dir/Tennis/Other.nsp", "r", null) }
        // A game without any is started as before.
        assertEquals(context.packageName + ".files", start(File(dir, "Other.nsp")).authority)
    }

    @Test fun playTimeRunsFromStartingAGameUntilTheAppIsLookedAtAgain() {
        val store = File(context.cacheDir, "play-times-test.json").apply { delete() }
        val minute = 60_000L
        val times = PlayTimes(store)
        times.started("snes:game", now = 1_000 * minute)
        times.returned(now = 1_045 * minute)
        times.returned(now = 1_100 * minute)   // looking at the app again later adds nothing
        assertEquals(45 * minute, times.played.value.getValue("snes:game").totalMs)

        // The app was stopped while a game ran: the sitting is closed when it comes back.
        times.started("snes:game", now = 2_000 * minute)
        val later = PlayTimes(store)
        later.returned(now = 2_030 * minute)
        val played = later.played.value.getValue("snes:game")
        assertEquals(75 * minute, played.totalMs)
        assertEquals(2_000 * minute, played.lastPlayedAt)
        assertEquals(2, played.sessions.size)

        // An emulator that closed at once is not a sitting, and a forgotten one is capped.
        later.started("psx:other", now = 3_000 * minute)
        later.returned(now = 3_000 * minute + 5_000)
        assertEquals(0, later.played.value.getValue("psx:other").totalMs)
        later.started("psx:other", now = 4_000 * minute)
        later.returned(now = 9_000 * minute)
        assertEquals(12 * 60 * minute, later.played.value.getValue("psx:other").totalMs)
    }
}
