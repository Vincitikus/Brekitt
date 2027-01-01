package com.vincitikus.brekitt.data.systems

/** Tells game files apart from the artwork, saves and notes that sit next to them. */
object GameFiles {
    private val Archives = setOf("zip", "7z", "rar")
    private val CommodoreDisks = setOf("d71", "d80", "d81", "d82", "p00")
    private val ThomsonGames = setOf("fd", "sap", "k7", "m7", "m5")

    /** An Android app, alone or as a package of several parts. */
    val AndroidApps = setOf("apk", "xapk", "apks", "apkm")

    private val Roms = setOf(
        // Nintendo
        "nes", "unf", "unif", "fds", "sfc", "smc", "swc", "fig", "bs", "st", "z64", "n64", "v64", "ndd",
        "gb", "gbc", "sgb", "gba", "nds", "dsi", "3ds", "cia", "cci", "cxi", "3dsx", "vb", "vboy", "min",
        "iso", "gcm", "gcz", "rvz", "ciso", "wbfs", "wia", "wad", "wua", "wud", "wux", "rpx", "nsp", "xci", "nsz", "xcz", "nup",
        // Sega
        "sms", "gg", "sg", "sc", "md", "gen", "smd", "32x", "68k", "cdi", "gdi", "chd", "pco",
        // Sony
        "pbp", "cso", "ecm", "mds", "mdf", "pkg", "vpk", "psvita",
        // Microsoft
        "xbe", "xiso", "xex", "god",
        // NEC, SNK, Atari, others
        "pce", "sgx", "ngp", "ngc", "neo", "a26", "a52", "a78", "lnx", "lyx", "j64", "jag", "abs", "cof", "rom",
        "ws", "wsc", "col", "cv", "int", "vec", "o2", "chf", "sv", "duck", "hex", "arduboy", "ogv", "dirksimple", "tic", "p8", "wasm", "nx",
        // Computers
        "d64", "t64", "tap", "prg", "crt", "g64", "x64", "adf", "adz", "dms", "ipf", "hdf", "lha", "dsk", "cas", "mx1", "mx2",
        "tzx", "z80", "sna", "szx", "trd", "scl", "atr", "xex", "xfd", "car", "st", "msa", "stx", "d88", "fdi", "hdi", "hdm", "xdf", "dim",
        "exe", "com", "bat", "conf", "dosz", "scummvm", "woz", "do", "po", "nib", "2mg", "2img", "hdv", "atx", "dcm", "d77", "ssd", "dsd", "uef",
        // Arcade and disc images
        "cue", "bin", "img", "ccd", "sub", "mdx", "nrg", "m3u", "toc", "cdr", "dat",
    )

    /**
     * Endings that mean a game for one console only. Elsewhere they are something else: a picture, a
     * library, a memory card, a note, or the data of a Windows game.
     */
    private val OfSystem: Map<String, Set<String>> = mapOf(
        "wii" to setOf("dol", "elf"), "ngc" to setOf("dol", "elf"),
        "lutro" to setOf("lutro", "love", "lua"), "vircon32" to setOf("v32"), "gametank" to setOf("gtr"), "uzebox" to setOf("uze"),
        "symbian" to setOf("sis", "sisx"), "ngage" to setOf("n-gage", "sis", "sisx"), "ngage2" to setOf("n-gage", "sis", "sisx"),
        "j2me" to setOf("jar", "jad", "kjx"), "palm-os" to setOf("prc", "pqa"), "ti-83" to setOf("8xp", "8xk", "8xg"),
        "game-dot-com" to setOf("tgc"), "epoch-cassette-vision" to setOf("bin777", "ptn777"), "epoch-super-cassette-vision" to setOf("cart", "0"),
        "arcadia-2001" to setOf("tvc"), "vc-4000" to setOf("tvc"), "creativision" to setOf("myv"), "laseractive" to setOf("mmi"),
        "nuon" to setOf("nuon", "run"), "pocket-challenge-v2" to setOf("pc2", "pcv2"), "pocketstation" to setOf("gme", "mcd", "mcr", "mcs", "pss"),
        "handheld-electronic-lcd" to setOf("mgw"), "g-and-w" to setOf("mgw"), "vmu" to setOf("vms", "dci"), "amstrad-gx4000" to setOf("cpr"),
        "c-plus-4" to CommodoreDisks, "c16" to CommodoreDisks, "cpet" to CommodoreDisks, "colecoadam" to setOf("ddp"), "commander-x16" to setOf("bas"),
        "enterprise" to setOf("dtf", "trn", "128", "bas", "cdt", "wav", "tvcwav"), "galaksija" to setOf("gal"), "mac" to setOf("hvf"),
        "pc-8000" to setOf("u88"), "pc-8800-series" to setOf("u88"), "spectravideo" to setOf("ri"),
        "thomson-mo5" to ThomsonGames, "thomson-to" to ThomsonGames, "x1" to setOf("dx1", "2d", "2hd", "tfd", "88d", "dup", "cmd"),
        "zx80" to setOf("p", "t81"), "zx81" to setOf("p", "t81"), "win3x" to setOf("vhd"), "win9x" to setOf("vhd"),
        "bennugd" to setOf("dcb"), "openbor" to setOf("pak"), "rpg-maker" to setOf("easyrpg", "ldb", "lzh"), "z-machine" to setOf("z1", "z3", "dat"),
        "vgmplay" to setOf("ay", "gbs", "gym", "hes", "kss", "nsf", "nsfe", "sap", "spc", "vgm", "vgz"),
        "doom" to setOf("iwad", "pwad", "pk3"), "doom3" to setOf("pk4"), "quake" to setOf("pak"), "quake2" to setOf("pak"), "quake3" to setOf("pk3"),
        "ecwolf" to setOf("wl6", "wl1", "n3d", "sod", "sdm", "pk3"), "eduke32" to setOf("grp", "pk3"),
        "reminiscence" to setOf("map", "aba", "seq", "lev"), "openlara" to setOf("phd", "psx", "tr2"),
        // Named after the chips on the boards these games were made of.
        "dice" to setOf("dmy", "k1", "a1", "6c", "c6", "d2", "s1", "f4", "a4", "1da", "da1", "c4", "4c", "4d", "d7", "d4"),
        "mrboom" to setOf("desktop"), "superbroswar" to setOf("game"), "dinothawr" to setOf("game"), "cannonball" to setOf("game", "88"),
    )

    private val All: Set<String> = Archives + Roms - setOf("dat", "bat", "conf")

    /** [system] is the console the file belongs to, when known: an app file is a game only among Android games, and a PICO-8 game may be a picture. */
    fun isGameFile(name: String, system: String? = null): Boolean {
        if (name.startsWith(".")) return false
        if (system == "android" && FileNameTags.extension(name) in AndroidApps) return true
        if (system == "pico" && name.endsWith(".p8.png", ignoreCase = true)) return true
        if (FileNameTags.extension(name) in OfSystem[system].orEmpty()) return true
        return FileNameTags.extension(name) in All
    }

    /** What emulators and people keep beside a game under the game's own name: saves, states, settings, cheats, patches, pictures, text. */
    private val Companions = setOf(
        "sav", "srm", "sra", "fla", "eep", "mpk", "rtc", "dsv", "dst", "mcr", "mcd", "mc", "ps2", "gci", "raw", "state", "auto", "oops", "bak", "tmp", "old",
        "cfg", "ini", "opt", "xml", "json", "cht", "ips", "bps", "ups", "ppf", "log",
        "txt", "nfo", "diz", "url", "md5", "sha1", "sfv", "pdf", "png", "jpg", "jpeg", "webp", "gif", "bmp", "mp4", "key", "dkey",
    )
    private val NumberedStates = Regex("""(state|sav|ss|st|s|gs|gq|p2s)\d+|p2s|ppst|dss""")

    /** True for a file that goes with a game without being one, such as "Game.sav" beside "Game.gba". */
    fun isCompanion(name: String): Boolean {
        val ending = FileNameTags.extension(name)
        return ending !in All && (ending in Companions || NumberedStates.matches(ending))
    }
}
