#!/bin/sh
# LEGACY alternative to the Xposed module: fabricated runtime resource overlays + a KernelSU boot script.
# Icons only (no battery, no 4G label fix). Needs root. See doc/DEVELOPMENT.md.
# Push the status bar overlay assets to the phone and apply them now.
# On the phone: /data/adb/q25-custom-signal-bars (assets + device/apply.sh), re-applied every boot by
# /data/adb/service.d/q25-custom-signal-bars.sh (KernelSU-Next boot script; no module, no overlayfs).
# Needs root for com.android.shell in KernelSU-Next.
# SIGNAL_DP: signal icon size in dp (stock 15). Keep render.py --icon in sync.
# Undo: adb shell su -c "rm /data/adb/service.d/q25-custom-signal-bars.sh; cmd overlay disable com.android.shell:<name>"  (names: HideIcons, NetType4G, BB10Signal, ModernWifi, ModernWifiSysui, WifiSize, SignalSize)
set -e
cd "$(dirname "$0")"
SIGNAL_DP=${SIGNAL_DP:-21}
WIFI_DP=${WIFI_DP:-21}   # Wi-Fi icon size in dp (stock 15). Keep render_wifi.py --icon in sync.
T=/data/local/tmp/q25-custom-signal-bars
adb shell "rm -rf $T; mkdir -p $T"
adb push ../empty.png ../labels/net_4g.png ../wifi/. ../bars/. fab/fab.dex device/apply.sh device/service.sh "$T/" >/dev/null
adb shell "su -c '
mkdir -p /data/adb/q25-custom-signal-bars /data/adb/service.d &&
rm -f /data/adb/q25-custom-signal-bars/*.png &&
cp $T/*.png $T/fab.dex $T/apply.sh /data/adb/q25-custom-signal-bars/ &&
echo $SIGNAL_DP > /data/adb/q25-custom-signal-bars/signal_dp &&
echo $WIFI_DP > /data/adb/q25-custom-signal-bars/wifi_dp &&
cp $T/service.sh /data/adb/service.d/q25-custom-signal-bars.sh &&
chmod 700 /data/adb/q25-custom-signal-bars /data/adb/service.d/q25-custom-signal-bars.sh &&
sh /data/adb/q25-custom-signal-bars/apply.sh
'"
adb shell "rm -rf $T"
adb shell cmd overlay list | grep com.android.shell
