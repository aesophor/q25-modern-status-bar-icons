# CLAUDE.md

Xposed module (legacy API) that restyles the Android 14 status bar on the Zinwa Q25 (MediaTek SystemUI, 208 dpi). Scope: `com.android.systemui` only. Package id `com.q25.signalbars` (kept from an earlier name; changing it makes users re-enable the module). See `doc/DEVELOPMENT.md` for build, customization and architecture.

## Commands

- Build: `./xposed/build.sh` (no Gradle: aapt2 + javac + d8 + apksigner). Settings come from env or the gitignored `local.env`.
- Build, install and restart SystemUI: `./install.sh`.
- Check hooks on the device: `adb logcat -d | grep Q25SignalBars`. Every count must be `=1` (`battery.<init>=2`).
- Re-render icons: `python3 -I render.py bars`, `python3 -I render_wifi.py wifi`, `python3 -I render_labels.py labels`, `python3 -I render_status.py status`.

## Code map (`xposed/src/com/q25/signalbars/`)

- `Hook.java`: entry point.
  - `handleLoadPackage` is called twice in SystemUI's process, once with a class loader that lacks SystemUI classes. Global hooks (`loadDrawable`) run once. SystemUI class hooks run once, with the loader that resolves `BatteryMeterView`.
  - Also holds the signal size, Wi-Fi size, icon order and MTK "4G" label logic, and the blank Internet tile fix (`fixVpnSubId`), and the VPN icon fix after a SystemUI restart.
- `Res.java`: resource-name → asset table, PNGs preloaded at startup, `config.properties` sizes.
- `Battery.java` + `PillBattery.java`: Android 17 style battery; hooks and state handling ported from Iconify 7.3.0 (GPL-3.0).

## Rules

- **Never throw into SystemUI.** Wrap every hook body in try/catch, and log with `Hook.logOnce`. A crash here crash-loops SystemUI.
- **Threads:** hooks can run off the main thread (`loadDrawable`, async inflation, Internet dialog). Shared caches must be concurrent; ConcurrentHashMap can't store null, so use sentinels.
- **Resource ids:** only replace framework (0x01) and SystemUI resources. Other apps reuse 0x7f ids.
- **Icon PNGs:** render at exact on-screen pixel size (`--density 208`) and draw 1:1. Scaling at runtime makes them jagged. Image sizes are in screen pixels, not dp.
- **Two "4G" views in MTK `StatusBarMobileView`:**
  - `mNetworkType` is the "4G" label, moved from left to right of the bars by `Hook.moveLabelAfterBars`, from `ic_<x>_mobiledata`.
  - `mMobileType` is the corner icon, from `stat_sys_data_fully_connected_<x>`.
  - Don't mix them up.
- **New hooks:** verify class, method and field names against the device's MtkSystemUI dex before hooking. Log counts so a 0 shows up after OTA updates.
- **Licensing:**
  - Never commit fonts (`fonts/` is gitignored; the SF font is Apple's, not redistributable), keystores, or `local.env`.
  - Keep `NOTICE` accurate when porting more code.

## Device workflow (adb)

- Install only with `adb install -r --no-incremental`, and sign with `--v4-signing-enabled false` (`build.sh` does this).
- Restart SystemUI: `adb shell su -c 'pkill -f ^com.android.systemui$'`. This needs root for shell; otherwise reboot.
- Launch apps with `am start`, never `adb shell monkey`: monkey turns auto-rotate on.
- **Screenshots and UI dumps:**
  - Check `dumpsys window | grep mCurrentFocus` first, and don't capture while a private app (messaging, social, photos) is in front.
  - Write UI dumps to `/data/local/tmp`, never `/sdcard`, and delete them right after reading.
- Don't open the Vector manager while testing framework-level changes: it runs inside `com.android.shell` and can crash when resources change.
