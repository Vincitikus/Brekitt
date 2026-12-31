package com.vincitikus.brekitt.ui

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.ui.theme.BrekittTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Going back quickly must never close the first page too: nothing would be left to draw but the dark background. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w832dp-h420dp-xhdpi", application = android.app.Application::class)
class BackNavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var nav: NavHostController
    private lateinit var back: OnBackPressedDispatcher

    private object PlainText : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    @Before fun open() {
        val container = AppContainer(ApplicationProvider.getApplicationContext(), PlainText)
        runBlocking { container.settings.updatePrefs { it.copy(onboarded = true) } }
        compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
                    nav = rememberNavController()
                    AppNavHost(nav)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun go(route: Any) {
        compose.runOnUiThread { nav.navigate(route) }
        compose.waitForIdle()
    }

    /** Two taps on the same spot of the glass, the second while the page is still fading out. */
    private fun tapArrowTwice() {
        val bounds = compose.onNodeWithContentDescription("Back").getBoundsInRoot()
        val spot = with(compose.density) { Offset((bounds.left + bounds.right).toPx() / 2, (bounds.top + bounds.bottom).toPx() / 2) }
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { click(spot) }
        compose.mainClock.advanceTimeBy(150)
        compose.onRoot().performTouchInput { click(spot) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    private fun assertHome() {
        assertTrue("The stack is empty or elsewhere: ${nav.currentBackStackEntry?.destination}", nav.currentBackStackEntry?.destination?.hasRoute<HomeRoute>() == true)
        assertTrue("Nobody asks before Back closes the app", back.hasEnabledCallbacks())
    }

    @Test fun twoTapsOnAGameOpenedFromHome() { go(DetailRoute("snes/none.sfc")); tapArrowTwice(); assertHome() }

    @Test fun twoTapsOnAConsole() { go(LibraryRoute(system = "snes")); tapArrowTwice(); assertHome() }

    @Test fun twoTapsCloseOnlyOnePage() {
        go(LibraryRoute(system = "snes")); go(DetailRoute("snes/none.sfc"))
        tapArrowTwice()
        assertEquals(true, nav.currentBackStackEntry?.destination?.hasRoute<LibraryRoute>())
        tapArrowTwice()
        assertHome()
    }

    /** B and Android's own Back, twice before the screen is drawn again. */
    @Test fun twoBackPressesAtOnce() {
        go(DetailRoute("snes/none.sfc"))
        compose.runOnUiThread { back.onBackPressed(); back.onBackPressed() }
        compose.waitForIdle()
        assertHome()
    }

    @Test fun arrowThenBackButton() {
        go(DetailRoute("snes/none.sfc"))
        val arrow = compose.onNodeWithContentDescription("Back")
        compose.mainClock.autoAdvance = false
        arrow.performTouchInput { click() }
        compose.runOnUiThread { back.onBackPressed() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertHome()
    }
}
