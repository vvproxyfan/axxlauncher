# AxxLauncher

**The launcher that feels rich!**

A minimal, ad-free Android launcher built around a coded home screen. The home
screen is a local HTML/CSS/JS canvas, powered by the small `Axx` JavaScript API.

- [Download the latest debug build](https://github.com/vvproxyfan/axxlauncher/releases/latest)
- [Project site](https://vvproxyfan.github.io/axxlauncher-site/)
- [Community coded homes](https://vvproxyfan.github.io/axxlauncher-homes/)

AxxLauncher is a modified fork of Olauncher. See [NOTICE](NOTICE) for upstream
credit and license details.

## Features

- Coded home screen with HTML, CSS, and JavaScript
- `Axx` API for device state, installed apps, launching apps, opening settings,
  locking the device, toasts, URLs, and persistent string data
- App drawer, search, folders, clock styles, themes, and gesture controls
- Local-only page: no network access from the coded home
- Android 7.0+ (`minSdk 24`), target SDK 36

## Build

Requirements: JDK 17, Android SDK 36, and a working Android build environment.

```sh
./gradlew :app:assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The debug build uses the application ID `app.axx.launcher.debug`. Release builds
use `app.axx.launcher`.

## Coded home docs

- [Coded Home API documentation](https://vvproxyfan.github.io/axxlauncher-widget-api/)
- [Raw API.txt](https://vvproxyfan.github.io/axxlauncher-widget-api/API.txt)
- [Coded Home API repository](https://github.com/vvproxyfan/axxlauncher-widget-api)

## Community homes

Browse, download, and share coded home screens in
[Axx Homes](https://vvproxyfan.github.io/axxlauncher-homes/). Each home is a
single HTML file you can paste into the launcher.

## License and credits

AxxLauncher is licensed under the GNU General Public License v3.0. See
[LICENSE](LICENSE).

Based on [Olauncher](https://github.com/tanujnotes/Olauncher) by Tanuj Notes.
This fork is not affiliated with the original project.
