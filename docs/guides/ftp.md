# Share your games with FTP

FTP is an older way to share files that runs almost anywhere. If you are starting fresh, [SMB](smb.md) is easier.

**You need:** your [Emulation folder](folder-setup.md), and the server and your Android device on the same home network.

> **Secure connection:** plain FTP sends your password without protection. These guides turn on the secure kind (FTPS). Use **Brekitt 0.5.4 or newer** for it, because older versions can't list files on many secure servers.

Jump to: [Windows](#windows) · [Synology NAS](#synology-nas) · [Linux](#linux) · [Add it to Brekitt](#add-it-to-brekitt) · [Something doesn't work](#something-doesnt-work)

On a Mac, use [SMB](smb.md#mac) instead. It is built in, and FTP isn't.

## Windows

This uses FileZilla **Server**, which is free. FileZilla **Client** is a different program and can't share your games.

**1. Install it**

1. Download FileZilla Server from [filezilla-project.org](https://filezilla-project.org/download.php?type=server) and run the installer.
2. Keep the suggested choices. When it asks for an administration password, make one up and write it down.
3. Open **Administer FileZilla Server**, press **Connect**, and type that password.

**2. Make a login that sees only your games**

1. Open **Server > Configure** and choose **Users**.
2. Press **Add** and call the user `brekitt`.
3. Tick the option that requires a password, and type one. Write it down.
4. Under **Mount points**, press **Add** and fill in:

   | Box | What to type |
   | --- | --- |
   | Virtual path | `/` |
   | Native path | `D:\Emulation` (where your folder is) |
   | Access mode | Read only |

5. Press **OK**.

**3. Let it through the Windows firewall**

1. Press Start, type `Allow an app through Windows Firewall` and open it.
2. Press **Change settings**, then **Allow another app**, then **Browse**.
3. Pick `filezilla-server.exe` in `C:\Program Files\FileZilla Server`. Don't pick the one with `gui` in its name.
4. Press **Add**, and make sure **Private** is ticked.

**4. Find your PC's address**

Open **Settings > Network & internet**, click your connection and look for **IPv4 address**. It looks like `192.168.1.20`. Set the network type to **Private network** there too.

Now [add it to Brekitt](#add-it-to-brekitt).

## Synology NAS

1. Put your `Emulation` folder on the NAS and make a read-only `brekitt` user, as in steps 1 and 2 of the [SMB guide](smb.md#synology-nas).
2. Open **Control Panel > File Services > FTP**.
3. Tick **Enable FTP SSL/TLS encryption service (FTPS)** and press **Apply**.

In Brekitt, the **Root folder** is `/Emulation`. Now [add it](#add-it-to-brekitt).

## Linux

These steps are for Ubuntu and Debian, with your games in `/srv/Emulation`.

1. Install the server and make a login for your games. Press Enter through the questions about names and phone numbers:

   ```
   sudo apt install vsftpd ssl-cert
   sudo adduser brekitt
   ```

2. Open the settings file with `sudo nano /etc/vsftpd.conf`. Find the line `ssl_enable=NO` and change it to `ssl_enable=YES`. Then add this at the very end:

   ```
   local_root=/srv/Emulation
   chroot_local_user=YES
   ```

   This opens your games folder and nothing else. Press Ctrl+O and Enter to save, and Ctrl+X to close.

3. Let the login read your games, then restart the server:

   ```
   sudo chmod -R a+rX /srv/Emulation
   sudo systemctl restart vsftpd
   ```

4. Type `hostname -I` to see the server's address. It is the first number.

## Add it to Brekitt

1. Open **Sources** and choose **Add Source > FTP server**.
2. Press **Find on my network** and pick your server, or type its **Address**, such as `192.168.1.20`.
3. Fill in the rest:

   | Box | What to type |
   | --- | --- |
   | Username | `brekitt` |
   | Password | The password you wrote down |
   | Secure connection (FTPS) | On |
   | Root folder | Leave empty (Synology: `/Emulation`) |

4. Press **Test connection**. When it works, press **Save**.

## Something doesn't work

| Problem | Try this |
| --- | --- |
| It signs in, but shows no folders | Update Brekitt to 0.5.4 or newer. On Windows, check the firewall step again. |
| Sign-in failed | Use the login you made for your games, not the FileZilla administration password. |
| No answer at all | Is the server awake? Are both on the same Wi-Fi, and not the guest Wi-Fi? |
| Linux: `refusing to run with writable root` | The `brekitt` user owns your Emulation folder. Give it back to your own user: `sudo chown $USER /srv/Emulation`. |
| No games show up | Check that `roms` is directly inside the folder you shared. See [the folder guide](folder-setup.md#4-check-it). |
