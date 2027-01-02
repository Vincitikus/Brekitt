package com.vincitikus.brekitt.data.controllers

import android.content.Context
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

/** One thing on the screen, as Android's accessibility sees it. */
class Shown(private val element: Element) {
    val label: String get() = element.getAttribute("text").ifBlank { element.getAttribute("content-desc") }.trim()
    val packageName: String get() = element.getAttribute("package")
    val isImageButton: Boolean get() = element.getAttribute("class").endsWith("ImageButton") && element.getAttribute("clickable") == "true"
    val scrolls: Boolean get() = element.getAttribute("scrollable") == "true"
    val checkable: Boolean get() = element.getAttribute("checkable") == "true"
    val checked: Boolean get() = element.getAttribute("checked") == "true"
    private val bounds = Regex("-?\\d+").findAll(element.getAttribute("bounds")).map { it.value.toInt() }.toList().takeIf { it.size == 4 } ?: listOf(0, 0, 0, 0)
    val left get() = bounds[0]
    val top get() = bounds[1]
    val width get() = bounds[2] - left
    val height get() = bounds[3] - top
    val x get() = left + width / 2
    val y get() = top + height / 2
    /** Whether both are in the same place, and [other] is not what it is a part of. */
    fun overlaps(other: Shown): Boolean = left < other.left + other.width && other.left < left + width && top < other.top + other.height && other.top < top + height &&
        generateSequence(element.parentNode) { it.parentNode }.none { it === other.element }
    /** The switch that belongs to this label: the nearest one in the smallest part of the screen that has both. */
    fun switch(): Shown? = generateSequence(element) { it.parentNode as? Element }
        .map { part -> all(part).filter { it.checkable } }.firstOrNull { it.isNotEmpty() }?.minByOrNull { abs(it.y - y) }
        // That of another label, where its own is not on the screen yet.
        ?.takeIf { abs(it.y - y) <= maxOf(height, it.height) * 2 }

    companion object {
        /** Everything of [packageName] in the [xml] of "uiautomator dump". Of several windows only the one in front, which may be a dialog. */
        fun read(xml: String, packageName: String): List<Shown> {
            val from = xml.indexOf('<')
            if (from < 0 || "<node" !in xml) return emptyList()
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.substring(from, xml.lastIndexOf('>') + 1).byteInputStream()).documentElement
            fun theirs(part: Element) = all(part).filter { it.packageName == packageName && it.width > 0 && it.height > 0 }
            val windows = root.getElementsByTagName("window").let { found -> (0 until found.length).map { found.item(it) as Element } }
            if (windows.isEmpty()) return theirs(root)
            return windows.sortedByDescending { it.getAttribute("layer").toIntOrNull() ?: 0 }.map(::theirs).firstOrNull { it.isNotEmpty() }.orEmpty()
        }

        private fun all(part: Element): List<Shown> = buildList {
            if (part.tagName == "node") add(Shown(part))
            val below = part.childNodes
            for (at in 0 until below.length) (below.item(at) as? Element)?.let { addAll(all(it)) }
        }
    }
}

/** What a tour does on one page. The labels are what it can be called in the languages of the emulator. */
sealed interface Stop {
    data class Tap(val labels: Set<String>) : Stop
    /** A choice in a dialog, which is open once nothing is called [behind] any more. */
    data class Choose(val labels: Set<String>, val behind: Set<String>) : Stop
    /** The first choice in the dialog that is called one of [labels]. */
    data class First(val labels: Set<String>, val behind: Set<String>) : Stop
    /** The button with three lines, which often has no name. */
    data class Menu(val labels: Set<String> = emptySet()) : Stop
    data class Switch(val labels: Set<String>, val on: Boolean) : Stop
    /** Something else than a touch, which the next stop waits for. */
    class Do(val what: suspend () -> Unit) : Stop
    /** Nothing but proof that it is there. */
    data class See(val labels: Set<String>) : Stop
}

/** Looks at the screen and touches it. */
interface Hands {
    suspend fun look(): List<Shown>
    suspend fun tap(x: Int, y: Int)
    suspend fun swipe(x: Int, fromY: Int, toY: Int)
}

/**
 * Changes a setting that an emulator keeps to itself, the way a person would: through its own pages. [way] leads there, and
 * pages that are open already are skipped. [then] is done in order, and each has to be found. [undo] puts back what was
 * changed until then where only a part of it would be worse than nothing.
 */
class EmulatorTour(private val way: List<Stop>, private val then: List<Stop>, val undo: EmulatorTour? = null) {
    suspend fun walk(hands: Hands) {
        var at = 0
        var missed = 0
        while (at < way.size) {
            val screen = hands.look()
            val first = then.first { it !is Stop.Do }
            val next = (listOf(first) + way.drop(at).reversed()).firstOrNull { find(it, screen) != null }
            if (next == null) { miss(hands, screen, ++missed, way[at]); continue }
            if (next == first) break
            tap(hands, find(next, screen)!!)
            at = way.indexOf(next) + 1
            missed = 0
        }
        for (stop in then) {
            missed = 0
            if (stop is Stop.Do) { stop.what(); delay(SettleMs); continue }
            while (true) {
                val screen = hands.look()
                val found = find(stop, screen)
                if (found == null) { miss(hands, screen, ++missed, stop); continue }
                when (stop) {
                    is Stop.See -> break
                    is Stop.Switch -> {
                        val switch = found.switch()
                        if (switch == null) { miss(hands, screen, ++missed, stop); continue }
                        if (switch.checked == stop.on) break
                        if (++missed > MostTries) throw IOException("${found.label} does not change")
                        tap(hands, switch)
                    }
                    else -> { tap(hands, found); break }
                }
            }
        }
    }

    private suspend fun tap(hands: Hands, what: Shown) { hands.tap(what.x, what.y); delay(SettleMs) }

    /** It may still be loading, or be further down. */
    private suspend fun miss(hands: Hands, screen: List<Shown>, count: Int, wanted: Stop) {
        if (count > MostTries) throw IOException("Not found: $wanted")
        val pages = screen.filter { it.scrolls && it.height > it.width / 4 }
        val largest = pages.maxByOrNull { it.width.toLong() * it.height }
        // A menu that slid over the page is smaller than it. Their order says nothing, and the page behind doesn't help.
        val page = pages.firstOrNull { largest != null && it !== largest && it.overlaps(largest) } ?: largest
        // Down first. An emulator may also open a page where it was left, so then all the way up.
        if (count > 2 && page != null) {
            val (low, high) = page.top + page.height * 3 / 4 to page.top + page.height / 4
            if (count <= TriesDown) hands.swipe(page.x, low, high) else hands.swipe(page.x, high, low)
        }
        delay(SettleMs)
    }

    private fun find(stop: Stop, screen: List<Shown>): Shown? = when (stop) {
        is Stop.Tap -> screen.named(stop.labels)
        is Stop.Switch -> screen.named(stop.labels)
        is Stop.Choose -> screen.named(stop.labels).takeIf { screen.named(stop.behind) == null }
        is Stop.Do -> null
        is Stop.See -> screen.named(stop.labels)
        is Stop.First -> screen.named(stop.labels)?.takeIf { screen.named(stop.behind) == null }?.let { title ->
            screen.filter { it.label.isNotEmpty() && it.top >= title.top + title.height }.minByOrNull { it.top }
        }
        is Stop.Menu -> screen.named(stop.labels + "☰") ?: screen.filter { it.isImageButton }.minByOrNull { it.top + it.left }
    }

    private fun List<Shown>.named(labels: Set<String>) = firstOrNull { shown -> labels.any { it.equals(shown.label, ignoreCase = true) } }

    companion object {
        private const val SettleMs = 600L
        private const val MostTries = 16
        private const val TriesDown = 8

        /** Emulators with a setting that several players need, and no other way to it. */
        val Needed = setOf("armsx2", "hakux", "m64plus")

        /** The tour through [packageName], or null for an emulator without one. [on] is whether more than two play, and
         * [only] leaves one of the app's own controllers connected. */
        fun of(context: Context, id: String, packageName: String, on: Boolean, only: suspend (Int) -> Unit): EmulatorTour? {
            val theirs = runCatching { context.createPackageContext(packageName, 0) }.getOrNull() ?: return null
            // What the emulator itself calls it in the language of the device, and in English.
            fun named(name: String, english: String) = setOfNotNull(english, runCatching {
                theirs.resources.getString(theirs.resources.getIdentifier(name, "string", packageName))
            }.getOrNull())
            return when (id) {
                "m64plus" -> EmulatorTour(
                    listOf(Stop.Menu(), Stop.Tap(named("menuItem_settings", "Settings")), Stop.Tap(named("categoryInput_title", "Input"))),
                    listOf(Stop.Switch(named("defaultsAutoPlayerMapping_title", "Automatic player mapping"), true)),
                )
                "hakux" -> {
                    val title = named("controllers_title", "Physical controllers")
                    EmulatorTour(
                        listOf(Stop.Tap(named("settings_title", "Settings")), Stop.Tap(title)),
                        // Its list of controllers can't be scrolled, and has no room for all four beside the real ones.
                        (1..4).flatMap { listOf(Stop.Do { only(it) }, Stop.Tap(setOf("Player $it")), Stop.Choose(setOf("${Pads.OwnName} $it"), title)) } + Stop.See(title),
                        // A player who is left with a controller that is not always there can't play at all.
                        EmulatorTour(
                            listOf(Stop.Tap(named("settings_title", "Settings")), Stop.Tap(title), Stop.Tap(setOf("Cancel", context.getString(android.R.string.cancel)))),
                            (1..4).flatMap { listOf(Stop.Tap(setOf("Player $it")), Stop.First(setOf("Player $it"), title)) } + Stop.See(title),
                        ),
                    )
                }
                "armsx2" -> {
                    // It has its own languages, whatever the device is set to.
                    val languages = runCatching {
                        theirs.assets.list("i18n").orEmpty().filter { it.endsWith(".json") }.map { file -> JSONObject(theirs.assets.open("i18n/$file").use { it.readBytes().decodeToString() }) }
                    }.getOrDefault(emptyList())
                    fun words(key: String, english: String) = languages.mapNotNullTo(mutableSetOf(english)) { it.optString(key).ifBlank { null } }
                    EmulatorTour(
                        // Older versions have it only in the settings, under a heading that is folded.
                        listOf(
                            Stop.Menu(words("games.overflow.openNavigation", "Open navigation")), Stop.Tap(words("action.settings", "Settings")),
                            Stop.Tap(words("tab.controls", "Controls")), Stop.Tap(words("pad.section.playerRumble", "Player & Rumble")),
                        ),
                        listOf(Stop.Switch(words("pad.multitap.label", "Multitap (up to 8 players)"), on)),
                    )
                }
                else -> null
            }
        }
    }
}
