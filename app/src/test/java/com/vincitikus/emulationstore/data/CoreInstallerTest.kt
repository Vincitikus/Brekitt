package com.vincitikus.emulationstore.data

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.emulationstore.data.emulators.CoreInstaller
import com.vincitikus.emulationstore.data.emulators.CoreInstaller.CoreState
import com.vincitikus.emulationstore.data.emuready.EmuReady
import com.vincitikus.emulationstore.data.emuready.GameSettingsFiles
import com.vincitikus.emulationstore.data.emuready.PlayerReport
import com.vincitikus.emulationstore.data.emuready.PlayerSettings
import com.vincitikus.emulationstore.data.emuready.ReadyEmulator
import com.vincitikus.emulationstore.data.emuready.SettingsMemory
import com.vincitikus.emulationstore.data.library.LibraryGame
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CoreInstallerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var data: File
    private fun tree(path: String) = DocumentsContract.buildTreeDocumentUri("$RetroArch.documents", path)

    @Before fun retroArch() {
        data = File(context.cacheDir, "retroarch-test/$RetroArch").apply { parentFile!!.deleteRecursively(); mkdirs() }
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = RetroArch
                applicationInfo = ApplicationInfo().apply { packageName = RetroArch; dataDir = data.path; nativeLibraryDir = "/data/app/$RetroArch/lib/arm" }
            },
        )
        Robolectric.buildContentProvider(PrivateFolder::class.java).create(
            ProviderInfo().apply {
                authority = "$RetroArch.documents"
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            },
        )
    }

    private fun zip(name: String, text: String) = MockResponse.Builder().body(
        Buffer().write(ByteArrayOutputStream().also { ZipOutputStream(it).use { zip -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } }.toByteArray()),
    ).build()

    @Test fun aCoreIsPutWhereRetroArchLoadsItFrom() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(zip("snes9x_libretro_android.so", "the core"))
            server.start()
            val cores = CoreInstaller(context, OkHttpClient(), server.url("/latest").toString())

            assertEquals(CoreState.Unknown, cores.state(RetroArch, "snes9x"))
            assertEquals(data.path, DocumentsContract.getRootId(cores.start(RetroArch)))
            assertTrue(cores.accept(RetroArch, tree(data.path)))
            assertEquals(CoreState.Missing, cores.state(RetroArch, "snes9x"))

            var shown = 0f
            cores.install(RetroArch, "snes9x") { shown = it }
            assertEquals(1f, shown)
            assertEquals("/latest/armeabi-v7a/snes9x_libretro_android.so.zip", server.takeRequest().url.encodedPath)
            assertEquals("the core", File(data, "cores/snes9x_libretro_android.so").readText())
            assertEquals(listOf("snes9x_libretro_android.so"), File(data, "cores").list()!!.toList())
            assertEquals(CoreState.Ready, cores.state(RetroArch, "snes9x"))
        }
    }

    @Test fun aCoreGetsTheFileItCannotStartWithout() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(zip("ecwolf_libretro_android.so", "the core"))
            server.enqueue(MockResponse.Builder().code(500).build())
            server.enqueue(zip("ecwolf.pk3", "the file"))
            server.start()
            val shared = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
            val cores = CoreInstaller(context, OkHttpClient(), server.url("/latest").toString(), server.url("/system").toString()) { shared }
            cores.accept(RetroArch, tree(data.path))
            assertTrue(runCatching { cores.install(RetroArch, "ecwolf") {} }.isFailure)
            assertEquals(CoreState.Missing, cores.state(RetroArch, "ecwolf"))

            // The core itself is there already and is not fetched again.
            cores.install(RetroArch, "ecwolf") {}
            repeat(2) { server.takeRequest() }
            assertEquals("/system/ECWolf.zip", server.takeRequest().url.encodedPath)
            assertEquals("the file", File(shared, "RetroArch/system/ecwolf.pk3").readText())
            assertEquals(CoreState.Ready, cores.state(RetroArch, "ecwolf"))
        }
    }

    @Test fun aDownloadThatFailsLeavesNoCoreBehind() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().code(404).build())
            server.enqueue(zip("something-else.so", "x"))
            server.enqueue(zip("snes9x_libretro_android.so", "a core"))
            server.start()
            val cores = CoreInstaller(context, OkHttpClient(), server.url("/latest").toString())
            cores.accept(RetroArch, tree("${data.path}/cores"))
            repeat(2) { assertTrue(runCatching { cores.install(RetroArch, "snes9x") {} }.isFailure) }
            PrivateFolder.full = true
            assertTrue(runCatching { cores.install(RetroArch, "snes9x") {} }.isFailure)
            PrivateFolder.full = false
            assertTrue(File(data, "cores").list().orEmpty().isEmpty())
            assertEquals(CoreState.Missing, cores.state(RetroArch, "snes9x"))
        }
    }

    @Test fun onlyRetroArchsOwnFolderIsAccepted() {
        val cores = CoreInstaller(context, OkHttpClient())
        assertFalse(cores.accept(RetroArch, tree("/storage/emulated/0/Android/data/$RetroArch")))
        assertFalse(cores.accept(RetroArch, tree("${data.path}/files")))
        assertFalse(cores.accept(RetroArch, DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", data.path)))
        assertTrue(cores.accept(RetroArch, tree("${data.path}/cores")))
    }

    @Test fun dolphinsFileForAGameIsChangedAndTheUsersOwnIsKept() = runBlocking {
        val user = File(context.cacheDir, "dolphin-user").apply { deleteRecursively(); mkdirs() }
        val rom = File(context.cacheDir, "prime.iso").apply { writeBytes("GM8E01".toByteArray() + ByteArray(64)) }
        PrivateFolder.root = user
        Robolectric.buildContentProvider(PrivateFolder::class.java).create(
            ProviderInfo().apply {
                authority = "$Dolphin.user"
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            },
        )
        val settings = PlayerSettings(context, EmuReady(OkHttpClient(), "1"), context.cacheDir, SettingsMemory(File(user, "memory.json")))
        val game = LibraryGame(
            key = "ngc/prime.iso", system = "ngc", systemName = "", title = "Metroid Prime", sortKey = "", fileName = "prime.iso", coverUrl = null, sizeBytes = 0,
            regions = emptyList(), languages = emptyList(), releaseDate = null, isFolder = false, sourceIds = emptyList(), downloadable = false,
        )
        fun report(vararg values: Pair<String, String>) = PlayerReport("r", "", "", true, 1, "", 0, 0, "", GameSettingsFiles.dolphin(values.toMap()))

        assertTrue(settings.needsFolder(ReadyEmulator.Dolphin, Dolphin))
        assertFalse(settings.needsFolder(ReadyEmulator.Ppsspp, Dolphin))
        assertFalse(settings.acceptFolder(Dolphin, DocumentsContract.buildTreeDocumentUri("$Dolphin.user", "root/GameSettings")))
        assertTrue(settings.acceptFolder(Dolphin, DocumentsContract.buildTreeDocumentUri("$Dolphin.user", "root/")))
        assertFalse(settings.needsFolder(ReadyEmulator.Dolphin, Dolphin))

        val file = File(user, "GameSettings/GM8E01.ini").apply { parentFile!!.mkdirs(); writeText("[Core]\nMMU = True\n") }
        settings.use(ReadyEmulator.Dolphin, report("internal_resolution" to "2", "vsync" to "false"), game, rom, Dolphin)
        settings.use(ReadyEmulator.Dolphin, report("internal_resolution" to "3"), game, rom, Dolphin)
        assertEquals("[Core]\nMMU = True\n[Video_Settings]\nInternalResolution = 3\n", file.readText())
        assertEquals("[Core]\nMMU = True\n", File(user, "GameSettings/GM8E01.ini.before").readText())
        settings.undo(ReadyEmulator.Dolphin, game, rom, Dolphin)
        assertEquals("[Core]\nMMU = True\n", file.readText())
        // Without settings of its own, the game has none again.
        file.delete()
        settings.use(ReadyEmulator.Dolphin, report("internal_resolution" to "3"), game, rom, Dolphin)
        assertTrue(file.exists())
        settings.undo(ReadyEmulator.Dolphin, game, rom, Dolphin)
        assertFalse(file.exists())
    }

    /** RetroArch's private folder the way it offers it: the ids are plain paths. */
    class PrivateFolder : DocumentsProvider() {
        override fun onCreate() = true

        /** Dolphin's ids start at "root" instead. */
        private fun file(id: String) = if (id == "root" || id.startsWith("root/")) File(root, id.removePrefix("root")) else File(id)
        private fun id(file: File) = root?.let { if (file.path.startsWith(it.path)) "root" + file.path.removePrefix(it.path) else null } ?: file.path

        private fun row(cursor: MatrixCursor, file: File) {
            cursor.newRow()
                .add(Document.COLUMN_DOCUMENT_ID, id(file))
                .add(Document.COLUMN_DISPLAY_NAME, file.name)
                .add(Document.COLUMN_SIZE, file.length())
                .add(Document.COLUMN_MIME_TYPE, if (file.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream")
        }

        override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(projection ?: emptyArray())
        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor = MatrixCursor(projection ?: emptyArray()).also { row(it, file(documentId)) }
        override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor =
            MatrixCursor(projection ?: emptyArray()).also { cursor -> file(parentDocumentId).listFiles().orEmpty().forEach { row(cursor, it) } }
        override fun isChildDocument(parentDocumentId: String, documentId: String) = documentId.startsWith(parentDocumentId)
        override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
            val made = File(file(parentDocumentId), displayName)
            check(if (mimeType == Document.MIME_TYPE_DIR) made.mkdir() else made.createNewFile())
            return id(made)
        }
        override fun renameDocument(documentId: String, displayName: String): String {
            val to = File(File(documentId).parentFile, displayName)
            check(File(documentId).renameTo(to))
            return to.path
        }
        override fun deleteDocument(documentId: String) { check(file(documentId).delete()) }
        override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
            if (full) throw java.io.FileNotFoundException("No space left")
            return ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))
        }

        companion object {
            var full = false
            var root: File? = null
        }
    }

    private companion object {
        const val RetroArch = "com.retroarch.aarch64"
        const val Dolphin = "org.dolphinemu.dolphinemu"
    }
}
