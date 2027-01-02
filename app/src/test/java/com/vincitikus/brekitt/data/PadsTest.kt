package com.vincitikus.brekitt.data

import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLink
import com.vincitikus.brekitt.data.controllers.Pads
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PadsTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val plain = object : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }
    private val own = Pad("own", "own", 1, "Odin Controller", PadLink.BuiltIn)
    private fun pad(id: String, name: String) = Pad(id, id, 2, name, PadLink.Bluetooth)
    private var there = listOf(own)
    private val pads = Pads(ApplicationProvider.getApplicationContext(), SettingsRepository(ApplicationProvider.getApplicationContext(), scope, plain), scope) { there }
    private fun connected(vararg now: Pad): List<String> { there = listOf(own) + now; pads.refresh(); return pads.state.value.lineup.forGame }
    private fun later(seconds: Long) = org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds))

    @After fun end() = scope.cancel()

    private val first = pad("a", "Xbox"); private val copy = pad("copy", "Xbox"); private val second = pad("b", "Pro"); private val third = pad("c", "PS5")

    @Test fun aCopyTakesThePlaceOfItsController() {
        connected(first)
        assertEquals(listOf("b"), connected(second))
        later(1)
        assertEquals(listOf("copy", "b"), connected(second, copy))
        assertEquals("it stays that way", listOf("copy", "b"), connected(second, copy))
    }

    /** As measured on a handheld: the copy is there 80 ms after the controller, which goes 10 ms later. */
    @Test fun aCopyThatComesBeforeItsControllerGoes() {
        connected(first)
        assertEquals(listOf("a", "copy"), connected(first, copy))
        assertEquals(listOf("copy"), connected(copy))
        later(10)
        assertEquals(listOf("copy", "b"), connected(second, copy))
    }

    @Test fun twoOfAKindStayApart() {
        connected(second, first)
        later(10)
        assertEquals(listOf("b", "a", "copy"), connected(second, first, copy))
        later(10)
        assertEquals(listOf("b", "copy"), connected(second, copy))
    }

    @Test fun inOneGoToo() {
        connected(first, second)
        assertEquals(listOf("copy", "b", "c"), connected(second, third, copy))
    }

    @Test fun theOthersKeepTheirOrder() {
        connected(first)
        connected(second)
        connected(second, third)
        assertEquals(listOf("copy", "b", "c"), connected(second, third, copy))
    }

    @Test fun whoWasThereBeforeKeepsThePlace() {
        connected(second, first)
        assertEquals(listOf("b"), connected(second))
        assertEquals(listOf("b", "copy"), connected(second, copy))
    }

    @Test fun afterAWhileItIsANewController() {
        connected(first)
        connected(second)
        later(6)
        assertEquals(listOf("b", "copy"), connected(second, copy))
    }
}
