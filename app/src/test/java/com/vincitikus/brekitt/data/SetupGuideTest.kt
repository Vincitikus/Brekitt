package com.vincitikus.brekitt.data

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.data.bridge.AdbIdentity
import com.vincitikus.brekitt.data.bridge.GuidePlace
import com.vincitikus.brekitt.data.bridge.GuideState
import com.vincitikus.brekitt.data.bridge.GuideStep
import com.vincitikus.brekitt.data.bridge.SetupGuide
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.settings.SettingsRepository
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
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SetupGuideTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val plain = object : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }
    private val settings = SettingsRepository(ApplicationProvider.getApplicationContext(), scope, plain)

    private val device = object : GuidePlace {
        @Volatile var wifi = true
        @Volatile var developer = false
        @Volatile var switched = false
        @Volatile var refuses = false
        @Volatile var savedBefore = false
        @Volatile var port: (Int) -> Unit = {}
        val tried = CopyOnWriteArrayList<String>()
        override fun onWifi() = wifi
        override fun developerOptions() = developer
        override fun switchedOn() = switched
        override fun watchPairing(onPort: (Int) -> Unit): () -> Unit { port = onPort; return { port = {} } }
        override suspend fun pair(port: Int, code: String): Boolean { tried += "$port/$code"; return code == "482917" }
        override suspend fun giveRights() {
            savedBefore = settings.current.prefs.setupJustDone
            if (refuses) error("no")
        }
        override fun pagesFor(step: GuideStep) = listOf(Intent(step.name))
    }
    private val guide = SetupGuide(device, settings, scope, checkEveryMs = 10)
    private val opened = CopyOnWriteArrayList<String>()
    init { scope.launch(Dispatchers.Unconfined) { guide.pages.collect { opened += it.first().action!! } } }

    private fun until(what: (GuideState?) -> Boolean) = runBlocking { withTimeout(5_000) { guide.state.first(what) } }
    private fun at(step: GuideStep) = until { it?.step == step }

    @After fun end() = scope.cancel()

    @Test fun goesThroughBothLevelsByItself() {
        device.wifi = false
        guide.start()
        at(GuideStep.Wifi)
        device.wifi = true
        at(GuideStep.SecretMenu)
        device.developer = true
        assertFalse(at(GuideStep.Switch)!!.on)
        device.switched = true
        until { it?.step == GuideStep.Switch && it.on }
        device.port(4001)
        at(GuideStep.Code)
        "4829170".forEach(guide::type)
        until { it == null }
        assertEquals(listOf("4001/482917"), device.tried)
        assertTrue("Android may close the app while it gets its rights", device.savedBefore)
        assertTrue(settings.current.prefs.setupJustDone)
        assertEquals("the code is on the page that is open already", listOf("Wifi", "SecretMenu", "Switch"), opened)
    }

    @Test fun skipsTheFirstLevelWhenTheMenuIsThere() {
        device.developer = true
        guide.start()
        assertEquals(GuideStep.Switch, until { it != null }!!.step)
    }

    @Test fun openedAgainItBringsThePageBack() {
        device.developer = true
        guide.start()
        at(GuideStep.Switch)
        runBlocking { withTimeout(5_000) { while (opened.size < 1) kotlinx.coroutines.delay(5) } }
        guide.start()
        runBlocking { withTimeout(5_000) { while (opened.size < 2) kotlinx.coroutines.delay(5) } }
        assertEquals(listOf("Switch", "Switch"), opened)
    }

    @Test fun aWrongCodeGoesBackAndSaysSo() {
        device.developer = true
        guide.start()
        at(GuideStep.Switch)
        device.port(4001)
        at(GuideStep.Code)
        guide.enter("111 111")
        until { it?.again == true }
        device.port(-1)
        assertTrue(at(GuideStep.Switch)!!.again)
        assertEquals("the page is still open", listOf("Switch"), opened)
        device.port(4002)
        assertFalse(at(GuideStep.Code)!!.again)
        guide.enter("482 917")
        until { it == null }
        assertEquals(listOf("4001/111111", "4002/482917"), device.tried)
    }

    @Test fun rightsThatAreRefusedAreNotCalledDone() {
        device.developer = true
        device.refuses = true
        guide.start()
        at(GuideStep.Switch)
        device.port(4001)
        at(GuideStep.Code)
        guide.enter("482917")
        assertTrue(until { it?.step == GuideStep.Switch && it.again }!!.again)
        assertFalse(settings.current.prefs.setupJustDone)
    }

    /** Android knows the app by this key, so it has to stay the same. */
    @Test fun theKeyIsKept() {
        val file = File.createTempFile("key", "").apply { delete() }
        val made = AdbIdentity.of(file, plain)
        made.certificate.verify(made.certificate.publicKey)
        made.certificate.checkValidity()
        val read = AdbIdentity.of(file, plain)
        assertEquals(made.certificate, read.certificate)
        assertEquals(made.key, read.key)
    }
}
