package com.vincitikus.emulationstore.data.emuready

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Turns what a player reported into the settings an emulator keeps for one game. A value that is not known here is left out. */
object GameSettingsFiles {
    /** Changes to a settings file: section, then key and value. */
    private class Changes {
        val sections = LinkedHashMap<String, LinkedHashMap<String, String>>()
        fun put(section: String, key: String, value: Any?) {
            val text = when (value) { null -> return; true -> "True"; false -> "False"; else -> value.toString() }
            sections.getOrPut(section) { LinkedHashMap() }[key] = text
        }
    }

    private class Reported(values: List<PlayerValue>) {
        private val byName = values.associate { it.name to it.value }
        fun text(name: String): String? = byName[name]
        fun yes(name: String): Boolean? = byName[name]?.toBooleanStrictOrNull()

        /** A slider's value. A slider that was never set can report any number, so only [allowed] ones count. */
        fun number(name: String, allowed: IntRange): Int? = byName[name]?.toDoubleOrNull()?.takeIf { it % 1.0 == 0.0 }?.toInt()?.takeIf { it in allowed }

        /** The place of the value among [options], counted from [first]. */
        fun pick(name: String, vararg options: String, first: Int = 0): Int? = options.indexOf(byName[name]).takeIf { it >= 0 }?.plus(first)
    }

    /** Dolphin's file for one game. */
    fun dolphin(values: List<PlayerValue>): Map<String, Map<String, String>> = Changes().apply {
        val said = Reported(values)
        put("Core", "GFXBackend", when (said.text("graphics_backend")) { "Vulkan" -> "Vulkan"; "OpenGL", "OpenGL ES (Android)" -> "OGL"; else -> null })
        put("Core", "CPUThread", said.yes("enable_dual_core"))
        put("Core", "DSPHLE", when (said.text("dsp_emulator")?.take(3)) { "HLE" -> true; "LLE" -> false; else -> null })
        put("Video_Hardware", "VSync", said.yes("vsync"))
        put("Video_Settings", "InternalResolution", said.number("internal_resolution", 1..8))
        put("Video_Settings", "ShaderCompilationMode", said.pick("shader_compilation", "Specialized (Default)", "Exclusive Ubershaders", "Hybrid Ubershaders", "Skip Drawing"))
        val smoothing = said.text("anti_aliasing").orEmpty()
        if (smoothing == "Off" || Regex("[248]x (MS|SS)AA").matches(smoothing)) {
            put("Video_Settings", "MSAA", if (smoothing == "Off") 1 else smoothing.take(1))
            put("Video_Settings", "SSAA", smoothing.endsWith("SSAA"))
        }
        // 1 is what the form starts with, so it says nothing.
        put("Video_Enhancements", "MaxAnisotropy", said.pick("anisotropic_filtering", "2", "4", "8", "16", first = 1))
        put("Video_Hacks", "EFBAccessEnable", said.yes("skip_efb_access")?.not())
        put("Video_Hacks", "EFBEmulateFormatChanges", said.yes("ignore_format_changes")?.not())
    }.sections

    /** PPSSPP's file for one game. Its graphics driver and threads are the same for all games, so they are not in it. */
    fun ppsspp(values: List<PlayerValue>): Map<String, Map<String, String>> = Changes().apply {
        val said = Reported(values)
        put("Graphics", "InternalResolution", said.number("rendering_resolution", 1..10))
        put("Graphics", "SoftwareRenderer", said.yes("software_rendering"))
        put("Graphics", "MultiSampleLevel", said.pick("msaa", "Off", "2x MSAA", "4x MSAA", "8x MSAA"))
        put("Graphics", "VerticalSync", said.yes("vsync"))
        put("Graphics", "FrameSkip", said.number("frame_skipping", 0..4))
        put("Graphics", "TextureFiltering", said.pick("texture_filtering", "Auto (Default)", "Nearest", "Linear", "Auto Max Quality", first = 1))
        put("Graphics", "AnisotropyLevel", said.pick("anisotropic_filtering", "2", "4", "8", "16", first = 1))
        // How much a texture is enlarged is not reported, only whether it is.
        put("Graphics", "TexScalingLevel", if (said.text("texture_scaling") == "Off") 1 else null)
    }.sections

    /** A file for "Import settings" on a game's Info page in ARMSX2. */
    fun armsx2(values: List<PlayerValue>): JsonObject = buildJsonObject {
        val said = Reported(values)
        fun number(key: String, value: Int?) { if (value != null) put(key, value) }
        fun yes(key: String, name: String) { said.yes(name)?.let { put(key, it) } }
        said.text("renderer")?.lowercase()?.takeIf { it in setOf("auto", "opengl", "vulkan", "software") }?.let { put("renderer", it) }
        said.text("upscale")?.toDoubleOrNull()?.takeIf { it in 0.25..5.0 }?.let { put("upscaleFloat", it) }
        number("aspectRatio", said.pick("aspect_ratio", "Stretch", "Auto 4:3/3:2", "4:3", "16:9", "10:7"))
        number("textureFiltering", said.pick("texture_filtering", "Nearest", "Forced", "PS2 (default)"))
        number("deinterlaceMode", said.pick("interlace_mode", "Automatic", "Off", "Weave TFF", "Weave BFF", "Bob TFF", "Bob BFF", "Blend TFF", "Blend BFF", "Adaptive TFF", "Adaptive BFF"))
        number("texturePreloading", said.pick("texture_preloading", "Off", "Partial", "Full"))
        number("accurateBlendingUnit", said.pick("blending_accuracy", "Minimum", "Basic", "Medium", "High", "Full", "Maximum"))
        number("triFilter", said.pick("trilinear_filtering", "Automatic", "Off", "PS2", "Forced", first = -1))
        number("dithering", said.pick("dithering", "Off", "Scaled", "Unscaled (Default)", "Force 32-bit"))
        number("displayBilinear", said.pick("bilinear_upscaling", "Off", "Bilinear (Smooth)", "Bilinear (Sharp)"))
        number("casMode", said.pick("cas_mode", "None (Default)", "Sharpen Only (Internal)", "Sharpen and Resize (Display)"))
        number("autoFlush", said.pick("auto_flush_hardware", "Disabled", "Sprites Only", "Enabled"))
        number("eeCycleRate", said.pick("ee_cycle_rate", "50% (-3)", "60% (-2)", "75% (-1)", "100% (0)", "130% (1)", "180% (2)", "300% (3)", first = -3))
        number("eeCycleSkip", said.pick("ee_cycle_skip", "Normal (0)", "Mild Underclock (1)", "Moderate Underclock (2)", "Maximum Underclock (3)"))
        yes("fxaa", "fxaa")
        yes("integerScaling", "integer_upscaling")
        yes("screenOffsets", "screen_offsets")
        yes("showOverscan", "show_overscan")
        yes("antiBlur", "anti_blur")
        yes("hwMipmap", "hardware_mipmapping")
        yes("autoFlushSw", "auto_flush_software")
        yes("enableFastBoot", "fast_boot")
        yes("waitLoop", "wait_loop_detection")
        yes("intcStat", "intc_spin_detection")
        yes("vuFlagHack", "m_vu_flag_hack")
        yes("vu1Instant", "instant_vu_1")
        yes("fastCDVD", "fast_cdvd")
    }

    /** [text], a settings file, with [changes] made. Everything else in it stays as it is. */
    fun merge(text: String, changes: Map<String, Map<String, String>>): String {
        val lines = text.removePrefix("\uFEFF").lines().dropLastWhile { it.isBlank() }.toMutableList()
        fun title(line: String) = line.trim().takeIf { it.startsWith("[") && it.endsWith("]") }?.drop(1)?.dropLast(1)
        for ((section, values) in changes) {
            var start = lines.indexOfFirst { title(it).equals(section, ignoreCase = true) }
            if (start < 0) {
                start = lines.size
                lines += "[$section]"
            }
            for ((key, value) in values) {
                val end = (start + 1 until lines.size).firstOrNull { title(lines[it]) != null } ?: lines.size
                val old = (start + 1 until end).firstOrNull { '=' in lines[it] && lines[it].substringBefore('=').trim().equals(key, ignoreCase = true) }
                if (old != null) lines[old] = "$key = $value"
                else lines.add((start until end).last { lines[it].isNotBlank() } + 1, "$key = $value")
            }
        }
        return lines.joinToString("\n", postfix = "\n")
    }
}
