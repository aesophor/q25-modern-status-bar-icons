#!/bin/sh
# Build the all-in-one Xposed module (icons + sizes bundled) and install it, then restart SystemUI.
# Re-render icons first if you changed them: python3 -I render.py bars / render_wifi.py wifi / render_labels.py labels / render_status.py status
# Sizes: SIGNAL_DP=21 WIFI_DP=21 ./install.sh  (keep in sync with render.py / render_wifi.py --icon)
# Needs: module enabled in Vector (scope System UI). The SystemUI restart needs Shell root; else reboot.
set -e
cd "$(dirname "$0")/xposed"
./build.sh
adb install -r --no-incremental build/q25-modern-status-bar-icons.apk
adb shell 'su -c "pkill -f ^com.android.systemui\$"' 2>/dev/null || echo "No Shell root: reboot the phone to load the new module."
