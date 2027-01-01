package com.vincitikus.brekitt.data.drivers

import com.vincitikus.brekitt.data.emulators.DocumentTree
import com.vincitikus.brekitt.data.emuready.GameSettingsFiles
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Thrown for a driver that needs a newer Android than the device has. */
class NeedsNewerAndroid(val api: Int) : IOException("The driver needs API level $api")

/**
 * How an emulator is given a driver. Both kinds read the driver's address from their settings file
 * when they start, and use the device's own driver when it is empty. Only that setting and the
 * driver's files are ever touched; saves are in the same folder.
 */
enum class DriverPlace(val suffix: String) {
    /** Eden and Dufolium keep the zip as it is and unpack it when a game starts. */
    Zip(".user") {
        override val settings = "config" to "config.ini"
        override fun put(tree: DocumentTree, file: String, zip: File): String {
            tree.write(tree.folder("gpu_drivers"), file, zip.length()) { zip.inputStream() }
            return "gpu_drivers/$file"
        }

        override fun read(text: String): String {
            var section = ""
            val values = HashMap<String, String>()
            text.lineSequence().map { it.trim() }.forEach { line ->
                if (line.startsWith("[")) section = line.trim('[', ']')
                else if (section == "GpuDriver" && '=' in line) values[line.substringBefore('=').trim()] = line.substringAfter('=').trim().trim('"')
            }
            // Without a word that it is not the default, the emulator ignores the value.
            return if (values["driver_path\\default"] == "false") values["driver_path"].orEmpty() else ""
        }

        override fun change(text: String, path: String) =
            GameSettingsFiles.merge(text, linkedMapOf("GpuDriver" to linkedMapOf("driver_path\\default" to path.isEmpty().toString(), "driver_path" to path)), "=")
    },

    /** Cemu wants the driver unpacked, in a folder of its own. */
    Folder(".provider") {
        override val settings = "" to "settings.xml"
        override fun put(tree: DocumentTree, file: String, zip: File): String {
            val path = "customDrivers/" + file.removeSuffix(".zip")
            val folder = tree.folder(path)
            ZipFile(zip).use { packed ->
                packed.entries().asSequence().filter { !it.isDirectory && '/' !in it.name && '\\' !in it.name }.forEach { entry -> tree.write(folder, entry.name, entry.size) { packed.getInputStream(entry) } }
            }
            return path
        }

        private val element = Regex("<custom_driver_path\\s*/>|<custom_driver_path>(.*?)</custom_driver_path>", RegexOption.DOT_MATCHES_ALL)

        override fun read(text: String): String =
            element.find(text)?.groupValues?.get(1).orEmpty().trim().replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

        override fun change(text: String, path: String): String {
            val line = "<custom_driver_path>" + path.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</custom_driver_path>"
            return when {
                text.isBlank() -> "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<content>\n    $line\n</content>\n"
                element.containsMatchIn(text) -> element.replaceFirst(text, Regex.escapeReplacement(line))
                "</content>" in text -> text.substringBeforeLast("</content>") + "    $line\n</content>" + text.substringAfterLast("</content>")
                else -> throw IOException("The emulator's settings could not be understood")
            }
        }
    };

    /** The folder and the name of the emulator's settings file. */
    abstract val settings: Pair<String, String>

    /** Puts [zip] into the emulator's folder [tree] and returns where the driver is in it. */
    abstract fun put(tree: DocumentTree, file: String, zip: File): String

    /** The driver's address in the settings [text]; "" for the device's own driver. */
    abstract fun read(text: String): String

    /** The settings [text] with the driver at [path]. */
    abstract fun change(text: String, path: String): String

    companion object {
        /** Makes sure that [zip] holds a driver that runs on Android [api]. Throws when not. */
        fun check(zip: File, api: Int) = ZipFile(zip).use { packed ->
            val about = packed.getEntry("meta.json") ?: throw IOException("The driver has no meta.json")
            val meta = Json.parseToJsonElement(packed.getInputStream(about).use { it.readBytes().decodeToString() }).jsonObject
            val library = meta["libraryName"]?.jsonPrimitive?.content.orEmpty()
            if (library.isEmpty() || packed.getEntry(library) == null) throw IOException("The driver's library is not in its zip")
            val needed = meta["minApi"]?.jsonPrimitive?.intOrNull ?: 0
            if (needed > api) throw NeedsNewerAndroid(needed)
        }
    }
}
