# TodoList

[English](README.md) · [Español](README.es.md)

Native Android app for a **shared shopping list and more optional lists**, storing its data on a self-hosted HTTP server.

- Kotlin + Jetpack Compose (Material 3)
- `applicationId` / `namespace`: `iecxiv.todolist`
- `minSdk` 26 · `targetSdk` 34

## Features

- Multiple lists as tabs: add, remove, **rename** and **reorder**.
- Remembers the last open tab and returns to it when the app is reopened.
- Bottom **+** button to add items (the sheet stays open so you can add several in a row).
- Items can have **sub-items** (one level), with a checked-children counter.
- Drag-to-reorder with **autoscroll** at the top and bottom edges.
- Works offline (local copy) and syncs with the server.
- Connection configurable in Settings:
  - no authentication,
  - basic authentication (user and password),
  - custom HTTP headers (e.g. `Authorization: Bearer TOKEN`).
- Editable app title (stored on the device only).
- Light/dark theme and dynamic colors on Android 12+.

## Build the app

1. Open the project folder in Android Studio (JDK 17).
2. Wait for the Gradle sync (AGP 8.5.2, Gradle 8.7, Kotlin 1.9.24, Compose BOM 2024.06.00).
3. Run the `app` module, or from a terminal:

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. The Gradle wrapper (`gradlew`, `gradle-wrapper.jar`) must be present; generate it with `gradle wrapper` or from Android Studio if it is missing.

## Server

Located in `server/server.py`. It only needs Python 3, with no dependencies.

### Quick test

```bash
cd server
DATA_FILE=./data.json PORT=8787 python3 server.py
curl http://localhost:8787/health
```

### Install with systemd

```bash
sudo useradd -r -s /usr/sbin/nologin todolist
sudo mkdir -p /opt/iecxiv-todolist
sudo cp server/server.py /opt/iecxiv-todolist/
sudo cp server/iecxiv-todolist.service /etc/systemd/system/
sudo nano /etc/systemd/system/iecxiv-todolist.service   # configure authentication
sudo systemctl daemon-reload
sudo systemctl enable --now iecxiv-todolist
```

### Environment variables

| Variable | Default | Description |
|---|---|---|
| `HOST` | `0.0.0.0` | Listen interface |
| `PORT` | `8787` | Port |
| `DATA_FILE` | `/var/lib/iecxiv-todolist/data.json` | Data file |
| `BASIC_USER` / `BASIC_PASS` | — | Basic authentication |
| `TOKEN` | — | `Authorization: Bearer <TOKEN>` |
| `HEADER_NAME` / `HEADER_VALUE` | — | Custom header (e.g. `X-Api-Key`) |

If several methods are enabled, any one of them is enough. If none is enabled, access is open: use that only on a trusted network.

### HTTPS

To use a token or password outside your local network, put the server behind a reverse proxy with HTTPS. Caddy example:

```
list.example.com {
    reverse_proxy 127.0.0.1:8787
}
```

The app uses the scheme of the configured URL (`http://` or `https://`). With self-signed certificates, Android will reject the connection unless the CA is installed on the device.

### Platform guides

Step-by-step server setup (no authentication, basic authentication or Bearer token):

- [Synology (Container Manager)](SYNOLOGY.md)
- [Proxmox (LXC container)](PROXMOX.md)

### API

| Method | Path | Description |
|---|---|---|
| `GET` | `/health` | Health check (no authentication) |
| `GET` | `/api/state` | Returns the full state |
| `POST` | `/api/sync` | Sends the local state; the server merges it and returns the result |

## Sync

Every list and item has an `id`, an `upd` timestamp and a `del` deletion flag. On sync, the server merges by `id` and the most recent change of each entity wins. Deletions are kept as tombstones for 30 days.

The app syncs 0.5 s after each change and every 15 s while open. Device clocks must be accurate for the merge to behave correctly.

## Project layout

```
app/src/main/java/iecxiv/todolist/
├── MainActivity.kt   # Activity and sync loop
├── MainVM.kt         # State and operations
├── Models.kt         # Data model, JSON and merge
├── Store.kt          # Local persistence and connection settings
├── Api.kt            # HTTP client
├── Ui.kt             # Main screen, tabs and settings
├── ItemsUi.kt        # Item list and sub-items
├── Prefs.kt          # App title
└── Theme.kt
server/
├── server.py
└── iecxiv-todolist.service
```

## Backup

Just copy the file set in `DATA_FILE`.

## License

Released under the [MIT License](LICENSE).
