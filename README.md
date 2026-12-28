<p align="center">
  <img src="docs/tellerium/logo.png" width="128" alt="Ghee Launcher logo">
</p>

<h1 align="center">Ghee Launcher</h1>

<p align="center">
  A liquid-glass iOS 27 home screen for Android.<br>
  <a href="https://github.com/Tarunbuilds0151/tellerium-v2/actions"><img src="https://img.shields.io/github/actions/workflow/status/Tarunbuilds0151/tellerium-v2/ci.yml?branch=main&label=CI%20build" alt="CI build"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
</p>

**Ghee Launcher** is an iOS 27 liquid-glass Android launcher built on [Folio](https://github.com/McCal-Codes/folio) and Tellerium. It brings warm Titanium Dunes artwork, squircle glass icons, spring touch physics, a floating bottom glass dock, an interactive iOS 27 Control Center, and a clean full-screen liquid-glass App Library.

<p align="center">
  <img src="docs/tellerium/screenshots/home.jpg" width="160" alt="Home screen with glass icons, widgets and liquid dock">
  <img src="docs/tellerium/screenshots/now-playing.jpg" width="160" alt="Status pill showing the music player">
  <img src="docs/tellerium/screenshots/control-center.jpg" width="160" alt="Control Center">
  <img src="docs/tellerium/screenshots/app-library.jpg" width="160" alt="App Library with liquid-glass category cards">
</p>

## What's inside

- **iOS 27 Home screen layout** with the warm Titanium Dunes wallpaper, 2×2 Weather and Calendar widgets, 4×4 squircle app grid, centered Search pill, and floating 4-slot liquid-glass bottom dock.
- **Liquid-glass icons & spring physics.** Icons, widgets, folders, and Control Center tiles squish and lean under your finger and spring back with glossy top-left specular rims.
- **Top status bar & Control Center.** Clean top status bar (4-bar cellular signal, Wi-Fi arc, solid battery capsule) with 2-column iOS 27 liquid-glass Control Center (Quick Share, Now Playing card, Brightness/Volume sliders, and 2×3 quick toggles).
- **Full-bleed liquid-glass App Library.** Top centered Search pill and translucent liquid-glass category tiles with crisp labels and zero extra chrome.
- **Style codes & easy on battery.** Settings › General › Backup › Style Code lets you share your look in one line; animations throttle at low rates and respect Battery Saver.

## Install

1. Download the latest APK from [GitHub Actions](https://github.com/Tarunbuilds0151/tellerium-v2/actions) (`tellerium-ios27-debug-apk`) or [Releases](https://github.com/Tarunbuilds0151/tellerium-v2/releases/latest).
2. Install the APK and choose **Ghee Launcher** as your Home app.
3. Coming from Folio or Tellerium? Export a layout backup and import it in **Settings › General › Backup**.

Updates check through **Settings › General › Software Update** and install over the top so your layout stays intact.

## Quick Toggles (experimental)

Android restricts normal apps from directly toggling Wi-Fi, mobile data, or airplane mode, so Control Center opens Android's system panels by default. **Settings › General › Quick Toggles** optionally supports Wireless debugging pairing or Shizuku for direct toggles (off by default).

## Building it yourself

```sh
./gradlew :app:assembleDebug
```

Needs JDK 17 and Android SDK (platform 37 / `targetSdk = 36`). Release builds can use `./gradlew :app:assembleRelease` with `FOLIO_RELEASE_*` signing variables in `app/build.gradle.kts`. Upstream modification rules are documented in [MOD.md](MOD.md).

## Credits

Built on [Folio](https://github.com/McCal-Codes/folio) by McCal (MIT) and Tellerium.
Quick Toggles use [libadb-android](https://github.com/MuntashirAkon/libadb-android) (Apache-2.0), Conscrypt (Apache-2.0), and BouncyCastle (MIT); Shizuku support uses [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) (Apache-2.0).
Other third-party notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
