package com.vincitikus.brekitt.ui.onboarding

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.bridge.GuideService
import com.vincitikus.brekitt.data.bridge.GuideState
import com.vincitikus.brekitt.data.bridge.GuideStep
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.padScroll
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.launch
import kotlin.random.Random

private class Allowed(val icon: ImageVector, val title: Int, val text: Int)

private val AllAllowed = listOf(
    Allowed(Icons.Filled.FolderOpen, R.string.guide_games, R.string.guide_games_text),
    Allowed(Icons.Filled.InstallMobile, R.string.guide_emulators, R.string.guide_emulators_text),
    Allowed(Icons.Filled.SportsEsports, R.string.guide_controllers, R.string.guide_controllers_text),
    Allowed(Icons.Filled.Notifications, R.string.guide_notifications, R.string.guide_notifications_text),
)

/**
 * Everything Android has to allow, in two short levels: its settings open beside the app, which says
 * what to do there and goes on by itself. [onOneByOne] is the old way, a question for each.
 */
@Composable
fun GuidedSetup(onContinue: () -> Unit, onOneByOne: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val guide = container.guide
    val state by guide.state.collectAsState()
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(guide) {
        guide.pages.collect { pages -> pages.firstOrNull { openBeside(context, it) } }
    }

    val now = state
    BackHandler(enabled = now != null || onBack != null) { if (now != null) guide.stop() else onBack?.invoke() }
    if (now != null) GuideBeside(now, guide::type, guide::delete) { scope.launch { guide.openPage() } }
    else GuidedSetupPage(
        // Asked again each time the guide ends.
        done = container.bridge.ready,
        onMain = {
            if (container.bridge.ready) {
                scope.launch { container.settings.updatePrefs { it.copy(setupJustDone = false) } }
                onContinue()
            } else {
                GuideService.start(context)
                guide.start()
            }
        },
        onOneByOne = onOneByOne?.let { go ->
            {
                if (Build.VERSION.SDK_INT >= 33) runCatching { notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                go()
            }
        },
    )
}

/** Opens one of Android's pages in the other half of the screen, where the device can do that. */
private fun openBeside(context: Context, page: Intent): Boolean = runCatching {
    context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
}.onFailure { AppLog.warn("Guide", "${page.action} did not open", it) }.isSuccess

/** The first page of setup: one button, and what it takes care of. */
@Composable
internal fun GuidedSetupPage(done: Boolean, onMain: () -> Unit, onOneByOne: (() -> Unit)?) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    if (done) Confetti()
    val main = remember { FocusRequester() }
    LaunchedEffect(done) { runCatching { main.requestFocus() } }
    Column(Modifier.widthIn(max = 860.dp).fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).padScroll(rememberScrollState(), barAt = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.app_logo), null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(str(if (done) R.string.guide_done else R.string.welcome_title), style = MaterialTheme.typography.titleLarge)
                    Text(str(if (done) R.string.guide_done_text else R.string.guide_intro), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(14.dp))
            AllAllowed.chunked(if (LocalConfiguration.current.screenWidthDp < 600) 1 else 2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { AllowedCard(it, done, Modifier.weight(1f)) } }
            }
        }
        GuideButton(str(if (done) R.string.guide_continue else R.string.guide_start), Modifier.padding(top = 8.dp).width(300.dp).focusRequester(main), onClick = onMain)
        if (!done && onOneByOne != null) Text(
            str(R.string.guide_one_by_one), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 6.dp).neonClickable(RoundedCornerShape(50), onClick = onOneByOne).padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun AllowedCard(what: Allowed, done: Boolean, modifier: Modifier) =
    Row(modifier.background(Neon.Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(what.icon, null, tint = Neon.Text, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(str(what.title), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(str(what.text), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
        }
        if (done) Box(Modifier.size(24.dp).background(Neon.Success, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, tint = Neon.Night, modifier = Modifier.size(18.dp))
        }
    }

@Composable
private fun GuideButton(label: String, modifier: Modifier = Modifier, primary: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(modifier.neonClickable(shape, onClick = onClick).background(if (primary) Neon.Accent else Neon.PanelHigh, shape).padding(horizontal = 22.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (primary) Neon.Night else Neon.Text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
    }
}

/** Falls once. */
@Composable
private fun Confetti() {
    var falling by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { falling = true }
    val fallen by animateFloatAsState(if (falling) 1f else 0f, tween(3200, easing = LinearEasing), label = "confetti")
    val colors = listOf(Neon.Accent, Neon.Highlight, Neon.Success, Color(0xFFFF6B8B), Color(0xFF6BB8FF))
    if (fallen < 1f) Canvas(Modifier.fillMaxSize()) {
        val dice = Random(7)
        repeat(90) {
            val x = dice.nextFloat() * size.width
            val start = dice.nextFloat()
            val turn = dice.nextFloat() * 360f
            val at = Offset(x, (fallen * 2.2f - start) * size.height)
            rotate(turn + fallen * 540f, at) { drawRect(colors[it % colors.size], at, Size(7.dp.toPx(), 12.dp.toPx())) }
        }
    }
}

/** What to do in Android's settings, which are in the other half of the screen. */
@Composable
internal fun GuideBeside(state: GuideState, onDigit: (Char) -> Unit, onDelete: () -> Unit, onOpenAgain: () -> Unit) = BoxWithConstraints(
    Modifier.fillMaxSize().border(2.dp, Neon.Accent).padding(horizontal = 16.dp, vertical = 12.dp),
) {
    val low = maxHeight < 330.dp
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        val first = state.step == GuideStep.SecretMenu
        if (state.step != GuideStep.Wifi) {
            Text(str(R.string.guide_level, if (first) 1 else 2), color = Neon.Highlight, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            if (!low) Text(
                str(if (first) R.string.guide_secret_menu else R.string.guide_cheat_code),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (state.again) Text(str(R.string.guide_again), color = Neon.Error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        when (state.step) {
            GuideStep.Wifi -> Steps(onOpenAgain, str(R.string.guide_wifi_text).takeIf { !low }) {
                Icon(Icons.Filled.Wifi, null, tint = Neon.Text, modifier = Modifier.size(56.dp))
                Text(str(R.string.guide_wifi), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
            }
            GuideStep.SecretMenu -> Steps(onOpenAgain, str(R.string.guide_hidden).takeIf { !low }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ToSettings(56)
                    Text("7×", color = Neon.Accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.displayLarge, modifier = Modifier.padding(start = 10.dp))
                }
                Text(str(R.string.guide_build_number), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            GuideStep.Switch -> Steps(onOpenAgain, str(R.string.guide_code_comes).takeIf { !low }) {
                listOf(R.string.guide_switch, R.string.guide_allow, R.string.guide_pair).forEachIndexed { i, text ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Neon.PanelHigh, RoundedCornerShape(14.dp)).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (i == 0) ToSettings(24) else Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Text("${i + 1}", color = Neon.Accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall) }
                        Text(str(text), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
            GuideStep.Code -> CodePad(state.typed, onDigit, onDelete)
            GuideStep.Working -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Says(str(R.string.guide_working)) }
        }
    }
}

/** The instructions in the middle, a word about them, and a way back to Android's page for someone who got lost. */
@Composable
private fun ColumnScope.Steps(onOpenAgain: () -> Unit, says: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth().padScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally, content = content)
    says?.let { Says(it) }
    GuideButton(str(R.string.guide_open_again), Modifier.padding(top = 8.dp), primary = false, onClick = onOpenAgain)
}

/** Points to where Android's settings are. */
@Composable
private fun ToSettings(size: Int) {
    val turn = towardsSettings(LocalContext.current)
    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Neon.Accent, modifier = Modifier.size(size.dp).rotate(turn))
}

/** How far an arrow to the left has to be turned to point at the rest of the screen. */
private fun towardsSettings(context: Context): Float {
    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    if (Build.VERSION.SDK_INT < 30 || activity == null || !activity.isInMultiWindowMode) return 0f
    val mine = activity.windowManager.currentWindowMetrics.bounds
    val all = activity.windowManager.maximumWindowMetrics.bounds
    val sides = listOf(0f to mine.left - all.left, 180f to all.right - mine.right, 90f to mine.top - all.top, 270f to all.bottom - mine.bottom)
    return sides.maxBy { it.second }.first
}

@Composable
private fun ColumnScope.CodePad(typed: String, onDigit: (Char) -> Unit, onDelete: () -> Unit) {
    Text(str(R.string.guide_type), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        typed.padEnd(6).forEach { c ->
            Box(Modifier.size(30.dp, 34.dp).background(if (c == ' ') Neon.PanelHigh else Neon.Accent, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Text("$c", color = Neon.Night, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(Modifier.weight(1f).widthIn(max = 420.dp).heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("123", "456", "789", " 0<").forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { c ->
                    val shape = RoundedCornerShape(10.dp)
                    if (c == ' ') Spacer(Modifier.weight(1f))
                    else Box(
                        Modifier.weight(1f).fillMaxHeight().then(if (c == '1') Modifier.focusRequester(first) else Modifier)
                            .neonClickable(shape) { if (c == '<') onDelete() else onDigit(c) }.background(Neon.PanelHigh, shape),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (c == '<') str(R.string.guide_delete) else "$c", maxLines = 1, style = if (c == '<') MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium) }
                }
            }
        }
    }
}

/** Brekitt's face with a few words. */
@Composable
private fun Says(text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Image(painterResource(R.drawable.app_logo), null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
    Text(
        text, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 10.dp).background(Neon.PanelHigh, RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
