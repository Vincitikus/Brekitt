package com.vincitikus.brekitt.ui.console

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Rect
import com.vincitikus.brekitt.R

/**
 * What the games of each console came on: a photo of an empty one, and where on it the label is, for a game's own art.
 * Where the photos come from is in docs/CARTRIDGES.md.
 */
enum class Cartridge(
    @param:DrawableRes val picture: Int,
    /** Width to height of the photo. */
    val aspect: Float,
    /** The label, in parts of the photo's width and height. */
    val label: Rect,
    /** How round the label's corners are, in parts of the photo's width. */
    val corner: Float,
    /** The [consoles] this is for, by their names in the catalog. */
    val disc: Boolean,
    vararg val consoles: String,
) {
    /** NES game pak. */
    Nes(
        R.drawable.cart_nes, 0.8942f, Rect(0.4058f, 0.0054f, 0.8661f, 0.6772f), 0.03f, false,
        "nes",
    ),
    /** Super Famicom cassette, the shape used everywhere but in North America. */
    Snes(
        R.drawable.cart_snes, 1.4247f, Rect(0.0925f, 0.0682f, 0.9256f, 0.4818f), 0.05f, false,
        "snes", "sufami-turbo", "super-acan",
    ),
    /** Nintendo 64 game pak. */
    N64(
        R.drawable.cart_n64, 1.3648f, Rect(0.2448f, 0.0682f, 0.7552f, 0.8518f), 0.07f, false,
        "n64",
    ),
    /** Game Boy game pak. */
    GameBoy(
        R.drawable.cart_gb, 0.8865f, Rect(0.1289f, 0.2747f, 0.8902f, 0.8565f), 0.04f, false,
        "gb", "gbc",
    ),
    /** Channel F videocart. */
    ChannelF(
        R.drawable.cart_channelf, 0.7269f, Rect(0.0939f, 0.1102f, 0.892f, 0.7933f), 0.03f, false,
        "fairchild-channel-f",
    ),
    /** Atari 5200 cartridge. */
    Atari5200(
        R.drawable.cart_atari5200, 0.9596f, Rect(0.1082f, 0.0859f, 0.8638f, 0.7943f), 0.03f, false,
        "atari5200", "atari2600", "atari7800",
    ),
    /** Atari Jaguar cartridge. */
    Jaguar(
        R.drawable.cart_jaguar, 1.1429f, Rect(0.0596f, 0.2906f, 0.9123f, 0.7715f), 0.02f, false,
        "jaguar",
    ),
    /** 3.5 inch disk, for the computers. */
    Floppy(
        R.drawable.cart_floppy, 0.9500f, Rect(0.092f, 0.4165f, 0.9031f, 0.9719f), 0.03f, false,
        "amiga", "atari-st",
    );

    companion object {
        private val byConsole = entries.flatMap { one -> one.consoles.map { it to one } }.toMap()

        /** What the games of [console] came on. Null for arcade boards, phones and games that were only ever downloaded. */
        fun of(console: String): Cartridge? = byConsole[console]
    }
}
