package com.vincitikus.emulationstore.data.systems

/** Tells game files apart from the artwork, saves and notes that sit next to them. */
object GameFiles {
    private val Archives = setOf("zip", "7z", "rar")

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

    private val All: Set<String> = Archives + Roms - setOf("dat", "bat", "conf")

    /** [system] is the console the file belongs to, when known: an app file is a game only among Android games. */
    fun isGameFile(name: String, system: String? = null): Boolean {
        if (name.startsWith(".")) return false
        if (system == "android" && FileNameTags.extension(name) in AndroidApps) return true
        // A program made at home for the Wii or GameCube; elsewhere these endings are not games.
        if ((system == "wii" || system == "ngc") && FileNameTags.extension(name) in setOf("dol", "elf")) return true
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
