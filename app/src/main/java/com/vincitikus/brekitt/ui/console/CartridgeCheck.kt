package com.vincitikus.brekitt.ui.console

/** What a picture that was found as a game's cartridge turns out to show. */
internal enum class Shows {
    /** The cartridge, as far as its outline tells. */
    Cartridge,
    /** Only the sticker on it, which belongs on the console's drawn cartridge. */
    Sticker,
    /** Something else, such as a logo or another console's cartridge. */
    Other,
}

/**
 * Tells by its outline what a picture is. The shapes are those of the real things, which the drawings only come close
 * to, as measured on thousands of pictures of the LaunchBox Games Database. Consoles whose cartridges came in many
 * shapes are not in these lists: an odd one there is nearly always real.
 */
internal object CartridgeCheck {
    /** The width to height that stickers have and cartridges of the same console with full corners don't. */
    private val stickers = mapOf(
        "switch" to 0.80f..0.87f, "switch-2" to 0.80f..0.87f,
        "gba" to 1.86f..2.04f,
        "gb" to 1.07f..1.20f, "gbc" to 1.07f..1.20f,
        "gamegear" to 1.14f..1.26f,
        "nes" to 0.50f..0.62f,
        "n64" to 0.86f..0.93f,
    )
    /** Where all games came on one shape of card, with room for scans with a little around them. */
    private val cards = mapOf("switch" to 0.58f..0.88f, "switch-2" to 0.58f..0.88f, "nds" to 0.82f..1.12f, "3ds" to 0.90f..1.14f, "psvita" to 0.64f..0.86f)
    /** So much of a sticker's picture is filled at least. Around a cartridge's corners and notches more is left. */
    private const val Full = 0.95f
    /** A sticker may be stretched so much to fill the label of the drawing. */
    private const val Stretch = 1.25f

    /** [aspect] is the picture's width to height. [filled], the part of it that is not see-through, is only asked when it matters. */
    fun of(console: String, aspect: Float, filled: () -> Float): Shows = when {
        stickers[console]?.contains(aspect) == true && filled() >= Full -> if (fits(console, aspect)) Shows.Sticker else Shows.Other
        cards[console]?.contains(aspect) == false -> Shows.Other
        else -> Shows.Cartridge
    }

    private fun fits(console: String, aspect: Float): Boolean {
        val drawn = Cartridge.of(console) ?: return false
        val label = drawn.aspect * drawn.label.width / drawn.label.height
        return maxOf(label / aspect, aspect / label) <= Stretch
    }
}
