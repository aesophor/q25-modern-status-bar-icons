# Development

How to build the module, change the icons, and how it works inside SystemUI.

## Project layout

| Path | What |
|---|---|
| `xposed/` | The module: `src/` (Java), `stubs/` (Xposed API stubs for compiling), `build.sh`, manifest |
| `bars/`, `wifi/`, `net_4g.png`, `empty.png` | Icon PNGs, bundled into the APK at build time |
| `render.py`, `render_wifi.py`, `render_4g.py` | Scripts that render those PNGs |
| `install.sh` | Builds, installs over adb, restarts SystemUI |
| `fonts/` | Your own fonts (not committed): battery font, and Roboto for the "4G" label |
| `legacy-overlays/` | Older root-only approach with runtime resource overlays (icons only) |
| `doc/` | Screenshots and this file |

## Build

Needs:
- the Android SDK, with build-tools and `platforms;android-34` or newer;
- JDK 17 or newer;
- `zip`.

There is no Gradle.

```sh
./xposed/build.sh            # output: xposed/build/q25-modern-status-bar-icons.apk
```

The script finds the SDK through `ANDROID_HOME` or the usual install locations, and uses the JDK in `JAVA_HOME` or on PATH. Settings can also go in a `local.env` file in the repository root (not committed):

```sh
ANDROID_HOME=/path/to/android/sdk
JAVA_HOME=/path/to/jdk17
KEYSTORE=/path/to/your.keystore   # signing key; without it, xposed/debug.keystore is generated
KEY_ALIAS=yourkey
KS_PASS=...
KEY_PASS=...
BATTERY_FONT=/path/to/font.otf     # optional, see below
```

Keep using the same signing key. Android won't install an update signed with a different key over the old one.

### Battery font

No font is included. By default, the battery number uses the phone's `sans-serif-condensed` bold. For the iOS look, supply a condensed bold font you have the rights to use: set `BATTERY_FONT`, or put it at `fonts/battery.otf` or `fonts/battery.ttf`. The build bundles it into the APK.

### Release build vs. Apple font build

```sh
# Release (for sharing): no font bundled, the battery uses the phone's condensed bold
NO_FONT=1 ./xposed/build.sh

# Personal (iOS look): bundles Apple's SF UI Text Condensed Bold. Never share this APK.
BATTERY_FONT="$PWD/fonts/SFUITextCondensed-Bold.otf" ./xposed/build.sh
```

Apple's license doesn't allow redistributing SF fonts, so only publish APKs built with `NO_FONT=1`. Iconify ships the font in its APK: extract it from `assets/Fonts/SFUITextCondensed-Bold.otf`.

## Install a development build

```sh
./install.sh
```

This builds the APK, installs it over adb (always with `--no-incremental`), and restarts SystemUI. The restart needs root for the adb shell; without it, reboot the phone. Keep `--no-incremental` if you install by hand: an incremental install can fail halfway and make Android uninstall the app.

Check that the module loaded:

```sh
adb logcat -d | grep Q25SignalBars
```

The `hooked ...` line should show `=1` for every hook, and `battery.<init>=2`. A `0` means that class or method wasn't found on your SystemUI.

## Customize

The icons are PNGs rendered by the Python scripts at exact on-screen pixel size, so they stay sharp. Rendering needs Python 3 and Pillow.

| What | Command | Notes |
|---|---|---|
| Signal bars | `python3 render.py bars --icon 21` | Also `--left`, `--right`, `--height`, `--gap`, `--radius` (dp) |
| Wi-Fi | `python3 render_wifi.py wifi --icon 17 --gap 1.4` | Also `--height`, `--span`, `--stroke` |
| "4G" label | `python3 render_4g.py net_4g.png --cap-px 14` | Needs the phone's font: `adb pull /system/fonts/Roboto-Regular.ttf fonts/` |
| Screen density | `--density 208` on `render.py` and `render_wifi.py` | Your screen's dpi: `adb shell wm density` |

Then rebuild. If you changed `--icon`, pass the same size to the build: `SIGNAL_DP=21 WIFI_DP=17 ./xposed/build.sh`. The battery size is `BATTERY_W` × `BATTERY_H` (default 30 × 25 dp).

## How it works

- **Icons:** hooks `ResourcesImpl.loadDrawable`. When SystemUI loads a known icon by name (e.g. `ic_signal_cellular_3_4_bar`, `ic_wifi_signal_2`), the module returns the PNG bundled in the APK, or an empty drawable for hidden icons. Other apps' resources are never touched.
- **Sizes:** sets `SignalDrawable.mIntrinsicSize` after its constructor, and the size of the Wi-Fi `ImageView` in `StatusBarWifiView`.
- **"4G" label:** after each `StatusBarMobileView` update, hides the corner type icon and the activity arrows. If MTK isn't showing its own label left of the bars, the module shows the matching one there.
- **Battery:** puts its own drawable (`IOS16Battery`) into each `BatteryMeterView`, updates it from `BatteryControllerImpl`, follows the status bar's light/dark colors, and turns the separate percentage off.

Every hook catches its own errors. If a system update renames something, that part stays stock and a line is logged.

## legacy-overlays/

An earlier, Xposed-free approach that covers the icons only. It uses fabricated runtime resource overlays, re-created at every boot by a KernelSU boot script, and needs root. Kept for reference; see the comments in `legacy-overlays/apply.sh`.
