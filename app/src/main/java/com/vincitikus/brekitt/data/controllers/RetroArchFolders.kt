package com.vincitikus.brekitt.data.controllers

/** The folder in RetroArch's "config" that holds the settings of each core: what the core calls itself. */
object RetroArchFolders {
    private val names = mapOf(
        "81" to "81", "a5200" to "a5200", "amiarcadia" to "AmiArcadia", "applewin" to "applewin", "ardens" to "Ardens", "atari800" to "Atari800",
        "b2" to "b2", "bennugd" to "BennuGD", "bk" to "bk", "bluemsx" to "blueMSX", "boom3" to "boom3", "cannonball" to "Cannonball",
        "cap32" to "cap32", "cubspielecom" to "Cub Spiele.Com", "daphne" to "Daphne", "dice" to "DICE", "dinothawr" to "Dinothawr",
        "dirksimple" to "DirkSimple", "dosbox_pure" to "DOSBox-pure", "easyrpg" to "EasyRPG Player", "ecwolf" to "ECWolf", "eduke32" to "EDuke32",
        "eka2l1" to "EKA2L1", "emuscv" to "EmuSCV", "ep128emu_core" to "ep128emu-core", "fbneo" to "FinalBurn Neo", "fceumm" to "FCEUmm",
        "flashem" to "FlashEm", "flycast" to "Flycast", "freechaf" to "FreeChaF", "freeintv" to "FreeIntv", "funacan" to "Funacan", "fuse" to "Fuse",
        "galaksija" to "galaksija", "gambatte" to "Gambatte", "gametank" to "GameTank", "gearcoleco" to "Gearcoleco", "geargrafx" to "Geargrafx",
        "geartowns" to "Geartowns", "genesis_plus_gx" to "Genesis Plus GX", "gme" to "Game Music Emu", "gong" to "Gong", "gw" to "GW",
        "handy" to "Handy", "hatari" to "hatari", "hyperscanemu" to "hyperscanemu", "jollycv" to "JollyCV", "lowresnx" to "lowresnx",
        "lutro" to "Lutro", "m2000" to "M2000", "mame" to "MAME", "mednafen_ngp" to "Beetle NeoPop", "mednafen_pce_fast" to "Beetle PCE Fast",
        "mednafen_pcfx" to "Beetle PC-FX", "mednafen_saturn" to "Beetle Saturn", "mednafen_vb" to "Beetle VB",
        "mednafen_wswan" to "Beetle WonderSwan", "melondsds" to "melonDS DS", "mgba" to "mGBA", "minivmac" to "MinivmacII", "mojozork" to "mojozork",
        "mrboom" to "Mr.Boom", "mu" to "Mu", "neocd" to "NeoCD", "np2kai" to "Neko Project II Kai", "nuance" to "Nuance", "numero" to "Numero",
        "nxengine" to "NXEngine", "o2em" to "O2EM", "openlara" to "OpenLara", "opera" to "Opera", "pd777" to "PD777", "picodrive" to "PicoDrive",
        "playdiaemu" to "playdiaemu", "pokemini" to "PokeMini", "pokket" to "Pokket", "potator" to "Potator", "ppsspp" to "PPSSPP",
        "prboom" to "PrBoom", "prosystem" to "ProSystem", "puae" to "PUAE", "px68k" to "PX68k", "quasi88" to "QUASI88",
        "reminiscence" to "REminiscence", "retro8" to "Retro8", "same_cdi" to "SAME CDi (Git)", "sameduck" to "SameDuck", "scummvm" to "ScummVM",
        "snes9x" to "Snes9x", "stella" to "Stella", "superbroswar" to "superbroswar", "supermodel" to "Supermodel", "swanstation" to "SwanStation",
        "theodore" to "theodore", "tic80" to "TIC-80", "tyrquake" to "TyrQuake", "uzem" to "uzem", "vecx" to "vecx", "vemulator" to "VeMUlator",
        "vice_x64" to "VICE x64", "vice_xpet" to "VICE xpet", "vice_xplus4" to "VICE xplus4", "vice_xvic" to "VICE xvic", "vircon32" to "Vircon32",
        "virtualjaguar" to "Virtual Jaguar", "virtualxt" to "virtualxt", "vitaquake2" to "vitaQuake 2", "vitaquake3" to "vitaQuake 3",
        "wasm4" to "WASM-4", "x1" to "x1", "x16emu" to "x16emu", "xemu" to "xemu", "xrick" to "XRick", "yabasanshiro" to "YabaSanshiro",
        "yabause" to "Yabause",
    )

    fun of(core: String): String? = names[core]
}
