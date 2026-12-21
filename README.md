# VeltLauncher

Ultra-lightweight, zero-video Minecraft AFK & Chat client built in **two dedicated versions**—one native app for **Android** and one desktop client for **PC (Windows / macOS / Linux)**—sharing the same clean matte obsidian interface and strict Microsoft account authentication.

---

## Downloads (GitHub Releases)

Grab the latest release from the **Releases** tab:
- **Android Mobile (`VeltLauncher-Android-v1.0.0.apk`)** — Native Kotlin + Jetpack Compose app (`com.pratwhou.veltafk`). Runs 24/7 in the background via Android Foreground Service + WakeLock.
- **PC Desktop (`VeltLauncher-PC-v1.0.0.zip`)** — Lightweight Node.js client supporting both **Java Edition** (`mineflayer`) and **Bedrock Edition** (`bedrock-protocol`). Double-click `Start-VeltLauncher.bat` (Windows) or run `./start-veltafk.sh` (macOS/Linux).

---

## Versions at a Glance

| Feature | Android App (`/app`) | PC Client (`/pc`) |
| --- | --- | --- |
| **Runtime** | 100% Native Kotlin + Jetpack Compose | Node.js + Express + Socket.IO |
| **Java Edition** | Native `MCProtocolLib` (`1.21.11`) | `mineflayer` + pathfinder + auto-eat + TPS |
| **Bedrock Edition** | Edition selector ready (native RakNet engine queued) | Full live support (`bedrock-protocol` + `jsp-raknet`) |
| **Authentication** | Official Microsoft OAuth2 Device Code (cached on-device) | Official Microsoft OAuth2 Device Code (cached locally) |
| **Background AFK** | Foreground Service + WakeLock + WifiLock | Always-on local process |
| **Controls & Radar** | 2D Entity Radar, D-pad, Hotbar, Chat, Macros | 2D Terrain & Entity Map, Tap-to-Walk, Chest Clicker, Chat |

---

## Quick Start

### Android (Mobile)
1. Download `VeltLauncher-Android-v1.0.0.apk` from **Releases** and tap to install.
2. Set Android Battery Usage for **VeltLauncher** to **Unrestricted** for 24/7 AFK.
3. Add your server, select **Java Edition**, tap **Save & Connect**, and sign in with Microsoft.

### PC (Windows / macOS / Linux)
1. Download and extract `VeltLauncher-PC-v1.0.0.zip` (or `cd pc/`).
2. Make sure [Node.js LTS](https://nodejs.org/) is installed.
3. Double-click **`Start-VeltLauncher.bat`** on Windows (or run `./start-veltafk.sh` on macOS/Linux).
4. VeltLauncher automatically opens at `http://localhost:3000`.

---

## Building from Source

### Android
```bash
./gradlew assembleDebug
# Release AAB for Google Play:
./gradlew bundleRelease
```

### PC
```bash
cd pc
npm install
npm start
```
