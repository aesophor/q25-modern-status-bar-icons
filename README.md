# Q25 Modern Status Bar Icons

An Android 17-style status bar for the **Zinwa Q25**. It's an Xposed module: no flashing, no system files changed.

![Before and after](doc/comparison.png)

*Left: stock. Right: with this module.*

- **Clean order:** signal, 3G/4G/5G, Wi-Fi, battery. The network label hides while Wi-Fi is working.
- **New icons:** signal, Wi-Fi, battery, VPN, Bluetooth, earphones, alarm, location, cast, hotspot, Do Not Disturb, airplane mode and every other system icon in the status bar (also the muted and speaker icons during calls), plus the Android 17 logo for USB debugging and USB charging.
- **Battery:** the level is inside. Green while charging, yellow in battery saver, red when low.
- **Less clutter:** no VoLTE, VoNR or Wi-Fi calling badge, no data arrows.

## Install

You need a Q25 on Android 14, rooted with **KernelSU-Next** (or Magisk), plus **ReZygisk** and **Vector** (or LSPosed).

1. Install the APK from [Releases](https://github.com/aesophor/q25-modern-status-bar-icons/releases).
2. In **Vector → Modules**, turn on **Q25 Modern Status Bar Icons**, with **System UI** ticked.
3. Reboot.

| Root modules | Vector |
|---|---|
| ![KernelSU-Next modules](doc/kernelsu-next-modules.png) | ![Vector modules](doc/vector-modules.png) |

To uninstall, remove the app and reboot.

## Problems?

- **Nothing changed:** check that System UI is ticked, then reboot.
- **Battery looks wrong:** if you use Iconify, set its battery style to **Default**.
- **One icon looks stock:** open an issue with the output of `adb logcat -d | grep Q25SignalBars`.
- **Other phones:** other MediaTek phones on Android 14 may partly work. What the module can't find stays stock.

## More

[Build and customize](doc/DEVELOPMENT.md) · GPL-3.0 · Battery code based on [Iconify](https://github.com/Mahmud0808/Iconify), battery digits and network labels in [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) ([NOTICE](NOTICE))
