# Brekitt

<p align="center"><img src="docs/logo.png" width="180" alt="Brekitt logo"></p>

A work-in-progress controller-first Android frontend for your game collection. Connect a self-hosted [RomM server](https://github.com/rommapp/romm), a network share, an FTP or web server, then browse every console, look through covers and game details, and download files straight into your ROM, updates, dlc and bios folders. 

## Planned features

- **Saves Sync:** Save your game or emulator state for quick resume across different devices
- **Controllers Management:** Connect controllers while in the Brekitt app to relay those settings over to an emulator so you only have to manage player assignments for your controllers once, without having to tinker with each emulator. Set it once and Brekitt will handle configuring the emulators for you. Some emulators already support this (including: ARMSX3 (PS3), RetroArch (1.20 or newer), Dolphin (GameCube, Wii), Eden (Switch), Cemu (Wii U)) but it has not been released in any build yet; while others do not have a way for Brekitt to handle the controllers yet, this includes: ARMSX2 (PS2), HakuX (Xbox), Xendroid+ (Xbox 360), Flycast (Dreamcast), M64Plus FZ (N64). An issue was raised for each of the non-supported emulators in their github pages to request access to this feature.

## Coming in 0.5.4

- **Right stick scrolling:** push the right stick up or down to scroll any page, list or popup. The selector comes along to what you scrolled to.
- **Scroll bar:** every page, list and popup with more than fits on the screen shows how much there is and where you are.
- **From row to row:** right on the last card of a row goes on to the next row, and left goes back the same way.
- **Real cartridges:** a game without a picture of its cartridge goes on a picture of a real one of its console, with its own art on the label. A picture of only a sticker goes on it too, and scanned cards lose the white edge around them.

## Current Features (0.5.3)

- **Sources:** RomM servers (scan a QR code, type a pairing code, or use an API token or login), SMB shares, FTP/FTPS servers, web folders and local folders. Add as many as you like; they merge into one library, and the same game on several sources shows as one card with source badges.
- **Fallback addresses:** give a server a home address and an internet address, and the first one that answers is used. File servers on your network can be found automatically.
- **Offline library:** the game list is kept on the device and synced in the background, so browsing and searching work without a connection.
- **Home:** five layouts, from console logos in a list or a carousel to a grid, a side list, and Continue, which starts with what you played last, over a background of slowly moving colors that match the theme. X switches the layout, and empty consoles can be hidden.
- **Themes:** Logo Navy, Black and Yellow, or Teal and Mint, plus four text sizes.
- **Consoles:** 181 platforms, from the NES to the Switch 2, with handhelds, home computers, arcade boards, fantasy consoles like PICO-8 and game engines like Doom and RPG Maker. Each has its own logo.
- **Opened consoles:** the games on your device, as titles over their own background, as covers or as the cartridges they came on. A disc lies in its own case and slides out when it is selected. The first card is the shop, with everything your sources have for that console.
- **Cartridges:** each game's own cartridge, card, tape or disc where a picture of it exists, and a drawing of the console's cartridge with the game's art on its label where there is none.
- **Your own pictures:** Select on any console or game opens its menu, where each picture can be changed, and art can be fetched for one game or the whole console: from your RomM server, LaunchBox, SteamGridDB with your own free key, or a folder on the device.
- **Automatic art:** your library's covers, title logos and backgrounds are found and fetched ahead of time when connected to Wi-Fi, from the first setup on. Your RomM server's art comes first, and LaunchBox fills in what it lacks. Pictures are kept on the device in a small format, so they show at once and without a connection.
- **Game lists:** All / Installed / Favorites tabs in All Games plus your own shelves, search, sort, five cover sizes, and filters for region, language and source in All Games.
- **Shelves:** your own collections, filled by rules ("title contains mario", "everything on GBA") and by hand, in the order you choose.
- **Game pages:** cover, description, genres, release date, developer, regions, size, screenshots, other versions, and which sources have the game.
- **Downloads:** a background queue with several downloads at once, speed and progress, pause and resume, automatic retries, free-space check, and unpacking of zip, 7z and rar per console: on by default where emulators need it, with a recommendation at the first packed download. Downloads slow down when the device gets hot.
- **Play:** starts a downloaded game in the emulator for its console. When none is installed, the app offers the right one and starts the game once it is there. RetroArch cores that a game needs are installed by the app. Android games (.apk, .xapk, .apks, .apkm) are installed through Android and then started like any app.
- **Steam:** your Steam library as a console of its own, started in GameNative.
- **Emulators:** setup finds the consoles in your library and installs the emulators for them one after the other, from Google Play or from their own projects. The Emulators page in the quick menu keeps them up to date.
- **Updates and DLC:** listed on a game's page, with what is already on the device, and saved in the game's own folder, in the layout shown under [Folder layout](#folder-layout). A game with these folders on a network share, FTP or web server shows as one game. When a source has a newer version of a game, Update appears beside Play.
- **Compressed Switch games:** .nsz and .xcz are converted to the .nsp and .xci that emulators read.
- **Community settings:** settings that other players use for a game on the same device or chip, offered for Eden, Azahar, Dolphin, PPSSPP and GameNative.
- **Collections:** the collections on a RomM server show up as shelves, and Download All on a shelf gets the whole collection.
- **RetroAchievements:** add your account to see each game's achievement badges on its page.
- **Manuals and play time:** manuals open inside the app, and each game's page has a calendar of when you played it.
- **Home screen:** Brekitt can be the device's home screen, with Android's apps and settings in the quick menu.
- **Private HTTPS:** add your server's own certificate, or a certificate that identifies your device, in Settings.
- **BIOS files:** each console's BIOS files can be downloaded from your sources into a BIOS folder with a sub-folder per console, and missing ones are offered when you download a game.
- **ROM folders:** pick a ROM folder; each console gets its own sub-folder that you can rename to match your emulator. Games already in those folders show as installed.
- **Controller first:** everything works with a gamepad. On-screen button hints for Nintendo, Xbox or PlayStation layouts, shoulder buttons to switch tabs, triggers to change the cover size, L3 for a game's info, R3 for the downloads, one-press popups, a quick menu on Start, plus menu sounds, background music and vibration. Touch works everywhere too.
- **Seven languages:** English, German, Spanish, French, Japanese, Portuguese and Chinese, following the device language or picked in Settings.
- **Backup:** export and import your sources, shelves, favorites and settings; view and export the app log; reset the app.

## Coming in 0.5.4

- **Secure FTP:** FTPS works with servers that only accept one TLS session for the whole connection, such as vsftpd with its standard settings. Before, signing in worked but no files were listed.

## Screenshots

| | |
| --- | --- |
| ![Setup: file access](docs/screenshots/startup-1.png) | ![Setup: controller layout](docs/screenshots/startup-2.png) |
| ![Setup: ROM folder](docs/screenshots/startup-3.png) | ![Setup: BIOS folder](docs/screenshots/startup-4.png) |
| ![Setup: sources](docs/screenshots/startup-5.png) | ![Setup: art](docs/screenshots/startup-6.png) |
| ![Home: console list](docs/screenshots/console-list.png) | ![Home: carousel](docs/screenshots/carousel.png) |
| ![Console: covers](docs/screenshots/covers.png) | ![Console: cartridges](docs/screenshots/cartridges.png) |
| ![Quick menu](docs/screenshots/quick-menu.png) | ![Game list](docs/screenshots/gamelist.png) |
| ![Theme: Black and Yellow](docs/screenshots/theme-black-and-yellow.png) | ![Theme: Teal and Mint](docs/screenshots/theme-teal-and-mint.png) |

## Install

1. Download `Brekitt-<version>.apk` from the [releases page](../../releases/latest).
2. Open it on your device and allow installing from that source if Android asks. The app isn't on Google Play.
3. On first launch, follow the setup: allow all-files access so games can be saved into your ROM folders, pick your controller layout, your ROM and BIOS folders, and add a source. The app then finds your consoles and offers to install their emulators.

Requires Android 8.0 or newer.

### Updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) can install the app and keep it up to date straight from the releases here. In Obtainium choose **Add App**, paste this address and tap the **+** sign:

```
https://github.com/Vincitikus/Brekitt
```

Each release is tagged `v<version>` and carries a single APK, so no extra settings are needed.

The app also has a built-in updater if you would rather not use Obtainium.

### Folder layout

Network sources (RomM, FTP, Network Share (NAS/SMB), or Web Server) and local folders are expected to look like this:

```
Root Folder
  ↳ roms/
      ↳ console/
          ↳ gameFolder/
              ↳ <game files>
              ↳ update/
                  ↳ <update files>
              ↳ dlc/
                  ↳ <dlc files>
  ↳ bios/
      ↳ console/
          ↳ <bios files>
```

### Server guides

New to this? The [server guides](docs/guides/README.md) show step by step how to set up your Emulation folder and share it with RomM, SMB, FTP or a web server, and where your saves are kept.

### Verify your download

SHA-256 fingerprint is:
```
BF:E0:3E:91:FC:2F:0E:01:16:76:BA:01:34:2F:40:64:E4:59:E0:08:6E:79:0C:EB:80:E9:02:5F:D9:EF:A9:32
```
## Credits

Console logos are from [Monochrome Gaming Logos](https://github.com/HVR88/Monochrome-Gaming-Logos) by HVR88. Consoles without one there use icons from [RetroArch Assets](https://github.com/libretro/retroarch-assets) by libretro ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)), cropped and resized, or their name in the [Inter](https://rsms.me/inter/) typeface. Console names and logos are trademarks of their owners and are used only to identify systems. Art that your own server lacks comes from the [LaunchBox Games Database](https://gamesdb.launchbox-app.com). Some of the drawn cartridges are from [Retro Media, Orbit](https://github.com/zevarix/retro-media) by Zevarix (Apache License 2.0), changed as described in [docs/CARTRIDGES.md](docs/CARTRIDGES.md). Box art for games without their own artwork comes from the [libretro thumbnails](https://github.com/libretro-thumbnails/libretro-thumbnails) project. Controller button pictures and controller shapes are from [Kenney Input Prompts](https://kenney.nl/assets/input-prompts) (CC0). Archives are unpacked with [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/), [XZ for Java](https://tukaani.org/xz/java.html) and [libarchive](https://www.libarchive.org/) through [libarchive-android](https://github.com/zhanghai/libarchive-android). Compressed Switch games are decompressed with [zstd-jni](https://github.com/luben/zstd-jni). Achievement data comes from [RetroAchievements](https://retroachievements.org) with your own account.

## License

GPL-3.0, see [LICENSE](LICENSE).
