# Q25 Modern Status Bar Icons

Android 17-style status bar icons for the **Zinwa Q25**: an Xposed module, with no flashing and no system files changed.

![status bar](doc/statusbar-icons.png)

*Top: on mobile data. Bottom: on Wi-Fi.*

## What you get

- **Arrangement:** like Android 17: signal bars, 4G, Wi-Fi, battery.
- **Signal:** Android 17-style bars with round ends.
- **Wi-Fi:** a bold dot and two arcs in the same style.
- **3G / 4G / 5G:** one clean label, the same height as the clock, in the font of the battery number. Hidden while Wi-Fi is connected; shown again if the Wi-Fi has no internet. No more corner "4G" or data arrows.
- **Battery:** a pill with the level inside. Green with a bolt while charging, yellow in battery saver, red when low.
- **VPN, mute, vibrate:** a solid key, a crossed-out bell, and a solid phone with a line on each side.
- **VoLTE:** the badge is gone.

## What you need

- A Zinwa Q25 on Android 14.
- Root with **KernelSU-Next** (or Magisk), plus **ReZygisk** and **Vector** (or LSPosed):

  ![KernelSU-Next modules](doc/kernelsu-next-modules.png)

## Install

1. Download `q25-modern-status-bar-icons.apk` from Releases, and install it.
2. Open **Vector**, go to **Modules**, and turn on **Q25 Modern Status Bar Icons**. Make sure **System UI** is ticked in its scope.
3. Reboot.

When it works, Vector lists the module under **Running**:

![Vector modules](doc/vector-modules.png)

> **Using Iconify?** Set its battery style to **Default** (or uninstall Iconify). Otherwise both apps try to draw the battery.

## Uninstall

Turn the module off in Vector and reboot, or uninstall the app. Nothing else is left behind.

## Troubleshooting

- **Nothing changed:** check that System UI is in the module's scope, then reboot.
- **One icon looks stock:** your SystemUI version may differ. Run `adb logcat | grep Q25SignalBars` and open an issue with the output.
- **Other phones:** it may partly work on other MediaTek Android 14 phones. Anything the module can't find stays stock, so your phone keeps working.

## Building from source

See [doc/DEVELOPMENT.md](doc/DEVELOPMENT.md).

## License

GPL-3.0. The battery code is based on [Iconify](https://github.com/Mahmud0808/Iconify). The battery number uses digits from [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) (SIL Open Font License 1.1). See [NOTICE](NOTICE).
