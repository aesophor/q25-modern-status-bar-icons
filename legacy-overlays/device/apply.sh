#!/system/bin/sh
# Runs ON THE PHONE as root. Re-creates the status bar overlays from /data/adb/q25-custom-signal-bars.
# Fabricated overlays made from the shell are dropped on every boot, so service.d runs this after boot.
B=/data/adb/q25-custom-signal-bars
R=/data/resource-cache/q25-custom-signal-bars
SIGNAL_DP=$(cat $B/signal_dp 2>/dev/null)
WIFI_DP=$(cat $B/wifi_dp 2>/dev/null)
case "$WIFI_DP" in ''|*[!0-9]*) WIFI_DP=17;; esac
case "$SIGNAL_DP" in ''|*[!0-9]*) SIGNAL_DP=21;; esac
say() { echo "q25-custom-signal-bars: $*"; /system/bin/log -t q25-custom-signal-bars "$*" 2>/dev/null; }

mkdir -p $R && cp $B/*.png $R/ && chown -R system:system $R && chmod 755 $R && chmod 644 $R/*
restorecon -R $R >/dev/null 2>&1

mkxml() {  # $1=out file, then pairs of target png
  out=$1; shift; echo '<overlay>' > $out
  while [ $# -gt 0 ]; do echo "  <item target=\"drawable/$1\" value=\"$R/$2\" config=\"$3\" />" >> $out; shift 3; done
  echo '</overlay>' >> $out
  chown system:system $out; chmod 644 $out; chcon u:object_r:system_data_file:s0 $out
}
# Hidden icons: VoLTE badge, data activity arrows next to "4G" (shown by MTK code even though config_showActivity=false).
mkxml /data/system/q25_hv.xml stat_sys_volte empty.png "" ic_activity_down empty.png "" ic_activity_up empty.png ""
# "4G" label. Two views show it (resource ids confirmed from SystemUI's state dump):
#  - network_type (MTK, LEFT of the bars), set by setNetworkIcon(): ic_4g_mobiledata -> clock-sized PNG (render_labels.py)
#  - mobile_type (AOSP, drawn INSIDE the signal icon's top-left corner) from state.typeId:
#    stat_sys_data_fully_connected_4g -> empty, so nothing ever lands on the bars.
#  The Xposed module (xposed/) hides mobile_type and shows the label on the left when MTK doesn't.
mkxml /data/system/q25_4g.xml ic_4g_mobiledata net_4g.png xxxhdpi stat_sys_data_fully_connected_4g empty.png ""
# Modern Wi-Fi fans (render_wifi.py). Framework: ic_wifi_signal_N. SystemUI: no-internet + Wi-Fi 6 variants.
mkxml /data/system/q25_wifi.xml ic_wifi_signal_0 wifi_0.png xxxhdpi ic_wifi_signal_1 wifi_1.png xxxhdpi ic_wifi_signal_2 wifi_2.png xxxhdpi ic_wifi_signal_3 wifi_3.png xxxhdpi ic_wifi_signal_4 wifi_4.png xxxhdpi
set --
for n in 0 1 2 3 4; do set -- "$@" ic_no_internet_wifi_signal_$n wifi_noinet_$n.png xxxhdpi stat_sys_wifi6_signal_$n wifi_$n.png xxxhdpi; done
mkxml /data/system/q25_wifisui.xml "$@"
set --
for f in $B/ic_signal_cellular_*.png; do n=$(basename $f .png); set -- "$@" $n $n.png xxxhdpi; done
mkxml /data/system/q25_bb.xml "$@"

ok=0
step() { name=$1; shift; "$@"; rc=$?; say "$name rc=$rc"; [ $rc -eq 0 ] && ok=$((ok+1)); return $rc; }
step HideIcons sh -c 'cmd overlay fabricate --target com.android.systemui --name HideIcons --file /data/system/q25_hv.xml && cmd overlay enable --user 0 com.android.shell:HideIcons'
# Old single-icon overlay from before HideIcons existed.
cmd overlay disable --user 0 com.android.shell:HideVolte >/dev/null 2>&1; rm -f /data/resource-cache/com.android.shell-HideVolte-*.frro /data/resource-cache/data@resource-cache@com.android.shell-HideVolte-*
step NetType4G sh -c 'cmd overlay fabricate --target com.android.systemui --name NetType4G --file /data/system/q25_4g.xml && cmd overlay enable --user 0 com.android.shell:NetType4G'
step BB10Signal sh -c 'cmd overlay fabricate --target android --name BB10Signal --file /data/system/q25_bb.xml && cmd overlay enable --user 0 com.android.shell:BB10Signal'
step ModernWifi sh -c 'cmd overlay fabricate --target android --name ModernWifi --file /data/system/q25_wifi.xml && cmd overlay enable --user 0 com.android.shell:ModernWifi'
step ModernWifiSysui sh -c 'cmd overlay fabricate --target com.android.systemui --name ModernWifiSysui --file /data/system/q25_wifisui.xml && cmd overlay enable --user 0 com.android.shell:ModernWifiSysui'
step WifiSize env CLASSPATH=$B/fab.dex app_process / Fab WifiSize com.android.systemui \
  com.android.systemui:dimen/status_bar_wifi_signal_size 0x05 $(( (WIFI_DP << 8) | 1 ))
step SignalSize env CLASSPATH=$B/fab.dex app_process / Fab SignalSize com.android.systemui \
  com.android.systemui:dimen/signal_icon_size 0x05 $(( (SIGNAL_DP << 8) | 1 ))
rm -f /data/system/q25_hv.xml /data/system/q25_bb.xml /data/system/q25_4g.xml /data/system/q25_wifi.xml /data/system/q25_wifisui.xml
rm -rf $R

# Delete stale copies left by earlier runs (re-fabricating doesn't remove the old file).
for name in HideIcons NetType4G BB10Signal ModernWifi ModernWifiSysui WifiSize SignalSize; do
  active=$(cmd overlay dump com.android.shell:$name | grep -m1 'overlay path' | sed 's#.*/##')
  [ -n "$active" ] || continue
  for f in /data/resource-cache/com.android.shell-$name-*.frro; do
    [ "${f##*/}" = "$active" ] || rm -f "$f" "/data/resource-cache/data@resource-cache@${f##*/}@idmap"
  done
done
say "applied: $ok of 7 steps succeeded"
# Views built before the overlays existed keep old images until SystemUI restarts.
if [ "$ok" -gt 0 ]; then pkill -f '^com.android.systemui$'; else say "nothing applied, not restarting SystemUI"; fi
