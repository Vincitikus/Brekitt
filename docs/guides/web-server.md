# Share your games with a web server

A web server shows your Emulation folder as a simple page with a list of files. Brekitt reads that page, and so can any browser.

**You need:** your [Emulation folder](folder-setup.md), and the server and your Android device on the same home network.

> **Everyone on your Wi-Fi can open this page,** unless you add a password. Use it only at home, and only share the `Emulation` folder.

Jump to: [Windows and Mac](#windows-and-mac) · [Linux](#linux) · [Check it in a browser](#check-it-in-a-browser) · [Add it to Brekitt](#add-it-to-brekitt) · [Something doesn't work](#something-doesnt-work)

## Windows and Mac

This uses Simple Web Server, a free app with buttons and no settings files.

1. Download it from [simplewebserver.org](https://simplewebserver.org/) and install it.
2. Open it and press **New Server**.
3. Fill in:

   | Option | What to choose |
   | --- | --- |
   | Folder path | Your `Emulation` folder |
   | Port | `8080` |
   | Accessible on local network | On |
   | Show directory listing | On |

4. For a password, find **Enable HTTP Basic authentication**, turn it on, and make up a username and password.
5. Press **Create Server**. If Windows or your Mac asks whether to allow connections, allow them for private networks.
6. The app now shows its **Web server URLs**. Write down the one that starts with `http://192.168` or `http://10.`.

The app must stay open while you download.

## Linux

These steps use Caddy on Ubuntu or Debian, with your games in `/srv/Emulation`.

1. Install it:

   ```
   sudo apt install caddy
   ```

2. Open its settings with `sudo nano /etc/caddy/Caddyfile`, delete what is there, and put this in:

   ```
   :8080 {
   	root * /srv/Emulation
   	file_server browse
   }
   ```

   Press Ctrl+O and Enter to save, and Ctrl+X to close.

3. Let it read your games, then restart it:

   ```
   sudo chmod -R a+rX /srv/Emulation
   sudo systemctl restart caddy
   ```

4. Type `hostname -I` to see the server's address. It is the first number.

## Check it in a browser

On your phone, open the address with the port, such as `http://192.168.1.20:8080`. You should see `bios` and `roms`. If you do, Brekitt will see them too.

## Add it to Brekitt

1. Open **Sources** and choose **Add Source > Web folder (HTTP)**.
2. Type the same **Address**, such as `http://192.168.1.20:8080`.
3. If you set a username and password, type them in. If not, leave them empty.
4. Press **Test connection**. When it works, press **Save**.

## Something doesn't work

| Problem | Try this |
| --- | --- |
| The page doesn't open on your phone | Is the server running and awake? Are both on the same Wi-Fi, and not the guest Wi-Fi? Did you type the port, `:8080`? |
| The page opens but shows no list | Turn on **Show directory listing**, and make sure there is no `index.html` in your Emulation folder. |
| One game is missing or won't download | Take the `#` out of its file name. Web addresses give that sign another meaning. |
| No games show up | Check that `roms` is on the first page you see. See [the folder guide](folder-setup.md#4-check-it). |
| Port 8080 is taken | Use another number, such as `8081`, on the server and in Brekitt. |
