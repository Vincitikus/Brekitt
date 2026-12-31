package com.vincitikus.brekitt.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.drivers.DriverCatalog
import com.vincitikus.brekitt.data.drivers.DriverEmulator
import com.vincitikus.brekitt.data.drivers.DriverInUse
import com.vincitikus.brekitt.data.drivers.GpuChip
import com.vincitikus.brekitt.data.drivers.GpuDriver
import com.vincitikus.brekitt.data.drivers.NeedsNewerAndroid
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The emulators that can be given a graphics driver, with the one each uses. Picking one lists the drivers for this device. */
@Composable
fun GpuDriversDialog(onDismiss: () -> Unit) {
    val drivers = LocalContainer.current.gpuDrivers
    // The first of the pair says whether the chip was asked yet.
    val asked by produceState<Pair<Boolean, GpuChip?>>(false to null) { value = true to drivers.chip() }
    val emulators = remember { drivers.emulators() }
    var used by remember { mutableStateOf(emptyMap<String, DriverInUse?>()) }
    var picked by remember { mutableStateOf<DriverEmulator?>(null) }
    var allowed by remember { mutableStateOf(false) }
    val chip = asked.second
    val target = picked

    LaunchedEffect(picked, allowed) { used = emulators.associate { it.id to drivers.inUse(it) } }

    when {
        !asked.first -> NeonPopup(str(R.string.drivers_title), onDismiss, text = str(R.string.emulators_checking))
        chip == null -> NeonPopup(str(R.string.drivers_title), onDismiss, text = str(R.string.drivers_unknown_chip))
        !chip.takesDrivers() -> NeonPopup(str(R.string.drivers_title), onDismiss, text = str(R.string.drivers_unsupported, chip.label), maxWidth = 600.dp)
        emulators.isEmpty() -> NeonPopup(str(R.string.drivers_title), onDismiss, text = str(R.string.drivers_no_emulator), maxWidth = 600.dp)
        target == null -> {
            val recommended = str(R.string.drivers_recommended)
            DriverRows(
                str(R.string.drivers_title), chip.label, str(R.string.drivers_choose),
                emulators.map { emulator ->
                    val now = used[emulator.id]
                    val stem = now?.stem
                    DriverRow(
                        emulator.name,
                        when {
                            now == null -> str(R.string.drivers_not_open)
                            stem == null -> str(R.string.drivers_system)
                            else -> drivers.nameOf(stem)
                        },
                        if (stem != null && "$stem.zip" == emulator.recommended) listOf(recommended to false) else emptyList(),
                    )
                },
                onDismiss,
            ) { index -> allowed = !drivers.needsFolder(emulators[index]); picked = emulators[index] }
        }
        !allowed -> DriversFolder(target, { allowed = true }) { picked = null }
        else -> DriverPicker(target, chip) { picked = null }
    }
}

/** The user opens the emulator's folder for the app, once. */
@Composable
private fun DriversFolder(emulator: DriverEmulator, onReady: () -> Unit, onDismiss: () -> Unit) {
    val drivers = LocalContainer.current.gpuDrivers
    var wrong by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null) { if (drivers.acceptFolder(emulator, tree)) onReady() else wrong = true }
    }
    NeonPopup(
        str(R.string.player_settings_folder_title, emulator.name), onDismiss,
        confirm = PopupChoice(PadButton.A, str(R.string.core_allow)) { runCatching { picker.launch(drivers.folderStart(emulator)) }.onFailure { wrong = true } },
        text = str(if (wrong) R.string.player_settings_folder_wrong else R.string.drivers_folder, emulator.name), maxWidth = 600.dp,
    )
}

/** How setting a driver went: a text of the app with what goes into it. */
private class Said(val text: Int, val bad: Boolean, vararg val values: Any)

/** The drivers [emulator] can use on this [chip]. */
@Composable
private fun DriverPicker(emulator: DriverEmulator, chip: GpuChip, onDismiss: () -> Unit) {
    val drivers = LocalContainer.current.gpuDrivers
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<GpuDriver>?>(null) }
    var now by remember { mutableStateOf<DriverInUse?>(null) }
    var kept by remember { mutableStateOf(emptySet<String>()) }
    var busy by remember { mutableStateOf<Pair<GpuDriver?, Float>?>(null) }
    var note by remember { mutableStateOf<Said?>(null) }
    val system = str(R.string.drivers_system)
    val recommended = str(R.string.drivers_recommended)
    val inUse = str(R.string.drivers_in_use)
    val downloaded = str(R.string.drivers_downloaded)

    LaunchedEffect(emulator) {
        now = drivers.inUse(emulator)
        kept = drivers.downloaded()
        list = drivers.list(emulator, chip)
    }

    fun use(driver: GpuDriver?) {
        if (busy != null) return
        busy = driver to 0f
        note = null
        scope.launch {
            note = try {
                drivers.use(emulator, driver) { busy = driver to it }
                Said(R.string.drivers_set, false, emulator.name, driver?.name ?: system)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("Drivers", "${driver?.name ?: "The device's own driver"} could not be set for ${emulator.name}", e)
                if (e is NeedsNewerAndroid) Said(R.string.drivers_too_new, true, DriverCatalog.androidOf(e.api)) else Said(R.string.drivers_failed, true)
            }
            now = drivers.inUse(emulator)
            kept = drivers.downloaded()
            busy = null
        }
    }

    val choices = listOf<GpuDriver?>(null) + list.orEmpty()
    DriverRows(
        str(R.string.drivers_for, emulator.name), if (list == null) str(R.string.emulators_checking) else str(R.string.drivers_made_for, chip.label), str(R.string.drivers_use),
        choices.map { driver ->
            val working = busy?.takeIf { it.first == driver }
            val current = now?.let { it.stem == driver?.file?.removeSuffix(".zip") } == true
            DriverRow(
                driver?.name ?: system,
                if (driver == null) str(R.string.drivers_system_detail)
                else listOfNotNull(str(R.string.drivers_by, driver.author), downloaded.takeIf { driver.file in kept }).joinToString(" · "),
                listOfNotNull(
                    (recommended to false).takeIf { driver != null && driver.file == emulator.recommended },
                    working?.let { "${(it.second * 100).toInt()}%" to false }?.takeIf { driver != null },
                    (inUse to true).takeIf { current && working == null },
                ),
            )
        },
        onDismiss, note?.let { str(it.text, *it.values) to it.bad },
    ) { index -> use(choices[index]) }
}
