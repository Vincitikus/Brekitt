package com.vincitikus.brekitt.ui.console

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Rect
import com.vincitikus.brekitt.R

/**
 * What the games of each console came on, drawn, and where on it the label is, for a game's own art.
 * It stands in for games of which no picture of the real thing is found, see [com.vincitikus.brekitt.data.art.CartridgeList].
 * Where the drawings come from is in docs/CARTRIDGES.md.
 */
enum class Cartridge(
    @param:DrawableRes val picture: Int,
    /** Width to height of the drawing. */
    val aspect: Float,
    /** The label, in parts of the drawing's width and height. */
    val label: Rect,
    /** How round the label's corners are, in parts of the drawing's width. */
    val corner: Float,
    /** Discs are printed on, around a hole of this radius, in parts of the label's width. 0 for everything else. */
    val hole: Float,
    /** The [consoles] this is for, by their names in the catalog. */
    vararg val consoles: String,
) {
    /** Nintendo Entertainment System. */
    Nes(R.drawable.cart_nes, 0.8824f, Rect(0.3933f, 0.0176f, 0.8733f, 0.6882f), 0.0133f, 0.000f, "nes"),
    /** Famicom, for the Japanese games of the NES. */
    Famicom(R.drawable.cart_famicom, 1.5370f, Rect(0.0675f, 0.0926f, 0.9349f, 0.7444f), 0.0145f, 0.000f),
    /** Super Nintendo, the North American shape. */
    Snes(R.drawable.cart_snes, 1.5672f, Rect(0.2643f, 0.0075f, 0.8048f, 0.4440f), 0.0190f, 0.000f, "snes"),
    /** Super Famicom and the European Super Nintendo. */
    SuperFamicom(R.drawable.cart_super_famicom, 1.3750f, Rect(0.0622f, 0.0493f, 0.9330f, 0.4770f), 0.0335f, 0.000f),
    /** Nintendo 64. */
    N64(R.drawable.cart_n64, 1.5038f, Rect(0.2525f, 0.0827f, 0.7400f, 0.9135f), 0.0450f, 0.000f, "n64"),
    /** Virtual Boy. */
    VirtualBoy(R.drawable.cart_virtual_boy, 1.0288f, Rect(0.1553f, 0.0958f, 0.8478f, 0.6741f), 0.0155f, 0.000f, "virtualboy"),
    /** Game Boy. */
    GameBoy(R.drawable.cart_game_boy, 0.9253f, Rect(0.1304f, 0.3075f, 0.8758f, 0.8764f), 0.0248f, 0.000f, "gb"),
    /** Game Boy Color. */
    GameBoyColor(R.drawable.cart_game_boy_color, 0.8686f, Rect(0.1645f, 0.3257f, 0.8421f, 0.9086f), 0.0263f, 0.000f, "gbc"),
    /** Game Boy Advance. */
    GameBoyAdvance(R.drawable.cart_game_boy_advance, 1.7417f, Rect(0.1292f, 0.2250f, 0.8756f, 0.8833f), 0.0239f, 0.000f, "gba"),
    /** Pokémon Mini. */
    PokemonMini(R.drawable.cart_pokemon_mini, 1.0474f, Rect(0.0703f, 0.2969f, 0.9297f, 0.8118f), 0.0118f, 0.000f, "pokemon-mini"),
    /** Nintendo DS. */
    Ds(R.drawable.cart_ds, 0.9195f, Rect(0.0875f, 0.0489f, 0.9094f, 0.8793f), 0.0250f, 0.000f, "nds"),
    /** Nintendo 3DS. */
    ThreeDs(R.drawable.cart_3ds, 1.0000f, Rect(0.0920f, 0.0891f, 0.8534f, 0.9138f), 0.0230f, 0.000f, "3ds"),
    /** Switch. */
    Switch(R.drawable.cart_switch, 0.6724f, Rect(0.1083f, 0.1159f, 0.8917f, 0.8151f), 0.0160f, 0.000f, "switch"),
    /** Switch 2. */
    Switch2(R.drawable.cart_switch_2, 0.6724f, Rect(0.1083f, 0.1159f, 0.8917f, 0.8151f), 0.0167f, 0.000f, "switch-2"),
    /** Famicom Disk System. */
    FamicomDisk(R.drawable.cart_famicom_disk, 0.8911f, Rect(0.1222f, 0.6634f, 0.8778f, 0.8713f), 0.0111f, 0.000f, "fds"),
    /** SG-1000, SC-3000 and Othello Multivision, which take the same cartridges. */
    Sg1000(R.drawable.cart_sg_1000, 0.7586f, Rect(0.1187f, 0.047f, 0.8812f, 0.6254f), 0.0142f, 0.000f, "sg1000", "sc3000", "multivision"),
    /** Master System. */
    MasterSystem(R.drawable.cart_master_system, 1.5686f, Rect(0.0200f, 0.0196f, 0.9800f, 0.2235f), 0.0075f, 0.000f, "sms"),
    /** Mega Drive / Genesis. */
    MegaDrive(R.drawable.cart_genesis, 1.5556f, Rect(0.1452f, 0.0148f, 0.8571f, 0.8926f), 0.0190f, 0.000f, "genesis"),
    /** 32X. */
    Sega32X(R.drawable.cart_32x, 1.5597f, Rect(0.1699f, 0.1045f, 0.8301f, 0.7239f), 0.0287f, 0.000f, "sega32"),
    /** Game Gear. */
    GameGear(R.drawable.cart_game_gear, 0.9884f, Rect(0.0819f, 0.1850f, 0.9181f, 0.7775f), 0.0468f, 0.000f, "gamegear"),
    /** Storyware of the Sega Pico. */
    Pico(R.drawable.cart_pico, 0.8370f, Rect(0.1018f, 0.1148f, 0.9159f, 0.9370f), 0.0442f, 0.000f, "sega-pico"),
    /** Neo Geo AES. */
    NeoGeo(R.drawable.cart_neo_geo_aes, 1.3125f, Rect(0.2762f, 0.0094f, 0.7333f, 0.4375f), 0.0214f, 0.000f, "neogeoaes"),
    /** Neo Geo Pocket. */
    NeoGeoPocket(R.drawable.cart_neo_geo_pocket, 1.2043f, Rect(0.1022f, 0.2522f, 0.8978f, 0.7801f), 0.0112f, 0.000f, "neo-geo-pocket"),
    /** Neo Geo Pocket Color. */
    NeoGeoPocketColor(R.drawable.cart_neo_geo_pocket_color, 1.2043f, Rect(0.1022f, 0.2522f, 0.8978f, 0.7801f), 0.0112f, 0.000f, "neo-geo-pocket-color"),
    /** HuCard of the PC Engine / TurboGrafx-16. */
    HuCard(R.drawable.cart_hucard, 0.6379f, Rect(0.0872f, 0.4004f, 0.9128f, 0.9013f), 0.0169f, 0.000f, "tg16"),
    /** Atari 2600. */
    Atari2600(R.drawable.cart_atari_2600, 0.8237f, Rect(0.0842f, 0.0578f, 0.9193f, 0.8844f), 0.0175f, 0.000f, "atari2600"),
    /** Atari 5200. */
    Atari5200(R.drawable.cart_atari_5200, 1.0805f, Rect(0.1170f, 0.0833f, 0.8883f, 0.7615f), 0.0239f, 0.000f, "atari5200"),
    /** Atari 7800. */
    Atari7800(R.drawable.cart_atari_7800, 0.8190f, Rect(0.0526f, 0.0690f, 0.9368f, 0.9511f), 0.0351f, 0.000f, "atari7800"),
    /** Atari 8-bit, as the XE consoles came with. */
    Atari8Bit(R.drawable.cart_xegs, 0.8118f, Rect(0.0652f, 0.0706f, 0.9348f, 0.7647f), 0.0290f, 0.000f, "atari800"),
    /** Jaguar. */
    Jaguar(R.drawable.cart_jaguar, 1.1600f, Rect(0.1246f, 0.2645f, 0.8754f, 0.7955f), 0.0108f, 0.000f, "jaguar"),
    /** Lynx. */
    Lynx(R.drawable.cart_lynx, 0.9882f, Rect(0.0210f, 0.2367f, 0.9790f, 0.8639f), 0.0180f, 0.000f, "lynx"),
    /** Intellivision. */
    Intellivision(R.drawable.cart_intellivision, 0.7895f, Rect(0.0828f, 0.7759f, 0.9172f, 0.9346f), 0.0139f, 0.000f, "intellivision"),
    /** ColecoVision and Coleco Adam. */
    ColecoVision(R.drawable.cart_colecovision, 0.8305f, Rect(0.0969f, 0.0345f, 0.9031f, 0.7184f), 0.0346f, 0.000f, "colecovision", "colecoadam"),
    /** Odyssey 2 / Videopac. */
    Odyssey2(R.drawable.cart_odyssey_2, 0.6325f, Rect(0.0872f, 0.3201f, 0.9128f, 0.7996f), 0.0169f, 0.000f, "odyssey-2", "videopac-g7400"),
    /** Vectrex. */
    Vectrex(R.drawable.cart_vectrex, 1.0722f, Rect(0.0813f, 0.4686f, 0.9187f, 0.9232f), 0.0120f, 0.000f, "vectrex"),
    /** Channel F. */
    ChannelF(R.drawable.cart_channel_f, 0.7328f, Rect(0.0980f, 0.1121f, 0.9020f, 0.7931f), 0.0431f, 0.000f, "fairchild-channel-f"),
    /** Arcadia 2001. */
    Arcadia2001(R.drawable.cart_arcadia_2001, 0.6264f, Rect(0.0550f, 0.0345f, 0.9450f, 0.9684f), 0.0138f, 0.000f, "arcadia-2001"),
    /** CreatiVision. */
    CreatiVision(R.drawable.cart_creativision, 0.8121f, Rect(0.0996f, 0.7283f, 0.9004f, 0.9798f), 0.0142f, 0.000f, "creativision"),
    /** Super A'Can. */
    SuperACan(R.drawable.cart_super_acan, 1.3659f, Rect(0.0933f, 0.1152f, 0.9067f, 0.6043f), 0.0112f, 0.000f, "super-acan"),
    /** Commodore 64. */
    Commodore64(R.drawable.cart_c64gs, 0.8000f, Rect(0.0662f, 0.0353f, 0.9338f, 0.5471f), 0.0184f, 0.000f, "c64"),
    /** VIC-20. */
    Vic20(R.drawable.cart_vic20, 1.7262f, Rect(0.0897f, 0.2381f, 0.9103f, 0.8810f), 0.0083f, 0.000f, "vic-20"),
    /** MSX and MSX2. */
    Msx(R.drawable.cart_msx, 1.6477f, Rect(0.1310f, 0.0795f, 0.8690f, 0.5795f), 0.0110f, 0.000f, "msx", "msx2"),
    /** Amstrad GX4000. */
    Gx4000(R.drawable.cart_gx4000, 1.0376f, Rect(0.1594f, 0.0338f, 0.8406f, 0.5902f), 0.0087f, 0.000f, "amstrad-gx4000"),
    /** Interton VC 4000. */
    Vc4000(R.drawable.cart_vc4000, 1.2946f, Rect(0.0414f, 0.0536f, 0.9586f, 0.6250f), 0.0110f, 0.000f, "vc-4000"),
    /** Super Cassette Vision. */
    SuperCassetteVision(R.drawable.cart_super_cassette_vision, 1.0519f, Rect(0.0986f, 0.0370f, 0.9014f, 0.4815f), 0.0211f, 0.000f, "epoch-super-cassette-vision"),
    /** WonderSwan. */
    WonderSwan(R.drawable.cart_wonderswan, 1.6508f, Rect(0.0288f, 0.1429f, 0.9712f, 0.7381f), 0.0192f, 0.000f, "wonderswan"),
    /** WonderSwan Color. */
    WonderSwanColor(R.drawable.cart_wonderswan_color, 1.6508f, Rect(0.0288f, 0.1429f, 0.9712f, 0.7381f), 0.0192f, 0.000f, "wonderswan-color"),
    /** Game.com. */
    GameCom(R.drawable.cart_game_com, 1.0375f, Rect(0.0694f, 0.1499f, 0.9333f, 0.6196f), 0.0250f, 0.000f, "game-dot-com"),
    /** Supervision. */
    Supervision(R.drawable.cart_supervision, 1.0291f, Rect(0.0703f, 0.2471f, 0.9297f, 0.685f), 0.0118f, 0.000f, "supervision"),
    /** Mega Duck. */
    MegaDuck(R.drawable.cart_mega_duck, 0.8609f, Rect(0.0909f, 0.1536f, 0.9057f, 0.8319f), 0.0303f, 0.000f, "mega-duck-slash-cougar-boy"),
    /** N-Gage. */
    NGage(R.drawable.cart_n_gage, 0.7193f, Rect(0.103f, 0.2057f, 0.897f, 0.8908f), 0.0152f, 0.000f, "ngage"),
    /** PlayStation Vita. */
    Vita(R.drawable.cart_ps_vita, 0.7118f, Rect(0.0688f, 0.1326f, 0.8988f, 0.8761f), 0.0324f, 0.000f, "psvita"),
    /** UMD of the PSP. */
    Umd(R.drawable.cart_psp_umd, 0.9859f, Rect(0.0893f, 0.088f, 0.9107f, 0.8979f), 0.0000f, 0.246f, "psp"),
    /** A disc. */
    Disc(R.drawable.cart_disc, 1.0000f, Rect(0.0431f, 0.0431f, 0.9569f, 0.9569f), 0.0000f, 0.228f, "psx", "ps2", "ps3", "ps4", "ngc", "wii", "wiiu", "xbox", "xbox360", "dc", "saturn", "segacd", "segacd32", "3do", "philips-cd-i", "amiga-cd", "amiga-cd32", "commodore-cdtv", "atari-jaguar-cd", "turbografx-cd", "pc-fx", "neo-geo-cd", "nuon", "playdia", "hyperscan", "chihiro", "triforce", "fm-towns", "win9x"),
    /** 3.5 inch disk. */
    Floppy(R.drawable.cart_floppy, 1.0000f, Rect(0.1415f, 0.5189f, 0.8585f, 0.9717f), 0.0189f, 0.000f, "amiga", "atari-st", "dos", "mac", "win3x"),
    /** 5.25 inch disk. */
    Floppy525(R.drawable.cart_floppy525, 1.0000f, Rect(0.0500f, 0.0450f, 0.7300f, 0.2850f), 0.0080f, 0.000f, "appleii", "x68000", "pc-9800-series", "pc-8800-series", "intel-8086", "pc-jr"),
    /** Compact cassette, which most games of the home computers came on. */
    Tape(R.drawable.cart_tape, 1.5737f, Rect(0.0618f, 0.0972f, 0.9382f, 0.7555f), 0.0159f, 0.000f, "zxs", "acpc", "bbcmicro", "c16", "c-plus-4", "cpet", "spectravideo", "x1", "zx80", "zx81", "enterprise", "galaksija", "thomson-mo5", "thomson-to", "bk", "pc-8000");

    val disc get() = hole > 0f

    /** What lies over the label's art: the window of a tape. */
    @get:DrawableRes val over: Int? get() = R.drawable.cart_tape_over.takeIf { this == Tape }

    companion object {
        private val byConsole = entries.flatMap { one -> one.consoles.map { it to one } }.toMap()

        /** What a game of [console] sold in [regions] came on. Null where there is no drawing of it: the cover shows instead. */
        fun of(console: String, regions: List<String> = emptyList()): Cartridge? = when {
            regions.isEmpty() || regions.any { it in American } -> byConsole[console]
            console == "snes" -> SuperFamicom
            console == "nes" && regions.all { it == "Japan" } -> Famicom
            else -> byConsole[console]
        }

        private val American = setOf("USA", "World", "Canada", "Latin America", "Brazil")
    }
}
