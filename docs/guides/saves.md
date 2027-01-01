# Saves

Where your saves are now, how RomM keeps them, and what is planned for Brekitt.

> **Brekitt does not sync saves yet.** It is a planned feature. Until then, your saves stay inside each emulator on your device, so back them up yourself.

## Two kinds of saves

- **Game save:** what the game writes when you save inside it, like a memory card. It usually works in another emulator for the same console.
- **Save state:** a snapshot of the exact moment, made by the emulator. It normally only loads in the same emulator, and sometimes only in the same version.

Save inside the game when it matters. Use save states as an extra.

## What to do today

1. Look in your emulator's settings for a way to export or back up saves, or find its save folder.
2. Copy the saves to your computer now and then. Keep them **outside** `roms` and `bios`, so they don't get mixed up with your games.
3. Don't uninstall an emulator or clear its data before you do this. That can delete your saves.

## How RomM stores saves

RomM keeps saves apart from your games. They go into its own `assets` folder, sorted by person, console, game and emulator. If you followed the [RomM guide](romm.md), it looks like this:

```
Emulation/                 (your games, RomM puts no saves here)
  ↳ roms/
  ↳ bios/
RomM/
  ↳ assets/
      ↳ users/
          ↳ 557365723a31/          (you: each person has their own)
              ↳ saves/
                  ↳ snes/          (console)
                      ↳ 1/         (game, as a number)
                          ↳ snes9x/      (emulator)
                              ↳ My Game.srm
              ↳ states/
                  ↳ snes/
                      ↳ 1/
                          ↳ snes9x/
                              ↳ My Game.state
```

What this means for you:

- **All consoles work the same way.** Every console gets a folder under `saves` and one under `states`.
- **Each person has their own saves,** even for the same game.
- **Don't move or rename anything in there.** RomM remembers each save in its database, and the names and numbers must match. Add and download saves on the game's page in RomM instead.
- **Games you play in the browser** through RomM can save there too. An emulator on your Android device doesn't send its saves there by itself.

### Back up RomM

You need two things: the `assets` folder and the database. In the `RomM` folder, type:

```
docker compose exec romm-db pg_dump -U romm-user -f /tmp/romm-backup.sql romm
docker compose cp romm-db:/tmp/romm-backup.sql .
```

This puts the database in a file called `romm-backup.sql`. Then copy the whole `RomM` folder somewhere safe. On Linux, put `sudo` in front of `docker`.

## What is planned for Brekitt

This is the plan, not something you can use yet, and it may still change.

The idea: stop playing on one device and carry on from the same place on another.

- **With RomM,** saves go into RomM's own storage, shown above.
- **With SMB or FTP,** saves go into a `saves` folder beside `roms` and `bios`:

  ```
  Emulation/
    ↳ roms/
    ↳ bios/
    ↳ saves/
        ↳ console/
            ↳ gameFolder/
                ↳ <save files>
  ```

  You don't need to make it now. The login you use will need permission to write in that one folder. `roms` and `bios` can stay read only.

- **With a web server,** save sync won't work, because Brekitt can only read from it.

The rules it should follow:

- A backup is made before any save is replaced.
- If a save changed on two devices, Brekitt asks which one to keep.
- Starting a game never has to wait for the server.
- Save states are only offered to the same emulator that made them.

Some emulators keep their saves where no other app can reach them. Those can't be synced, and Brekitt will say so.
