# ZeekrUnleashed

[![Latest release](https://img.shields.io/github/v/release/danielnzlz01/zeekr-unleashed?label=version&sort=semver)](https://github.com/danielnzlz01/zeekr-unleashed/releases/latest) · [⬇ Download Latest APK](https://github.com/danielnzlz01/zeekr-unleashed/releases/latest) · [🧪 Rolling Dev Builds](https://github.com/danielnzlz01/zeekr-unleashed/releases/tag/dev-latest) · [Companion Car App (`ZeekrUnleashed Car`)](https://github.com/danielnzlz01/zeekr-unleashed-car) · [Feature Guide](docs/FORK_FEATURES.md)

**ZeekrUnleashed** is the power-user Android companion suite for Zeekr vehicles (built and daily-driven on a **Zeekr 7X**, with full overseas EU / LATAM / SEA / ME cloud support). Built on top of [`borconi/openzeekr`](https://github.com/borconi/openzeekr) and designed to pair seamlessly over **Bluetooth RFCOMM**, **Wi-Fi**, and **`ntfy`** with [**ZeekrUnleashed Car**](https://github.com/danielnzlz01/zeekr-unleashed-car) running on the vehicle head unit.

> **Disclaimer:** Independent, unofficial third-party open-source project. Not affiliated with or endorsed by ZEEKR, Geely, or ECARX. Use only with vehicles and accounts you own or are authorized to access.

---

## What ZeekrUnleashed Unlocks Beyond Stock & Upstream

### 🎙️ Jarvis AI Voice Assistant (Gemini-Powered)
- **Hands-free multi-command vehicle control** via your own Google AI Studio Gemini API key — trigger from the app, Quick Settings tile, standalone **`Jarvis`** launcher APK (`Hey Google, open Jarvis`), or directly from the **car's cabin microphone** via `ZeekrUnleashed Car`.
- Chains multiple commands in one sentence (climate, seats, windows, sunroof shade, drive profiles, Sentry, Valet, trunk with Park confirmation) with spoken TTS feedback routed cleanly over car navigation guidance audio.

### 🚘 Hybrid Live Car + Cloud Telemetry & Controls
- **Bluetooth-first local link + `ntfy` remote fallback + Zeekr Cloud** fused into one unified **Telemetry** tab and foldable glance pane.
- **Direct 7X car-side controls & synced Drive Profiles** (Comfort / Sport / Custom steering, suspension, regen, brake assist, windows, mirrors, sunshade) pushed directly to the head unit.
- **Command Confirmation Tracker** verifying remote commands actually took effect.

### 🕶️ Windshield AR-HUD & Radxa Bridge
- Full **BT HUD (Radxa)** and **Mirror HUD** preset manager with live geometry, scale, crop, day/night boost, and codec/bitrate controls.
- **Offline-first Radxa Wi-Fi bridge** with 2-button offline OTA updates for `radxa-bt-hud-arm64` pulled straight from [`zeekr-unleashed-car`](https://github.com/danielnzlz01/zeekr-unleashed-car) releases.

### 🛡️ ParkGate, Valet Mode & Sentry Deterrence
- **ParkGate & Valet Mode:** Geofenced handover anchor, speed/odometer/door monitoring, live Valet alerts while someone else drives your car, and Guest Drive detection.
- **BT Auto-Sentry + Trusted Areas:** Automatically arms Sentry outside trusted geofences, confirms offline standby over BT/HUD, and respects manual OFF overrides.
- **Sentry `ntfy` Bridge + Custom Exterior Audio:** Instant photo snapshots pushed straight to your phone and auto-exported to `DCIM/Sentry`, custom WAV deterrence uploads to the car's exterior speaker, and direct **BT Car USB dashcam video browsing & ±10s/20s/30s clip trimming** exported to `Movies/ZeekrUnleashed`.
- **ZUE2 End-to-End Encryption & Safety Interlocks:** All remote `ntfy` commands, telemetry replies, Sentry/USB photos, and custom WAV audio are authenticated & encrypted with **AES-256-GCM (`ZUE2`)** using a per-car 256-bit key auto-bootstrapped over local Bluetooth (or QR `?k=`), backed by parked-only remote entry, 30s freshness windows, and tamper alerting.

### ☀️ Smart Automations & Energy Trackers
- **Auto-Sunshade:** GPS-aware solar elevation + MET Norway/cloudy-sky mid-drive weather watch, covered-zone protection, and manual override respect.
- **Cabin Overheat Protection + Rain Guard:** Automatically vents or cools hot cabins while checking live precipitation forecasts so windows never open in the rain.
- **Smart Climate Hold**, **Parked Drain Tracker**, **Trip & Charging Logs**, and a **Personalized EV Range Model** with frequent-place detection.

### 📍 Location Tab v2, Companion Modules & Quality-of-Life
- Interactive map with **heading-aware 3D car sprite** matching your vehicle's real paint color, live breadcrumb trail, automatic **Last Drive** A-to-B route fitting, 4-camera **Park Memo** photos saved to `DCIM/ZeekrParking`, and weather overlay.
- **Wear OS Companion (`:wear`):** Wrist tiles and quick **Jarvis** voice trigger paired with your phone app.
- **Android Auto Enhancement (`:aa`):** Streamlined head-unit AA helper with silent certificate maintenance.
- **Share-Sheet Integrations:** **Send-to-Car** (share any Google Maps pin straight to car navigation) and **Trip / Battery Estimator** from shared routes.
- **Lock-Screen Volume Force-Unlock:** Optional secure-lock volume combo (`VOL+` + `VOL-`) for emergency BLE unlock without unlocking the phone.
- **Grouped Lock/Climate/Security Widgets** with **automatic post-update recovery**, **Quick Settings Tiles**, **Pocket Guard** confirmation dialogs, **English / Spanish** in-app language switcher, **1-tap 3D Car Asset Pack** downloader, **In-App OTA Updater** (Stable + `dev-latest`), **Dev Bridge** (1-tap GitHub debug bundle upload & rolling dev installer), and **Full Backup & Restore** (local / Google Drive covering automations, Trusted Areas, trackers, theme/units, app language, `ntfy` + E2E key, Jarvis key, and Dev Bridge PAT).

---

## Installation & Setup

1. **Install the APK** from [Releases](https://github.com/danielnzlz01/zeekr-unleashed/releases/latest) (or [dev-latest](https://github.com/danielnzlz01/zeekr-unleashed/releases/tag/dev-latest) for bleeding-edge builds).
   - Package ID: `com.zeekrunleashed.app` (installs cleanly side-by-side alongside upstream `com.openzeekr.app`).
2. **Bring your own Zeekr keys:** No Zeekr credentials or secrets are ever shipped in this repository. Import your `secrets.json` in **Settings → Account** (see [`FORK_SETUP.md`](FORK_SETUP.md) for details).
   - **Recommended:** Create a secondary Zeekr account, share your vehicle to it, and sign into ZeekrUnleashed with that account so you aren't logged out of the official app.
3. **Optional — Pair with `ZeekrUnleashed Car`:** Scan the QR code in **Security → Sentry Camera Alerts (`ntfy`)** to enable instant Bluetooth RFCOMM + E2E-encrypted `ntfy` car sync, live ECARX telemetry, USB clip browsing, Park Photos, and car-mic Jarvis.
4. **Optional — 3D Car Renders:** Open **Settings → Appearance → Download 3D pack** once to fetch animated 3D renders (`filesDir/cars/`, preserved across updates).

---

## Building from Source

```bash
./gradlew :app:assembleDebug
./gradlew verifyTest :app:lintDebug
```

See [`FORK_SETUP.md`](FORK_SETUP.md) for CI signing secrets, automated upstream syncing from `borconi/openzeekr`, and release tagging.

---

## Credits & License

- **Upstream Foundation:** Built on [**OpenZeekr**](https://github.com/borconi/openzeekr) by **borconi** (MIT License). All upstream improvements are continuously synced via automated workflows.
- **Companion Head-Unit App:** Pairs with [**ZeekrUnleashed Car**](https://github.com/danielnzlz01/zeekr-unleashed-car) (based on [Zeekr Shortcut](https://github.com/dts88/zeekr-shortcut-car) by **dts88**).
- **License:** MIT — see [`LICENSE`](LICENSE). Provided as-is without warranty.
