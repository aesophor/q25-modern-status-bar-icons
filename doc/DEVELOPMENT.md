# Development

How to build, change, test and release the module, and how it works inside SystemUI. State of this document: version 1.1.3, tested on BenOS (Android 14, 720x720, 208 dpi).

**Quick start** (phone connected with USB debugging):

```sh
./install.sh                                # build, install, restart SystemUI
adb logcat -d | grep Q25SignalBars          # check that every hook was found
```

- [Build](#build) · [Install](#install-a-development-build) · [Customize](#customize) · [Test](#test) · [Release](#release)
- [How it works](#how-it-works) · [Pitfalls](#pitfalls) · [After a system update](#after-a-system-update) · [If SystemUI keeps crashing](#if-systemui-keeps-crashing)

## Project layout

| Path | What |
|---|---|
| `xposed/` | The module: `src/` (Java), `stubs/` (Xposed API stubs for compiling), `build.sh`, manifest |
| `bars/`, `wifi/`, `status/`, `labels/` | Icon PNGs, bundled into the APK at build time |
| `empty.png` | Blank icon for `legacy-overlays/` |
| `render.py`, `render_wifi.py`, `render_labels.py`, `render_status.py` | Scripts that render those PNGs |
| `make_digits_font.py` | Makes the small digits-only font for the battery |
| `install.sh` | Builds, installs over adb, restarts SystemUI |
| `fonts/` | Your own fonts (not committed): battery font, and Google Sans Flex for rendering the network labels |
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

The script finds the SDK through `ANDROID_HOME` or the usual install locations, and uses the JDK in `JAVA_HOME` or on PATH. Settings can also go in a `local.env` file in the repository root (not committed). A variable set on the command line goes before the one in `local.env`:

```sh
ANDROID_HOME=/path/to/android/sdk
JAVA_HOME=/path/to/jdk17
KEYSTORE=/path/to/your.keystore   # signing key; without it, xposed/debug.keystore is generated
KEY_ALIAS=yourkey
KS_PASS=...
KEY_PASS=...
BATTERY_FONT=/path/to/font.ttf             # optional, see below
BATTERY_FONT_LICENSE=/path/to/license.txt  # optional, see below
```

Keep using the same signing key. Android won't install an update signed with a different key over the old one. **Back up the keystore and `local.env`**: they are not in the repository, and a lost key can't be recreated.

### Battery font

No font is included in the repository. By default, the battery number uses the phone's `sans-serif-condensed` bold. For another look, supply a font you have the rights to use: set `BATTERY_FONT`, or put it at `fonts/battery.otf` or `fonts/battery.ttf`. The build bundles it into the APK.

### With or without a bundled font

```sh
# No font bundled, the battery uses the phone's condensed bold
NO_FONT=1 ./xposed/build.sh

# Release, Android 17 look: bundles Google Sans Flex (rounded digits)
BATTERY_FONT="$PWD/fonts/GoogleSansFlex-digits.ttf" \
BATTERY_FONT_LICENSE="$PWD/fonts/GoogleSansFlex-OFL.txt" ./xposed/build.sh
```

Google Sans Flex is under the SIL Open Font License. To set it up on a new computer:

1. From [google/fonts](https://github.com/google/fonts/tree/main/ofl/googlesansflex), save the `.ttf` as `fonts/GoogleSansFlex.ttf` and `OFL.txt` as `fonts/GoogleSansFlex-OFL.txt`.
2. Run `pip install fonttools`, then `python3 make_digits_font.py`. This writes `fonts/GoogleSansFlex-digits.ttf` (about 4 KB).

If you share an APK that contains the font, include its license text: `BATTERY_FONT_LICENSE` puts it in the APK. With `NO_FONT=1` there is nothing to include.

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
| Signal bars | `python3 render.py bars --icon 21` | Also `--right`, `--bar`, `--gap`, `--height` (screen px), `--first`, `--dim` |
| Wi-Fi | `python3 render_wifi.py wifi --icon 21` | Also `--height`, `--right` (screen px), `--dim` |
| Every other icon (VPN, mute, Bluetooth, earphones, alarm, cast, airplane, ...) | `python3 render_status.py status` | Also `--height` (PNG height, px) |
| Network labels (3G, 4G, 5G, ...) | `python3 render_labels.py labels` | Also `--cap-px`, `--weight`, `--right`. Needs the full Google Sans Flex font as `fonts/GoogleSansFlex.ttf` |

All sizes marked px are real screen pixels. `render.py` and `render_wifi.py` take `--density` (default 208, check with `adb shell wm density`).

Then run `./install.sh`. If you changed `--icon`, pass the same size to the build: `SIGNAL_DP=21 WIFI_DP=21 ./install.sh`.

The battery isn't a PNG: it is drawn in `PillBattery.java` (shape, colors, bolt). `BATTERY_W` (default 31 dp) sets its size: the width while charging; without the bolt it is narrower, and the height follows. `BATTERY_H` (default 25 dp) is only the height of the view around it.

### Gaps between icons

A gap is the blank space inside the PNGs plus SystemUI's own padding. Current gaps on the Q25:

| Between | Gap | Change it with |
|---|---|---|
| Any `status/` icon except airplane and the next icon or the bars | 8 px | canvas in `render_status.py`: `Icon(27,5)` = 27 px wide, 5 px blank on the left. Keep 5 px left and 3 px right |
| Airplane and battery | 9 px | same, with 4 px on the right |
| Bars and Wi-Fi | 8 px | `render.py --right`, or a wider `render_wifi.py --icon` (plus `WIFI_DP`) |
| Bars and network label | about 5 px | `LABEL_GAP_DP` in `Hook.java` |
| Network label and battery | about 7 px | `render_labels.py --right` |
| Wi-Fi and battery | 9 px | `render_wifi.py --right` |

### Replace another icon

This is for system icons on the right. Notification icons on the left belong to apps; the only one replaced is Android's own USB icon (`stat_sys_adb`). SystemUI scales those, so it is a double-size PNG with a name ending in `_2x`.

1. Find its resource name: `adb shell dumpsys activity service com.android.systemui/.SystemUIService StatusBarIconControllerImpl` lists every slot with its icon id. Look the id up in SystemUI's `res/values/public.xml` (see [After a system update](#after-a-system-update) for how to unpack it).
2. Put a white PNG with a transparent background in `status/`, at its exact on-screen pixel size, with 5 px blank on the left and 3 px on the right. SystemUI tints it.
3. Add a line to `TABLE` in `Res.java`: `TABLE.put("com.android.systemui:drawable/<name>", "icons/<file>.png");`. Use `EMPTY` instead of a file to hide an icon. If SystemUI also uses the drawable outside the status bar (check with a decompiler), add it to `BAR` instead: that table only applies to `StatusBarIconView`.

## Test

Simulate battery states. **Always reset afterwards**, or the phone keeps showing the fake level:

```sh
adb shell dumpsys battery set level 52                                    # charging, 52%
adb shell 'dumpsys battery unplug; dumpsys battery set status 3'          # not charging
adb shell dumpsys battery reset
```

Show the vibrate, Do Not Disturb, hotspot and Bluetooth icons without turning them on (SystemUI demo mode):

```sh
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command status -e volume vibrate -e zen dnd -e hotspot show -e bluetooth connected
adb shell am broadcast -a com.android.systemui.demo -e command exit
adb shell settings put global sysui_demo_allowed 0
```

Demo mode is only good for checking how an icon looks: it puts Wi-Fi left of the bars and doesn't show the airplane icon. Check order and gaps with the real icons.

Demo mode can't show other network labels (3G, 5G, ...): MediaTek's label always follows the real network.

Things to look at after a change:

1. Wi-Fi off: bars, network label, battery.
2. Wi-Fi on: bars, Wi-Fi, battery, and nothing moves sideways while data is flowing.
3. Wi-Fi without internet: bars, network label, Wi-Fi, battery. (Follows from the code; not tested on a phone yet.)
4. Charging and not charging.
5. Light and dark backgrounds, lock screen, quick settings.

Take a screenshot with `adb exec-out screencap -p > shot.png` and zoom in: edges must be sharp.

## Release

1. Raise `versionCode` and `versionName` in `xposed/AndroidManifest.xml`.
2. Build with the font and its license (see above) and test that APK on the phone.
3. Check it: `unzip -l xposed/build/q25-modern-status-bar-icons.apk | grep fonts/` must list `battery.ttf` and `LICENSE.txt`. Never bundle Apple's SF font in a public APK.
4. Commit, then `git tag 1.2.0 && git push origin main 1.2.0` (tags have no `v`).
5. On GitHub, create a release from the tag and attach the APK.

## How it works

- **Icons:** hooks `ResourcesImpl.loadDrawable`. When SystemUI loads a known icon by name (e.g. `ic_signal_cellular_3_4_bar`, `ic_wifi_signal_2`), the module returns the PNG bundled in the APK, or an empty drawable for hidden icons. Other apps' resources are never touched.
- **Sizes:** sets `SignalDrawable.mIntrinsicSize` after its constructor, the size of the Wi-Fi `ImageView` in `StatusBarWifiView`. For the icons from `status/`, SystemUI scales every icon to a fixed height, so after each time it loads one (`set`, `onConfigurationChanged`, `onRtlPropertiesChanged`, `updateDrawable` in `StatusBarIconView`) the module puts its own drawable there and sets `mIconScale` to 1.
- **No mobile data:** with data off, no service or no internet, SystemUI cuts a "!" into the bars. The module changes that shape, so the "!" replaces the last bar (`exclamationBar` in `Hook.java`; adjust it if you change the sizes in `render.py`).
- **Network label:** after each `StatusBarMobileView` update, hides the corner type icon and the activity arrows. If MTK isn't showing its own label, the module shows the matching one there. The label is moved to the right of the bars when the view is inflated.
- **Arrangement:** moves the `wifi` slot after `mobile` in `StatusBarIconList`'s constructor. `StatusBarSignalPolicy.updateWifiIconWithState` tells the module when Wi-Fi is connected; "4G" is hidden then, unless the Wi-Fi has no internet (icon name contains `no_internet`). The blank Wi-Fi arrows and the spacer after Wi-Fi are removed in `sizeWifi`, because their padding moved the other icons.
- **Icon order:** otherwise SystemUI's own, the same as Android 17: earphones, VPN, Bluetooth, mute, Do Not Disturb, hotspot, bars, network label, Wi-Fi, airplane, battery.
- **Internet tile:** with a VPN over mobile data, fills in the SIM that SystemUI misses, or the tile stays blank (`fixVpnSubId`, see [Pitfalls](#pitfalls)).
- **VPN icon after a SystemUI restart:** SystemUI can find the VPN before the status bar listens for it, and then never shows the icon. The module calls `StatusBarSignalPolicy.onStateChanged` right after it registers in `SecurityControllerImpl.addCallback`.
- **Battery:** puts its own drawable (`PillBattery`) into each `BatteryMeterView`, updates it from `BatteryControllerImpl`, follows the status bar's light/dark colors, and turns the separate percentage off.

Every hook catches its own errors. If a system update renames something, that part stays stock and a line is logged.

### Source files (`xposed/src/com/q25/signalbars/`)

| File | What |
|---|---|
| `Hook.java` | Entry point; sizes, order, network label, Wi-Fi state, `status/` icon scaling, Internet tile and VPN icon fixes |
| `Res.java` | Table of replaced icons, PNG loading, sizes from `config.properties` |
| `Battery.java` | Battery hooks: state, colors, view size, font |
| `PillBattery.java` | Draws the battery |

## Pitfalls

- **Never throw into SystemUI.** Wrap every hook body in try/catch and log with `Hook.logOnce`. An uncaught exception makes SystemUI crash in a loop.
- **A hook that says `=1` can still do nothing.** Hooking `StatusBarIconView.maybeUpdateIconScaleDimens` had no visible effect. Check on the screen, not only in the log.
- **`handleLoadPackage` runs twice** in SystemUI, once with a class loader that lacks its classes. That's why there are `globalHooked` and `classesHooked`.
- **Two views show the network type:** `mNetworkType` (MediaTek's label, the one we use) and `mMobileType` (corner icon, hidden).
- **Hooks can run on background threads:** shared maps must be concurrent.
- **Half pixels blur.** The battery `ImageView` uses `CENTER_INSIDE` because the default can place it on half a pixel. Draw PNGs at their final size; don't let Android scale them.
- **With two SIMs, the signal bars in the open shade look a bit soft:** SystemUI shrinks them there to 20 px, and the PNGs are made for the status bar.
- **The PNGs are made for 208 dpi** (display size "Default"). At another display size the icons keep their pixel size; at a smaller one the USB icon is the stock one.
- **Right-to-left languages** aren't supported: the PNGs aren't mirrored, so the gaps between icons get uneven.
- **Blank Internet tile with a VPN on mobile data** is a MediaTek SystemUI bug: a VPN network doesn't say which SIM it uses, so `NetworkControllerImpl.mCellularSubId` stays -1 and the tile gets no update. `Hook.fixVpnSubId` fills in the active data SIM before `pushConnectivityToSignals`.
- **The lock screen's status bar is taller** than the home screen's, so icons sit lower there. That's normal.
- **Don't launch apps with `adb shell monkey`:** it turns auto-rotate on. Use `am start`.
- **Don't change the package id** `com.q25.signalbars`: users would have to enable the module again.

## After a system update

Reboot, then check the log. A `0` in the `hooked` line, or a "not found" line, means a class or method was renamed. The matching part stays stock until it's fixed. To find the new name, unpack the phone's SystemUI (needs `jadx` and `apktool`, `brew install jadx apktool`):

```sh
adb pull /system_ext/priv-app/MtkSystemUI/MtkSystemUI.apk     # path: adb shell pm path com.android.systemui
jadx --no-res --single-class com.android.systemui.statusbar.StatusBarMobileView \
     --single-class-output StatusBarMobileView.java MtkSystemUI.apk
apktool d -s -f -o res MtkSystemUI.apk                         # layouts, sizes, res/values/public.xml
```

Compare the names with the ones in `Hook.java` and `Battery.java`. Android 15 and later may replace these views completely (a "new pipeline" already exists in the code, switched off), and then the arrangement and label hooks would need to be rewritten.

## If SystemUI keeps crashing

Remove the module over adb, then reboot. It stores no user data:

```sh
adb uninstall com.q25.signalbars
adb reboot
```

Find the cause with `adb logcat -d | grep -A 20 "FATAL EXCEPTION"`. Installing the module again means enabling it again in Vector.

## legacy-overlays/

An earlier, Xposed-free approach that covers the icons only. It uses fabricated runtime resource overlays, re-created at every boot by a KernelSU boot script, and needs root. Kept for reference; see the comments in `legacy-overlays/apply.sh`.
