# Set up your Emulation folder

One folder holds everything. Once it looks right, every way of sharing it works the same.

## 1. Make the folders

On the computer or NAS that will hold your games, make a folder called `Emulation`. Good places for it:

| Server | Example |
| --- | --- |
| Windows | `D:\Emulation` |
| Mac | `/Users/Shared/Emulation` |
| Linux | `/srv/Emulation` |
| NAS | A shared folder called `Emulation` |

Inside it, make two folders: `roms` and `bios`. Inside those, make one folder per console. Only make the consoles you have games for.

```
Emulation/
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

## 2. Name the console folders

These names work in Brekitt and in RomM:

| Console | Folder | Console | Folder |
| --- | --- | --- | --- |
| NES | `nes` | PlayStation | `psx` |
| Super Nintendo | `snes` | PlayStation 2 | `ps2` |
| Nintendo 64 | `n64` | PlayStation 3 | `ps3` |
| GameCube | `ngc` | PSP | `psp` |
| Wii | `wii` | PS Vita | `psvita` |
| Wii U | `wiiu` | Xbox | `xbox` |
| Switch | `switch` | Xbox 360 | `xbox360` |
| Switch 2 | `switch-2` | Mega Drive / Genesis | `genesis` |
| Game Boy | `gb` | Saturn | `saturn` |
| Game Boy Color | `gbc` | Dreamcast | `dc` |
| Game Boy Advance | `gba` | Nintendo DS | `nds` |
| Arcade | `arcade` | Nintendo 3DS | `3ds` |

## 3. Put your games in

**A game that is one file** can go straight into the console folder:

```
Emulation/
  ↳ roms/
      ↳ snes/
          ↳ My Game (USA).sfc
```

**A game with several files or discs** gets its own folder:

```
Emulation/
  ↳ roms/
      ↳ psx/
          ↳ My Big Game (USA)/
              ↳ My Big Game (USA) (Disc 1).chd
              ↳ My Big Game (USA) (Disc 2).chd
```

**A game with updates or DLC** gets its own folder too, with `update` and `dlc` inside it:

```
Emulation/
  ↳ roms/
      ↳ switch/
          ↳ My Switch Game/
              ↳ My Switch Game.nsp
              ↳ update/
                  ↳ My Switch Game v1.1.nsp
              ↳ dlc/
                  ↳ My Switch Game Extra Levels.nsp
```

**BIOS files** go into the folder of the console they belong to. Keep the file names as they are:

```
Emulation/
  ↳ bios/
      ↳ psx/
          ↳ scph5501.bin
```

## 4. Check it

- [ ] `roms` and `bios` are directly inside `Emulation`, not one folder deeper.
- [ ] Each console has one folder, with a name from the table.
- [ ] Updates and DLC are inside the game's own folder.

Next: [pick a way to share it](README.md#step-2-pick-one-way-to-share-it).
