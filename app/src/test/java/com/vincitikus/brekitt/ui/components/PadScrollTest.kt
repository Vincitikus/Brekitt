package com.vincitikus.brekitt.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.data.settings.ControllerStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = android.app.Application::class)
class PadScrollTest {
    @get:Rule val compose = createComposeRule()

    @Before fun rest() = RightStick.onValue(1, 0f)
    @After fun letGo() = RightStick.release()

    /** Pushes the stick to [value] for [millis], then lets it go. */
    private fun push(value: Float, millis: Long = 500) {
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { RightStick.onValue(1, value); Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(millis)
        compose.runOnUiThread { RightStick.onValue(1, 0f); Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(500)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test fun downAndUpScrollAPage() {
        val state = ScrollState(0)
        compose.setContent { Box(Modifier.size(200.dp).padScroll(state)) { Box(Modifier.height(3000.dp)) } }
        push(1f)
        val down = state.value
        assertTrue("moved to $down", down > 200)
        push(-1f, 200)
        assertTrue("moved back to ${state.value}", state.value in 1 until down)
    }

    @Test fun aSmallPushIsSlowerAndTheStickAtRestDoesNothing() {
        val state = ScrollState(0)
        compose.setContent { Box(Modifier.size(200.dp).padScroll(state)) { Box(Modifier.height(9000.dp)) } }
        push(0.1f)
        assertEquals(0, state.value)
        push(0.5f)
        val slow = state.value
        push(1f)
        assertTrue("$slow then ${state.value - slow}", slow > 0 && state.value - slow > slow * 2)
    }

    @Test fun onlyTheTopPopupScrolls() {
        val page = ScrollState(0)
        val popup = ScrollState(0)
        val keys = PadKeys({ ControllerStyle.Nintendo }, { }, { })
        compose.setContent {
            CompositionLocalProvider(LocalPadKeys provides keys) {
                Box(Modifier.size(200.dp).padScroll(page)) { Box(Modifier.height(3000.dp)) }
                PadDialog({ }) { Box(Modifier.size(200.dp).padScroll(popup)) { Box(Modifier.height(3000.dp)) } }
            }
        }
        push(1f)
        assertEquals(0, page.value)
        assertTrue(popup.value > 0)
    }

    @Test fun theListWithTheSelectorScrolls() {
        val left = ScrollState(0)
        val right = ScrollState(0)
        val focus = FocusRequester()
        compose.setContent {
            Box(Modifier.size(200.dp).padScroll(left)) { Box(Modifier.height(3000.dp)) { Box(Modifier.size(20.dp).focusRequester(focus).focusable()) } }
            Box(Modifier.size(200.dp).padScroll(right)) { Box(Modifier.height(3000.dp)) }
        }
        compose.runOnIdle { focus.requestFocus() }
        push(1f)
        assertTrue(left.value > 0)
        assertEquals(0, right.value)
    }

    @Test fun theSelectorComesAlongAndThePageStays() {
        val state = LazyListState()
        val first = FocusRequester()
        var selected = -1
        compose.setContent {
            StickScrolling {
                PadColumn(Modifier.size(300.dp), state) {
                    items(100) { at ->
                        Box(Modifier.fillMaxWidth().height(50.dp).then(if (at == 0) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) selected = at }.focusable()) { Text("$at") }
                    }
                }
            }
        }
        compose.runOnIdle { first.requestFocus() }
        push(1f, 1000)
        val top = state.firstVisibleItemIndex
        assertTrue("top is $top", top > 10)
        assertTrue("selected $selected, top $top", selected in top..top + 6)
    }

    @Test fun theSelectorComesAlongInAColumn() {
        val state = ScrollState(0)
        val first = FocusRequester()
        var selected = -1
        compose.setContent {
            StickScrolling {
                Column(Modifier.size(300.dp).padScroll(state)) {
                    repeat(60) { at ->
                        Box(Modifier.fillMaxWidth().height(50.dp).then(if (at == 0) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) selected = at }.focusable())
                    }
                }
            }
        }
        compose.runOnIdle { first.requestFocus() }
        push(1f, 1000)
        val top = (state.value / compose.density.density / 50).toInt()
        assertTrue("selected $selected, top $top", top > 10 && selected in top..top + 6)
    }

    @Test fun anAxisThatNeverRestsIsATrigger() {
        RightStick.onValue(7, -1f)
        assertEquals(0f, RightStick.push)
    }
}
