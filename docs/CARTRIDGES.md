# Cartridges, discs and cases

The Cartridges view shows each game as what it came on.

1. The picture your own RomM server has of the game's cartridge or disc.
2. The picture the [LaunchBox Games Database](https://gamesdb.launchbox-app.com) has. Brekitt ships only a list of which game has which picture, written by [`tools/launchbox_lists.py`](../tools/launchbox_lists.py) from the database's public list. The pictures are not part of Brekitt: your device downloads them from LaunchBox when they are needed.
3. ScreenScraper, with your own account, where the build supports it.
4. A drawing of the console's cartridge with the game's art on its label.

Pictures that were scanned on a table or on white paper are cut out on your device: Switch cards, discs and the PSP's UMDs to their known outline, everything else along its edge. Where the edge is not clear, the picture stays as it is.

Discs lie in the game's own case, which comes from the same places.

## The drawings

Most drawings (`app/src/main/res/drawable-nodpi/cart_*.webp`) are from [Retro Media, Orbit](https://github.com/zevarix/retro-media), Copyright 2026 Zevarix, under the Apache License 2.0. The [license](licenses/retro-media-LICENSE.txt) and [notice](licenses/retro-media-NOTICE.txt) are in this folder.

Changed for Brekitt: the sample poster on each label was taken out, so that a game's own art shows there, and the drawings were turned from SVG into WebP pictures.

That collection has no Switch 2 card, Famicom Disk System disk, Sega Pico storyware, MSX, VIC-20, GX4000, VC 4000 and Super Cassette Vision cartridge, cassette tape or 5.25 inch disk. Brekitt draws those itself, in the same style and after the real things, with [`tools/draw_cartridges.py`](../tools/draw_cartridges.py).
