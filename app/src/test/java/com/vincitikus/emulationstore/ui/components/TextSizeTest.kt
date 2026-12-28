package com.vincitikus.emulationstore.ui.components

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.vincitikus.emulationstore.data.settings.ControllerStyle
import com.vincitikus.emulationstore.ui.theme.EmulationStoreTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Text Size setting also reaches text whose size is not one of the theme's styles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = android.app.Application::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class TextSizeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theConfirmAndBackLegendFollowsTheTextSize() {
        var percent by mutableIntStateOf(100)
        compose.setContent { EmulationStoreTheme(percent) { ConfirmBackLegend(ControllerStyle.Xbox) } }
        val label = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().getString(com.vincitikus.emulationstore.R.string.controller_confirms)
        fun width() = compose.onNodeWithText(label).getUnclippedBoundsInRoot().width
        val normal = width()
        percent = 130
        compose.waitForIdle()
        assertTrue("$normal, then ${width()}", width() > normal * 1.2f)
    }
}
