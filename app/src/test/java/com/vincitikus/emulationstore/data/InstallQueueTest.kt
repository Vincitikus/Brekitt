package com.vincitikus.emulationstore.data

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.emulationstore.data.emulators.AndroidPackage.Outcome
import com.vincitikus.emulationstore.data.settings.SecretCodec
import com.vincitikus.emulationstore.data.settings.SettingsRepository
import com.vincitikus.emulationstore.data.updates.AppInstaller
import com.vincitikus.emulationstore.data.updates.EmulatorPlan
import com.vincitikus.emulationstore.data.updates.InstallPlace
import com.vincitikus.emulationstore.data.updates.InstallQueue
import com.vincitikus.emulationstore.data.updates.InstallQueueState
import com.vincitikus.emulationstore.data.updates.InstallRequest
import com.vincitikus.emulationstore.data.updates.InstallState
import com.vincitikus.emulationstore.data.updates.InstallStep
import com.vincitikus.emulationstore.data.updates.Installable
import com.vincitikus.emulationstore.data.updates.PlannedConsole
import com.vincitikus.emulationstore.data.updates.Release
import com.vincitikus.emulationstore.data.updates.ReleaseFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class InstallQueueTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), scope, object : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    })
    private val here = CopyOnWriteArrayList<String>()
    private val seen = CopyOnWriteArrayList<InstallRequest>()

    /** A device on which the person is played by the test. */
    private inner class Device : InstallPlace {
        val fetched = CopyOnWriteArrayList<String>()
        val answers = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Outcome>>()
        val broken = CopyOnWriteArrayList<String>()
        val several = CopyOnWriteArrayList<String>()
        @Volatile var allowed = true
        @Volatile var awake = false
        override fun isInstalled(app: Installable) = app.id in here
        override fun storeFirst(app: Installable) = app.store != null
        override fun storePages(app: Installable) = listOf(Intent("store").putExtra("id", app.id))
        override fun websitePages(app: Installable) = listOf(Intent("page").putExtra("id", app.id))
        override suspend fun latest(app: Installable) =
            Release("v1", false, (if (app.id in several) listOf("a-one.apk", "b-two.apk") else listOf("app.apk")).map { ReleaseFile(it, "https://example.invalid/$it", 1) })
        override suspend fun fetch(app: Installable, release: Release, file: ReleaseFile): File {
            if (app.id in broken) throw IOException("gone")
            fetched += app.id + "/" + file.name
            return File.createTempFile(app.id, ".apk").apply { writeText(app.id) }
        }
        override fun mayInstall() = allowed
        override fun permissionPages() = listOf(Intent("allow"))
        fun answer(id: String) = answers.getOrPut(id) { CompletableDeferred() }
        override suspend fun install(file: File): Outcome {
            val id = file.readText()
            return answer(id).await().also { if (it == Outcome.Installed) here += id }
        }
        override fun message(problem: Throwable) = problem.message.orEmpty()
        override fun text(id: Int) = "text"
        override fun keepAwake(on: Boolean) { awake = on }
    }

    private val device = Device()
    private val queue = InstallQueue(device, settings, scope, checkEveryMs = 20).also { queue -> scope.launch(Dispatchers.Unconfined) { queue.requests.collect { seen += it } } }

    private fun app(id: String) = AppInstaller.Known.first { it.id == id }
    private fun until(what: (InstallQueueState) -> Boolean): InstallQueueState = runBlocking { withTimeout(5_000) { queue.state.first { it != null && what(it) }!! } }
    private fun at(id: String, step: InstallStep) = until { it.current?.app?.id == id && it.current?.step == step }

    @After fun end() = scope.cancel()

    private fun soon(what: () -> Boolean) = runBlocking { withTimeout(5_000) { while (!what()) kotlinx.coroutines.delay(10) } }

    /** Setup asks for the leave to install on its first page: the app comes back by itself once it is given. */
    @Test fun thePermissionPageClosesOnceItIsAllowed() {
        device.allowed = false
        queue.askToInstall()
        soon { seen.size == 1 }
        assertEquals("allow", (seen[0] as InstallRequest.Open).pages.single().action)
        queue.inFront.value = false
        Thread.sleep(100)
        assertEquals(1, seen.size)
        device.allowed = true
        soon { seen.size == 2 }
        assertEquals(InstallRequest.ComeBack(null), seen[1])
    }

    @Test fun comingBackWithoutAllowingEndsTheWait() {
        device.allowed = false
        queue.askToInstall()
        soon { seen.size == 1 }
        queue.inFront.value = false
        Thread.sleep(100)
        queue.inFront.value = true
        Thread.sleep(100)
        device.allowed = true
        Thread.sleep(100)
        assertEquals(1, seen.size)
    }

    @Test fun eachArrivedEmulatorMovesOnToTheNextWhereverItComesFrom() {
        queue.start(listOf(app("melonds"), app("duckstation"), app("azahar")))
        at("melonds", InstallStep.Confirm)
        assertTrue(device.awake)
        device.answer("melonds").complete(Outcome.Installed)

        // Google Play is a page on top of the app; nothing tells the app how it went there.
        at("duckstation", InstallStep.Store)
        runBlocking { withTimeout(5_000) { while (seen.isEmpty()) kotlinx.coroutines.delay(10) } }
        queue.inFront.value = false
        runBlocking { withTimeout(5_000) { while (seen.isEmpty()) kotlinx.coroutines.delay(10) } }
        val open = seen.last() as InstallRequest.Open
        assertEquals("duckstation", open.pages.single().getStringExtra("id"))
        // The next installer arrives meanwhile.
        runBlocking { withTimeout(5_000) { while ("azahar/app.apk" !in device.fetched) kotlinx.coroutines.delay(10) } }
        here += "duckstation"
        until { it.items[1].step == InstallStep.Installed }
        runBlocking { withTimeout(5_000) { while (seen.last() !is InstallRequest.ComeBack) kotlinx.coroutines.delay(10) } }
        // Android's question for the next one waits until the app is in front again.
        Thread.sleep(150)
        assertFalse(until { true }.items[2].step == InstallStep.Confirm)
        queue.inFront.value = true
        at("azahar", InstallStep.Confirm)
        device.answer("azahar").complete(Outcome.Installed)

        val end = until { it.finished }
        assertEquals(3, end.installed)
        runBlocking { withTimeout(5_000) { settings.settings.first { it.prefs.installQueue.isEmpty() } } }
        assertEquals(1, device.fetched.count { it.startsWith("azahar") })
    }

    @Test fun cancelledAndFailedOnesDoNotStopTheOthersAndCanBeTriedAgain() {
        device.broken += "azahar"
        queue.start(listOf(app("melonds"), app("azahar"), app("cemu")))
        at("melonds", InstallStep.Confirm)
        device.answer("melonds").complete(Outcome.Cancelled)
        at("cemu", InstallStep.Confirm)
        device.answer("cemu").complete(Outcome.Installed)
        val first = until { it.finished }
        assertEquals(listOf(InstallStep.Skipped, InstallStep.Failed, InstallStep.Installed), first.items.map { it.step })
        assertEquals("gone", first.items[1].problem)

        device.broken.clear()
        listOf("melonds", "azahar").forEach { device.answers[it] = CompletableDeferred<Outcome>().apply { complete(Outcome.Installed) } }
        queue.retry()
        assertEquals(3, until { it.finished && it.missing == 0 }.installed)
    }

    @Test fun skippingLeavesTheStoreAndGoesOn() {
        queue.start(listOf(app("duckstation"), app("melonds")))
        at("duckstation", InstallStep.Store)
        queue.skip()
        at("melonds", InstallStep.Confirm)
        assertEquals(InstallStep.Skipped, until { true }.items[0].step)
    }

    @Test fun theWebsiteIsTheWayOutWhenTheStoreDoesNotWork() {
        queue.start(listOf(app("ppsspp")))
        assertTrue(at("ppsspp", InstallStep.Store).current!!.hasBackup)
        queue.useWebsite()
        at("ppsspp", InstallStep.Confirm)
        // Android's answer is lost, but the app is there.
        here += "ppsspp"
        assertEquals(1, until { it.finished }.installed)
    }

    @Test fun androidsLeaveIsWaitedForAndSurvivesAClosedApp() {
        device.allowed = false
        queue.start(listOf(app("melonds"), app("azahar")))
        at("melonds", InstallStep.Allow)
        runBlocking { withTimeout(5_000) { settings.settings.first { it.prefs.installQueue == listOf("melonds", "azahar") } } }
        queue.openAgain()
        assertEquals("allow", (seen.last() as InstallRequest.Open).pages.single().action)
        device.allowed = true
        at("melonds", InstallStep.Confirm)
    }

    @Test fun aReleaseWithSeveralInstallersAsksWhichOne() {
        device.several += "melonds"
        queue.start(listOf(app("melonds")))
        val choices = at("melonds", InstallStep.Choose).current!!.choices
        queue.pick(choices.first { it.name == "b-two.apk" })
        at("melonds", InstallStep.Confirm)
        assertEquals(listOf("melonds/b-two.apk"), device.fetched.toList())
    }

    @Test fun whatIsAlreadyHereIsNotInstalledAgain() {
        here += "melonds"
        queue.start(listOf(app("melonds")))
        assertEquals(1, until { it.finished }.installed)
        assertTrue(device.fetched.isEmpty())
    }

    @Test fun theConsolesDecideWhatIsTicked() {
        val consoles = listOf("nds", "n64", "snes", "psx", "wii", "ngc", "windows").map { PlannedConsole(it, it) }
        val states = (listOf(AppInstaller.Self) + AppInstaller.Known).map { InstallState(it, installed = if (it.id == "dolphin") "1.0" else null) }
        val plan = EmulatorPlan.of(consoles, states) { it.slug == "wii" || it.slug == "ngc" }
        assertEquals(setOf("melonds", "m64plus", "retroarch", "duckstation"), plan.filter { it.recommended }.map { it.state.app.id }.toSet())
        assertEquals(listOf("ngc", "wii"), plan.first { it.state.app.id == "dolphin" }.consoles.map { it.slug }.sorted())
        assertTrue(plan.none { it.state.app.id == AppInstaller.Self.id })
        assertTrue("those for the consoles come first", plan.dropWhile { it.consoles.isNotEmpty() }.all { it.consoles.isEmpty() })
        // Each of the others can be ticked too.
        assertEquals(AppInstaller.Known.size, plan.size)
    }
}
