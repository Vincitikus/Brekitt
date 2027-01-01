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
    Nes(R.drawable.cart_nes, 0.9138f, Rect(0.2873f, 0.0901f, 0.9014f, 0.7203f), 0.0118f, 0.000f, "nes"),
    /** Famicom, for the Japanese games of the NES. */
    Famicom(R.drawable.cart_famicom, 1.5733f, Rect(0.1818f, 0.0593f, 0.8182f, 0.754f), 0.0106f, 0.000f),
    /** Super Nintendo, the North American shape. */
    Snes(R.drawable.cart_snes, 1.3409f, Rect(0.2157f, 0.0392f, 0.7843f, 0.6767f), 0.0106f, 0.000f, "snes"),
    /** Super Famicom and the European Super Nintendo. */
    SuperFamicom(R.drawable.cart_super_famicom, 1.3409f, Rect(0.2072f, 0.0392f, 0.7928f, 0.5972f), 0.0106f, 0.000f),
    /** Nintendo 64. */
    N64(R.drawable.cart_n64, 1.2083f, Rect(0.1677f, 0.2443f, 0.8323f, 0.787f), 0.0108f, 0.000f, "n64"),
    /** Virtual Boy. */
    VirtualBoy(R.drawable.cart_virtual_boy, 1.0182f, Rect(0.1379f, 0.0859f, 0.8621f, 0.7414f), 0.0112f, 0.000f, "virtualboy"),
    /** Game Boy. */
    GameBoy(R.drawable.cart_game_boy, 0.8571f, Rect(0.1193f, 0.3522f, 0.8807f, 0.8531f), 0.0130f, 0.000f, "gb"),
    /** Game Boy Color. */
    GameBoyColor(R.drawable.cart_game_boy_color, 0.9057f, Rect(0.1193f, 0.3344f, 0.8807f, 0.8354f), 0.0130f, 0.000f, "gbc"),
    /** Game Boy Advance. */
    GameBoyAdvance(R.drawable.cart_game_boy_advance, 1.5128f, Rect(0.1903f, 0.3135f, 0.8097f, 0.866f), 0.0106f, 0.000f, "gba"),
    /** Pokémon Mini. */
    PokemonMini(R.drawable.cart_pokemon_mini, 1.0474f, Rect(0.0703f, 0.2969f, 0.9297f, 0.8118f), 0.0118f, 0.000f, "pokemon-mini"),
    /** Nintendo DS. */
    Ds(R.drawable.cart_ds, 0.7500f, Rect(0.1125f, 0.1558f, 0.8875f, 0.7906f), 0.0149f, 0.000f, "nds"),
    /** Nintendo 3DS. */
    ThreeDs(R.drawable.cart_3ds, 0.8571f, Rect(0.088f, 0.1558f, 0.7661f, 0.7906f), 0.0130f, 0.000f, "3ds"),
    /** Switch. */
    Switch(R.drawable.cart_switch, 0.6724f, Rect(0.1083f, 0.1159f, 0.8917f, 0.8151f), 0.0160f, 0.000f, "switch"),
    /** Switch 2. */
    Switch2(R.drawable.cart_switch_2, 0.6724f, Rect(0.1083f, 0.1159f, 0.8917f, 0.8151f), 0.0167f, 0.000f, "switch-2"),
    /** Famicom Disk System. */
    FamicomDisk(R.drawable.cart_famicom_disk, 0.8911f, Rect(0.1222f, 0.6634f, 0.8778f, 0.8713f), 0.0111f, 0.000f, "fds"),
    /** SG-1000, SC-3000 and Othello Multivision, which take the same cartridges. */
    Sg1000(R.drawable.cart_sg_1000, 0.7586f, Rect(0.1187f, 0.047f, 0.8812f, 0.6254f), 0.0142f, 0.000f, "sg1000", "sc3000", "multivision"),
    /** Master System. */
    MasterSystem(R.drawable.cart_master_system, 1.2727f, Rect(0.0665f, 0.0619f, 0.9335f, 0.5858f), 0.0112f, 0.000f, "sms"),
    /** Mega Drive / Genesis. */
    MegaDrive(R.drawable.cart_genesis, 1.2903f, Rect(0.1871f, 0.0586f, 0.8129f, 0.6081f), 0.0104f, 0.000f, "genesis"),
    /** 32X. */
    Sega32X(R.drawable.cart_32x, 1.2780f, Rect(0.1618f, 0.0947f, 0.8382f, 0.7573f), 0.0110f, 0.000f, "sega32"),
    /** Game Gear. */
    GameGear(R.drawable.cart_game_gear, 1.0303f, Rect(0.1613f, 0.3278f, 0.8387f, 0.8237f), 0.0123f, 0.000f, "gamegear"),
    /** Storyware of the Sega Pico. */
    Pico(R.drawable.cart_pico, 0.8370f, Rect(0.1018f, 0.1148f, 0.9159f, 0.9370f), 0.0442f, 0.000f, "sega-pico"),
    /** Neo Geo AES. */
    NeoGeo(R.drawable.cart_neo_geo_aes, 1.2391f, Rect(0.3197f, 0.0484f, 0.6803f, 0.419f), 0.0110f, 0.000f, "neogeoaes"),
    /** Neo Geo Pocket. */
    NeoGeoPocket(R.drawable.cart_neo_geo_pocket, 1.2043f, Rect(0.1022f, 0.2522f, 0.8978f, 0.7801f), 0.0112f, 0.000f, "neo-geo-pocket"),
    /** Neo Geo Pocket Color. */
    NeoGeoPocketColor(R.drawable.cart_neo_geo_pocket_color, 1.2043f, Rect(0.1022f, 0.2522f, 0.8978f, 0.7801f), 0.0112f, 0.000f, "neo-geo-pocket-color"),
    /** HuCard of the PC Engine / TurboGrafx-16. */
    HuCard(R.drawable.cart_hucard, 0.6379f, Rect(0.0872f, 0.4004f, 0.9128f, 0.9013f), 0.0169f, 0.000f, "tg16"),
    /** Atari 2600. */
    Atari2600(R.drawable.cart_atari_2600, 0.7241f, Rect(0.1244f, 0.2022f, 0.8756f, 0.7375f), 0.0149f, 0.000f, "atari2600"),
    /** Atari 5200. */
    Atari5200(R.drawable.cart_atari_5200, 1.0000f, Rect(0.1586f, 0.1314f, 0.8414f, 0.7777f), 0.0114f, 0.000f, "atari5200"),
    /** Atari 7800. */
    Atari7800(R.drawable.cart_atari_7800, 0.9821f, Rect(0.1132f, 0.1558f, 0.8868f, 0.9067f), 0.0114f, 0.000f, "atari7800"),
    /** Atari 8-bit, as the XE consoles came with. */
    Atari8Bit(R.drawable.cart_xegs, 0.9009f, Rect(0.1070f, 0.0514f, 0.8930f, 0.7505f), 0.0180f, 0.000f, "atari800"),
    /** Jaguar. */
    Jaguar(R.drawable.cart_jaguar, 1.1600f, Rect(0.1246f, 0.2645f, 0.8754f, 0.7955f), 0.0108f, 0.000f, "jaguar"),
    /** Lynx. */
    Lynx(R.drawable.cart_lynx, 1.0286f, Rect(0.069f, 0.2043f, 0.931f, 0.7957f), 0.0116f, 0.000f, "lynx"),
    /** Intellivision. */
    Intellivision(R.drawable.cart_intellivision, 0.7895f, Rect(0.0828f, 0.7759f, 0.9172f, 0.9346f), 0.0139f, 0.000f, "intellivision"),
    /** ColecoVision and Coleco Adam. */
    ColecoVision(R.drawable.cart_colecovision, 0.8070f, Rect(0.081f, 0.0741f, 0.919f, 0.6627f), 0.0136f, 0.000f, "colecovision", "colecoadam"),
    /** Odyssey 2 / Videopac. */
    Odyssey2(R.drawable.cart_odyssey_2, 0.6325f, Rect(0.0872f, 0.3201f, 0.9128f, 0.7996f), 0.0169f, 0.000f, "odyssey-2", "videopac-g7400"),
    /** Vectrex. */
    Vectrex(R.drawable.cart_vectrex, 1.0722f, Rect(0.0813f, 0.4686f, 0.9187f, 0.9232f), 0.0120f, 0.000f, "vectrex"),
    /** Channel F. */
    ChannelF(R.drawable.cart_channel_f, 0.8276f, Rect(0.0984f, 0.1159f, 0.9016f, 0.6427f), 0.0130f, 0.000f, "fairchild-channel-f"),
    /** Arcadia 2001. */
    Arcadia2001(R.drawable.cart_arcadia_2001, 1.0784f, Rect(0.0768f, 0.2005f, 0.9232f, 0.9368f), 0.0114f, 0.000f, "arcadia-2001"),
    /** CreatiVision. */
    CreatiVision(R.drawable.cart_creativision, 0.7321f, Rect(0.1396f, 0.0487f, 0.8604f, 0.2996f), 0.0152f, 0.000f, "creativision"),
    /** Super A'Can. */
    SuperACan(R.drawable.cart_super_acan, 1.3659f, Rect(0.0933f, 0.1152f, 0.9067f, 0.6043f), 0.0112f, 0.000f, "super-acan"),
    /** Commodore 64. */
    Commodore64(R.drawable.cart_c64gs, 0.7434f, Rect(0.1363f, 0.0659f, 0.8637f, 0.5978f), 0.0149f, 0.000f, "c64"),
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
    WonderSwan(R.drawable.cart_wonderswan, 1.5135f, Rect(0.0576f, 0.1682f, 0.9424f, 0.7507f), 0.0112f, 0.000f, "wonderswan"),
    /** WonderSwan Color. */
    WonderSwanColor(R.drawable.cart_wonderswan_color, 1.5135f, Rect(0.0576f, 0.1682f, 0.9424f, 0.7507f), 0.0112f, 0.000f, "wonderswan-color"),
    /** Game.com. */
    GameCom(R.drawable.cart_game_com, 0.9659f, Rect(0.0828f, 0.1236f, 0.9172f, 0.6738f), 0.0123f, 0.000f, "game-dot-com"),
    /** Supervision. */
    Supervision(R.drawable.cart_supervision, 1.0291f, Rect(0.0703f, 0.2471f, 0.9297f, 0.685f), 0.0118f, 0.000f, "supervision"),
    /** Mega Duck. */
    MegaDuck(R.drawable.cart_mega_duck, 0.9358f, Rect(0.073f, 0.1784f, 0.927f, 0.7573f), 0.0123f, 0.000f, "mega-duck-slash-cougar-boy"),
    /** N-Gage. */
    NGage(R.drawable.cart_n_gage, 0.7193f, Rect(0.103f, 0.2057f, 0.897f, 0.8908f), 0.0152f, 0.000f, "ngage"),
    /** PlayStation Vita. */
    Vita(R.drawable.cart_ps_vita, 0.7304f, Rect(0.1363f, 0.1691f, 0.8637f, 0.77f), 0.0149f, 0.000f, "psvita"),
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
