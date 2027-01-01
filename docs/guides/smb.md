# Share your games with SMB

SMB is normal Windows file sharing. Windows, Macs and NAS boxes all have it built in, so this is the quickest way to start.

**You need:** your [Emulation folder](folder-setup.md), and the server and your Android device on the same home network.

Jump to: [Windows](#windows) · [Mac](#mac) · [Synology NAS](#synology-nas) · [Linux](#linux) · [Add it to Brekitt](#add-it-to-brekitt) · [Something doesn't work](#something-doesnt-work)

## Windows

**1. Make a login just for your games**

1. Open **Settings > Accounts > Other users** and choose **Add account**.
2. Choose **I don't have this person's sign-in information**, then **Add a user without a Microsoft account**.
3. Call it `brekitt` and give it a password. Write it down.

**2. Share the folder**

1. Right-click your `Emulation` folder. On Windows 11, choose **Show more options** first.
2. Choose **Give access to > Specific people**.
3. Pick `brekitt` from the list and press **Add**. Leave it on **Read**.
4. Press **Share**, then **Done**.

**3. Let your home network see it**

1. Open **Settings > Network & internet** and click your connection (Wi-Fi or Ethernet).
2. Set the network type to **Private network**. Only do this at home.

**4. Find your PC's address**

On that same page, look for **IPv4 address**. It looks like `192.168.1.20`.

Your share name is `Emulation`. Now [add it to Brekitt](#add-it-to-brekitt).

> Your PC must be awake while games download. You can change when it sleeps in **Settings > System > Power**.

## Mac

1. Open **System Settings > Users & Groups > Add User**. Choose **Sharing Only**, call it `brekitt` and give it a password.
2. Open **System Settings > General > Sharing**. Turn on **File Sharing** and press the **(i)** beside it.
3. Press **+** under Shared Folders and pick your `Emulation` folder.
4. Press **+** under Users, add `brekitt`, and set it to **Read Only**.
5. Press **Options**. Turn on **Share files and folders using SMB**. If `brekitt` is in the list there, tick it and type its password.
6. Your Mac's address is in **System Settings > Network**, under your connection's **Details**.

Your share name is `Emulation`. Now [add it to Brekitt](#add-it-to-brekitt).

## Synology NAS

Other NAS brands have the same steps under slightly different names.

1. Open **Control Panel > Shared Folder** and create one called `Emulation`. Put your `roms` and `bios` folders inside it.
2. Open **Control Panel > User & Group** and create a user called `brekitt`. Give it **Read Only** on `Emulation` and nothing else.
3. Open **Control Panel > File Services > SMB** and tick **Enable SMB service**.
4. The NAS address is in **Control Panel > Network > Network Interface**.

Your share name is `Emulation`. Now [add it to Brekitt](#add-it-to-brekitt).

## Linux

These steps are for Ubuntu and Debian, with your games in `/srv/Emulation`.

1. Install Samba and make a login for your games:

   ```
   sudo apt install samba
   sudo useradd -M -s /usr/sbin/nologin brekitt
   sudo smbpasswd -a brekitt
   ```

   The last line asks for a new password. Write it down.

2. Open the settings file with `sudo nano /etc/samba/smb.conf` and add this at the very end:

   ```
   [Emulation]
     path = /srv/Emulation
     read only = yes
     valid users = brekitt
   ```

   Press Ctrl+O and Enter to save, and Ctrl+X to close.

3. Let the login read your games, then restart Samba:

   ```
   sudo chmod -R a+rX /srv/Emulation
   sudo systemctl restart smbd
   ```

4. Type `hostname -I` to see the server's address. It is the first number.

Your share name is `Emulation`.

## Add it to Brekitt

1. Open **Sources** and choose **Add Source > Network share (SMB)**.
2. Press **Find on my network** and pick your server, or type its **Address**, such as `192.168.1.20`.
3. Fill in the rest:

   | Box | What to type |
   | --- | --- |
   | Share name | `Emulation` |
   | Username | `brekitt` |
   | Password | The password you wrote down |
   | Domain or workgroup | Leave empty |
   | Root folder | Leave empty |

4. Press **Test connection**. When it works, press **Save**.

## Something doesn't work

| Problem | Try this |
| --- | --- |
| Sign-in failed | Type the password again. On Windows, a PIN doesn't work here, only the account's password. |
| Share not found | The share name is the name of the shared folder, without the path: `Emulation`, not `D:\Emulation`. |
| Access denied | Share the folder with the `brekitt` user again, with **Read**. |
| No answer at all | Is the server awake? Are both on the same Wi-Fi, and not the guest Wi-Fi? On Windows, is the network set to **Private**? |
| It worked yesterday | The server's address may have changed. Look it up again, and reserve it in your router's settings so it stays the same. |
| No games show up | Check that `roms` is directly inside the shared folder. See [the folder guide](folder-setup.md#4-check-it). |
