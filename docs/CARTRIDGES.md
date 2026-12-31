# Cartridges, discs and cases

The Cartridges view shows each game as what it came on.

1. The picture your own RomM server has of the game's cartridge or disc.
2. The picture the [LaunchBox Games Database](https://gamesdb.launchbox-app.com) has. Brekitt ships only a list of which game has which picture, written by [`tools/launchbox_lists.py`](../tools/launchbox_lists.py) from the database's public list. The pictures are not part of Brekitt: your device downloads them from LaunchBox when they are needed.
3. ScreenScraper, with your own account, where the build supports it.
4. A drawing of the console's cartridge with the game's art on its label.

Discs lie in the game's own case, which comes from the same places.

## The drawings

The drawings (`app/src/main/res/drawable-nodpi/cart_*.webp`) are from [Retro Media, Orbit](https://github.com/zevarix/retro-media), Copyright 2026 Zevarix, under the Apache License 2.0. The [license](licenses/retro-media-LICENSE.txt) and [notice](licenses/retro-media-NOTICE.txt) are in this folder.

Changed for Brekitt: the sample poster on each label was taken out, so that a game's own art shows there, and the drawings were turned from SVG into WebP pictures.
