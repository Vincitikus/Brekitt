# Set up RomM

[RomM](https://romm.app) turns your Emulation folder into your own games website, with covers and descriptions. Brekitt uses those too. It also has a place for your saves.

**You need:** your [Emulation folder](folder-setup.md), and a computer or NAS that can run Docker. Docker is a program that runs ready-made servers, so you don't have to install all of RomM's parts yourself.

## 1. Install Docker

- **Windows or Mac:** install [Docker Desktop](https://www.docker.com/products/docker-desktop/) and open it. Leave it running.
- **Linux:** follow Docker's page for [your version](https://docs.docker.com/engine/install/).
- **Synology:** install **Container Manager** from the Package Center.

## 2. Make a RomM folder

Make a folder called `RomM` **beside** your `Emulation` folder, not inside it. It will hold RomM's settings and your saves, and those shouldn't be shared with your games.

```
D:\ (or wherever your games are)
  ↳ Emulation/
      ↳ roms/
      ↳ bios/
  ↳ RomM/
      ↳ docker-compose.yml   (you make this in step 3)
      ↳ assets/              (RomM makes this: your saves)
      ↳ config/              (RomM makes this: its settings)
```

## 3. Add the settings file

In the `RomM` folder, make a text file called `docker-compose.yml` and paste this in. On Windows, use Notepad, choose **Save as type: All files**, and check that the name doesn't end in `.txt`.

```yaml
services:
  romm:
    image: rommapp/romm:latest
    container_name: romm
    restart: unless-stopped
    environment:
      - ROMM_DB_DRIVER=postgresql
      - DB_HOST=romm-db
      - DB_PORT=5432
      - DB_NAME=romm
      - DB_USER=romm-user
      - DB_PASSWD=CHANGE-ME-1
      - ROMM_AUTH_SECRET_KEY=CHANGE-ME-2
      - HASHEOUS_API_ENABLED=true
    volumes:
      - ../Emulation:/romm/library
      - ./assets:/romm/assets
      - ./config:/romm/config
      - romm_resources:/romm/resources
      - romm_redis:/redis-data
    ports:
      - 8080:8080
    depends_on:
      romm-db:
        condition: service_healthy

  romm-db:
    image: postgres:19
    container_name: romm-db
    restart: unless-stopped
    environment:
      - POSTGRES_DB=romm
      - POSTGRES_USER=romm-user
      - POSTGRES_PASSWORD=CHANGE-ME-1
    volumes:
      - romm_database:/var/lib/postgresql
    healthcheck:
      test: ["CMD", "pg_isready", "-h", "127.0.0.1", "-U", "romm-user", "-d", "romm"]
      start_period: 30s
      interval: 10s
      retries: 5

volumes:
  romm_resources:
  romm_redis:
  romm_database:
```

Now change two things:

1. Replace `CHANGE-ME-1` with a password you make up. It is there **twice**, and both must be the same. Use only letters and numbers.
2. Replace `CHANGE-ME-2` with a long random text: 64 characters, using only the numbers 0 to 9 and the letters a to f. On Linux and Mac, `openssl rand -hex 32` makes one for you.

You won't need to type either of them again.

## 4. Start it

Open a terminal in the `RomM` folder. On Windows, right-click an empty spot in the folder and choose **Open in Terminal**. Then type:

```
docker compose up -d
```

On Linux, put `sudo` in front. The first start downloads RomM and takes a few minutes.

On a Synology, open **Container Manager > Project > Create**, pick your `RomM` folder, and use the file that is already there.

## 5. First visit

1. On the same computer, open `http://localhost:8080` in a browser. On a NAS, use its address, such as `http://192.168.1.20:8080`. If nothing shows, wait a minute and try again.
2. **Step 1 of 3** shows the consoles it found in your folder. Press **Next**.
3. **Step 2 of 3** makes your login. Pick a username and password, and write them down.
4. **Step 3 of 3** lists extra places to get covers from. You can skip it and finish.
5. Sign in, and press **Run scan**, then **Scan**. RomM now looks through your games.

Added new games later? Run the scan again.

## 6. Add it to Brekitt

**In RomM:**

1. Open **Client API Tokens** in the settings menu and press **Create**.
2. Give it a name, such as `Handheld`, leave the rest as it is, and press **Create**.
3. Choose **Pair device**. RomM shows a code and a QR code. They only work for five minutes.

**In Brekitt:**

1. Open **Sources** and choose **Add Source > RomM server**.
2. Choose **QR Code** and scan it, or choose **Pairing Code**, type the server's **Address**, such as `http://192.168.1.20:8080`, and then the code.
3. Press **Save**.

> Use the server's IP address, not `localhost`. On your handheld, `localhost` means the handheld itself. If you opened RomM as `localhost`, open it with the IP address before you make the QR code.

## Keep it up to date

In the `RomM` folder, type:

```
docker compose pull
docker compose up -d
```

Make a [backup](saves.md#back-up-romm) first.

## Something doesn't work

| Problem | Try this |
| --- | --- |
| The page doesn't open | Is Docker running? Type `docker compose ps` in the `RomM` folder. Both lines should say `Up`. |
| It opens on the server but not on your handheld | Are both on the same Wi-Fi? On Windows, set your network to **Private** and allow Docker through the firewall. |
| No consoles are found | `Emulation` and `RomM` must be side by side, and `roms` directly inside `Emulation`. |
| The pairing code is wrong or expired | It lasts five minutes and works once. Choose **Regenerate token** in RomM for a new one. |
| Port 8080 is taken | Change `8080:8080` to `8081:8080`, start it again, and use `8081` in the address. |
