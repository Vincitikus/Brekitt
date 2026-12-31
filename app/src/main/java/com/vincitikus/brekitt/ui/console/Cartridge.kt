package com.vincitikus.brekitt.ui.console

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Rect
import com.vincitikus.brekitt.R

/**
 * What the games of each console came on: a photo of a real one, and where on it the label is, for a game's own art.
 * A console only has the picture of its own kind, never of one that merely looks alike.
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
    /** Discs are printed on, around a hole of this radius, in parts of the label's width. 0 for everything else, which has a label. */
    val hole: Float,
    /** The [consoles] this is for, by their names in the catalog. */
    vararg val consoles: String,
) {
    /** NES game pak. */
    Nes(
        R.drawable.cart_nes, 0.8942f, Rect(0.4058f, 0.0054f, 0.8661f, 0.6772f), 0.03f, 0f,
        "nes",
    ),
    /** Famicom disk card. */
    FamicomDisk(
        R.drawable.cart_fds, 0.8519f, Rect(0.1583f, 0.6277f, 0.8583f, 0.8564f), 0.02f, 0f,
        "fds",
    ),
    /** Super Famicom cassette, the shape used everywhere but in North America. */
    Snes(
        R.drawable.cart_snes, 1.4247f, Rect(0.0925f, 0.0682f, 0.9256f, 0.4818f), 0.05f, 0f,
        "snes",
    ),
    /** Nintendo 64 game pak. */
    N64(
        R.drawable.cart_n64, 1.4404f, Rect(0.2306f, 0.0488f, 0.6984f, 0.8302f), 0.04f, 0f,
        "n64",
    ),
    /** Game Boy game pak. */
    GameBoy(
        R.drawable.cart_gb, 0.8865f, Rect(0.1289f, 0.2747f, 0.8902f, 0.8565f), 0.04f, 0f,
        "gb",
    ),
    /** Game Boy Color game pak. */
    GameBoyColor(
        R.drawable.cart_gbc, 0.8731f, Rect(0.1274f, 0.3068f, 0.8726f, 0.8902f), 0.03f, 0f,
        "gbc",
    ),
    /** Game Boy Advance game pak. */
    GameBoyAdvance(
        R.drawable.cart_gba, 1.6404f, Rect(0.1269f, 0.2137f, 0.8564f, 0.8466f), 0.02f, 0f,
        "gba",
    ),
    /** Nintendo DS game card. */
    Ds(
        R.drawable.cart_ds, 0.9558f, Rect(0.0791f, 0.2284f, 0.8964f, 0.9047f), 0.01f, 0f,
        "nds",
    ),
    /** Nintendo 3DS game card. */
    ThreeDs(
        R.drawable.cart_3ds, 0.9962f, Rect(0.0768f, 0.2368f, 0.8464f, 0.9162f), 0.01f, 0f,
        "3ds",
    ),
    /** Nintendo Switch game card. */
    Switch(
        R.drawable.cart_switch, 0.6769f, Rect(0.0406f, 0.2779f, 0.8974f, 0.8837f), 0.03f, 0f,
        "switch",
    ),
    /** Nintendo Switch 2 game card. */
    Switch2(
        R.drawable.cart_switch2, 0.6923f, Rect(0.0585f, 0.2901f, 0.918f, 0.765f), 0.03f, 0f,
        "switch-2",
    ),
    /** SG-1000 cartridge, which the SC-3000 uses too. */
    Sg1000(
        R.drawable.cart_sg1000, 0.7769f, Rect(0.0572f, 0.0018f, 0.9886f, 0.6075f), 0.01f, 0f,
        "sg1000", "sc3000",
    ),
    /** Master System cartridge. */
    MasterSystem(
        R.drawable.cart_sms, 1.5339f, Rect(0.0108f, 0.0f, 0.9874f, 0.2204f), 0.01f, 0f,
        "sms",
    ),
    /** Game Gear cartridge. */
    GameGear(
        R.drawable.cart_gamegear, 0.9904f, Rect(0.0738f, 0.1654f, 0.9262f, 0.7731f), 0.02f, 0f,
        "gamegear",
    ),
    /** Neo Geo AES cartridge. */
    NeoGeo(
        R.drawable.cart_aes, 1.2968f, Rect(0.2549f, 0.0f, 0.7343f, 0.4336f), 0.01f, 0f,
        "neogeoaes",
    ),
    /** Neo Geo Pocket cartridge. */
    NeoGeoPocket(
        R.drawable.cart_ngp, 1.0412f, Rect(0.0653f, 0.2804f, 0.901f, 0.767f), 0.03f, 0f,
        "neo-geo-pocket", "neo-geo-pocket-color",
    ),
    /** HuCard of the PC Engine and TurboGrafx-16. */
    HuCard(
        R.drawable.cart_hucard, 0.6288f, Rect(0.0321f, 0.4063f, 0.9703f, 0.9813f), 0.03f, 0f,
        "tg16",
    ),
    /** Atari 2600 cartridge. */
    Atari2600(
        R.drawable.cart_atari2600, 0.8288f, Rect(0.0755f, 0.0645f, 0.9359f, 0.9431f), 0.03f, 0f,
        "atari2600",
    ),
    /** Atari 5200 cartridge. */
    Atari5200(
        R.drawable.cart_atari5200, 0.9077f, Rect(0.1058f, 0.0778f, 0.8485f, 0.7368f), 0.03f, 0f,
        "atari5200",
    ),
    /** Atari Jaguar cartridge. */
    Jaguar(
        R.drawable.cart_jaguar, 1.1429f, Rect(0.0596f, 0.2906f, 0.9123f, 0.7715f), 0.02f, 0f,
        "jaguar",
    ),
    /** ColecoVision cartridge, which the Adam uses too. */
    ColecoVision(
        R.drawable.cart_coleco, 0.8500f, Rect(0.2026f, 0.022f, 0.8995f, 0.7934f), 0.02f, 0f,
        "colecovision", "colecoadam",
    ),
    /** Vectrex cartridge. */
    Vectrex(
        R.drawable.cart_vectrex, 1.0995f, Rect(0.0235f, 0.4444f, 0.9882f, 0.969f), 0.02f, 0f,
        "vectrex",
    ),
    /** Videopac cartridge, with its handle. */
    Videopac(
        R.drawable.cart_videopac, 0.6538f, Rect(0.0391f, 0.2926f, 0.8739f, 0.8409f), 0.02f, 0f,
        "odyssey-2", "videopac-g7400",
    ),
    /** Channel F videocart. */
    ChannelF(
        R.drawable.cart_channelf, 0.7269f, Rect(0.0939f, 0.1102f, 0.892f, 0.7933f), 0.03f, 0f,
        "fairchild-channel-f",
    ),
    /** Game.com cartridge. */
    GameCom(
        R.drawable.cart_gamecom, 1.0840f, Rect(0.031f, 0.1155f, 0.9593f, 0.6113f), 0.02f, 0f,
        "game-dot-com",
    ),
    /** Supervision cartridge. */
    Supervision(
        R.drawable.cart_supervision, 1.0849f, Rect(0.0391f, 0.244f, 0.9633f, 0.8912f), 0.03f, 0f,
        "supervision",
    ),
    /** UMD of the PSP. */
    Umd(
        R.drawable.cart_umd, 0.9769f, Rect(0.0235f, 0.0276f, 0.9592f, 0.9417f), 0.5f, 0f,
        "psp",
    ),
    /** PS Vita game card. */
    Vita(
        R.drawable.cart_vita, 0.7077f, Rect(0.0959f, 0.2128f, 0.8834f, 0.8385f), 0.03f, 0f,
        "psvita",
    ),
    /** A 12 cm disc, printed all over. */
    Disc(
        R.drawable.cart_disc, 1.0020f, Rect(0.0075f, 0.0065f, 0.9905f, 0.9915f), 0.5f, 0.109f,
        "psx", "ps2", "ps3", "ps4", "wii", "wiiu", "xbox", "xbox360", "dc", "saturn", "segacd", "segacd32", "3do", "philips-cd-i", "amiga-cd", "amiga-cd32", "commodore-cdtv", "atari-jaguar-cd", "turbografx-cd", "pc-fx", "neo-geo-cd", "nuon", "playdia", "hyperscan", "chihiro", "triforce", "fm-towns", "win9x",
    ),
    /** The 8 cm disc of the GameCube. */
    GameCubeDisc(
        R.drawable.cart_gcdisc, 1.0000f, Rect(0.0075f, 0.0075f, 0.9914f, 0.9914f), 0.5f, 0.161f,
        "ngc",
    ),
    /** Commodore 64 cartridge. */
    Commodore(
        R.drawable.cart_c64, 0.7865f, Rect(0.0874f, 0.1537f, 0.9057f, 0.3128f), 0.03f, 0f,
        "c64",
    ),
    /** 3.5 inch disk. */
    Floppy(
        R.drawable.cart_floppy, 0.9500f, Rect(0.092f, 0.4165f, 0.9031f, 0.9719f), 0.03f, 0f,
        "amiga", "atari-st", "dos", "mac", "win3x",
    ),
    /** 5.25 inch disk. */
    OldFloppy(
        R.drawable.cart_floppy5, 0.9923f, Rect(0.0294f, 0.0229f, 0.3694f, 0.2656f), 0.012f, 0f,
        "appleii", "atari800", "bbcmicro", "cpet", "pc-8000", "pc-8800-series", "pc-9800-series", "pc-jr", "intel-8086", "x1", "x68000",
    ),
    /** Cassette tape of the home computers. */
    Cassette(
        R.drawable.cart_cassette, 1.5854f, Rect(0.0499f, 0.0771f, 0.9477f, 0.738f), 0.025f, 0f,
        "zxs", "zx80", "zx81", "acpc", "galaksija", "enterprise", "thomson-mo5", "thomson-to", "c16", "c-plus-4", "spectravideo",
    );

    val disc get() = hole > 0f

    companion object {
        private val byConsole = entries.flatMap { one -> one.consoles.map { it to one } }.toMap()

        /** What the games of [console] came on. Null where there is no true picture of it: the cover shows instead. */
        fun of(console: String): Cartridge? = byConsole[console]
    }
}
