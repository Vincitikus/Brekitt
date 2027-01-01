# Server guides

Keep your games on a computer or NAS at home, and let Brekitt download them to your handheld, phone or TV box. You don't need any server experience. Pick one guide, follow it from top to bottom, and you are done.

## Step 1: make the Emulation folder

Every guide uses the same folder, so start here: **[Set up your Emulation folder](folder-setup.md)**.

```
Emulation/
  ↳ roms/
      ↳ snes/
      ↳ ps2/
      ↳ switch/
  ↳ bios/
      ↳ ps2/
```

## Step 2: pick one way to share it

| Pick this | If you | How hard |
| --- | --- | --- |
| [Network share (SMB)](smb.md) | Have a Windows PC, a Mac or a NAS and want the quickest start | Easy |
| [RomM](romm.md) | Want a website for your library too, with covers and a place for your saves | Medium |
| [FTP server](ftp.md) | Already use FTP, or SMB doesn't work on your network | Medium |
| [Web server](web-server.md) | Want something very simple that any browser can open too | Easy |

**Not sure? Start with [SMB](smb.md).** Windows, Macs and most NAS boxes already have it built in. You can add RomM later and keep the same folder.

## Step 3: know where your saves are

[Saves](saves.md) explains where your saves live today, how RomM stores them, and what is planned for Brekitt.

## Words used in these guides

- **Server:** the computer or NAS that holds your games. A normal PC is fine.
- **IP address:** the server's number on your home network, such as `192.168.1.20`.
- **Port:** a number after the address that says which program to talk to, such as the `8080` in `192.168.1.20:8080`.
- **Source:** what Brekitt calls a place your games come from. You can add several.

## Stay safe

- **Keep it at home.** Don't open ports on your router for any of these servers. To reach your games from outside, use a private network app (VPN) such as Tailscale or WireGuard.
- **Read only is enough.** Brekitt only needs to read your Emulation folder, so the guides never give it permission to change or delete anything there.
- **Use a separate login** for your games, not the password you use for everything else.
- **Use your own games.** Only add games and BIOS files you copied from things you own.
