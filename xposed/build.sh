#!/bin/sh
# Build + sign the Xposed module APK without Gradle. Output: xposed/build/q25-modern-status-bar-icons.apk
#
# Needs: Android SDK (build-tools + platforms;android-34 or newer), JDK 17+, zip.
# Bundles the rendered icons (../bars, ../wifi, ../status, ../labels) and sizes into assets/.
#
# Settings (environment variables, or put them in ../local.env, which is not committed; a variable goes before local.env):
#   ANDROID_HOME   Android SDK (default: $ANDROID_SDK_ROOT, ~/Library/Android/sdk, ~/Android/Sdk,
#                  /opt/homebrew/share/android-commandlinetools)
#   JAVA_HOME      JDK 17+ (default: the java on PATH)
#   KEYSTORE KEY_ALIAS KS_PASS KEY_PASS   signing key. Default: xposed/debug.keystore, created on
#                  first build. Keep using the same key, or updates won't install over the old APK.
#   BATTERY_FONT   font file for the number inside the battery (default: ../fonts/battery.otf or
#                  .ttf if present, else the phone's sans-serif-condensed bold is used)
#   BATTERY_FONT_LICENSE   license text to put next to the font in the APK (needed to share OFL fonts)
#   NO_FONT=1      bundle no font even if one is present
#   SIGNAL_DP WIFI_DP BATTERY_W BATTERY_H   icon sizes in dp (keep render.py / render_wifi.py
#                  --icon in sync with SIGNAL_DP / WIFI_DP)
set -e
cd "$(dirname "$0")"
if [ -f ../local.env ]; then
  given=$(export -p) font_given=${BATTERY_FONT+set}
  . ../local.env
  [ -z "$font_given" ] || BATTERY_FONT_LICENSE=  # the one in local.env is for the font in local.env
  eval "$given"
fi

SIGNAL_DP=${SIGNAL_DP:-21}
WIFI_DP=${WIFI_DP:-21}
BATTERY_W=${BATTERY_W:-31}
BATTERY_H=${BATTERY_H:-25}

die() { echo "build.sh: $*" >&2; exit 1; }

# --- tools ---
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
if [ -z "$SDK" ]; then
  for d in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" /opt/homebrew/share/android-commandlinetools; do
    [ -d "$d/build-tools" ] && SDK=$d && break
  done
fi
[ -n "$SDK" ] && [ -d "$SDK/build-tools" ] || die "Android SDK not found: set ANDROID_HOME"
BT=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
[ -x "$BT/aapt2" ] || die "no build-tools in $SDK (sdkmanager 'build-tools;36.0.0')"
JAR=
for v in 34 35 36 37; do [ -f "$SDK/platforms/android-$v/android.jar" ] && JAR=$SDK/platforms/android-$v/android.jar && break; done
[ -n "$JAR" ] || die "no android.jar for API 34+ in $SDK/platforms (sdkmanager 'platforms;android-34')"
if [ -n "$JAVA_HOME" ]; then JAVAC=$JAVA_HOME/bin/javac; KEYTOOL=$JAVA_HOME/bin/keytool
else JAVAC=javac; KEYTOOL=keytool; fi
[ -z "$JAVA_HOME" ] || { PATH=$JAVA_HOME/bin:$PATH; export PATH JAVA_HOME; }  # d8 and apksigner run the java on PATH
command -v "$JAVAC" >/dev/null || die "javac not found: set JAVA_HOME to a JDK 17+"
command -v zip >/dev/null || die "zip not found"

# --- signing key ---
if [ -z "$KEYSTORE" ]; then
  KEYSTORE=debug.keystore KEY_ALIAS=debug KS_PASS=android KEY_PASS=android
  if [ ! -f "$KEYSTORE" ]; then
    echo "Creating $(pwd)/$KEYSTORE (keep it: later builds must be signed with the same key)"
    "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -alias "$KEY_ALIAS" -storepass "$KS_PASS" -keypass "$KEY_PASS" \
      -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=q25-modern-status-bar-icons debug" >/dev/null
  fi
fi
[ -f "$KEYSTORE" ] || die "KEYSTORE not found: $KEYSTORE"

# --- battery font (optional) ---
if [ "$NO_FONT" = 1 ]; then
  BATTERY_FONT=
elif [ -z "$BATTERY_FONT" ]; then
  for f in ../fonts/battery.otf ../fonts/battery.ttf; do [ -f "$f" ] && BATTERY_FONT=$f && break; done
fi

# --- build ---
command rm -rf build/res build/stubs build/classes build/dex build/assets build/*.apk
mkdir -p build/res build/stubs build/classes build/dex build/assets/icons
cp assets/xposed_init build/assets/
cp -p ../bars/*.png ../wifi/*.png ../status/*.png ../labels/*.png build/assets/icons/
if [ -n "$BATTERY_FONT" ]; then
  [ -f "$BATTERY_FONT" ] || die "BATTERY_FONT not found: $BATTERY_FONT"
  mkdir -p build/assets/fonts
  case "$BATTERY_FONT" in
    *.[oO][tT][fF]) cp -p "$BATTERY_FONT" build/assets/fonts/battery.otf;;
    *.[tT][tT][fF]) cp -p "$BATTERY_FONT" build/assets/fonts/battery.ttf;;
    *) die "BATTERY_FONT must be an .otf or .ttf file: $BATTERY_FONT";;
  esac
  if [ -n "$BATTERY_FONT_LICENSE" ]; then
    [ -f "$BATTERY_FONT_LICENSE" ] || die "BATTERY_FONT_LICENSE not found: $BATTERY_FONT_LICENSE"
    cp -p "$BATTERY_FONT_LICENSE" build/assets/fonts/LICENSE.txt
  fi
  echo "Battery font: $BATTERY_FONT"
else
  echo "Battery font: none bundled, using the phone's sans-serif-condensed bold"
fi
printf 'signal_dp=%s\nwifi_dp=%s\nbattery_width_dp=%s\nbattery_height_dp=%s\n' \
  "$SIGNAL_DP" "$WIFI_DP" "$BATTERY_W" "$BATTERY_H" > build/assets/config.properties

"$BT/aapt2" compile --dir res -o build/res/
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A build/assets -o build/base.apk build/res/*.flat
"$JAVAC" --release 11 -cp "$JAR" -d build/stubs $(find stubs -name '*.java')
"$JAVAC" --release 11 -cp "$JAR:build/stubs" -d build/classes $(find src -name '*.java')
"$BT/d8" --min-api 34 --lib "$JAR" --classpath build/stubs --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --v4-signing-enabled false --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
  --out build/q25-modern-status-bar-icons.apk build/aligned.apk
command rm -f build/q25-modern-status-bar-icons.apk.idsig build/unsigned.apk build/aligned.apk build/base.apk
ls -l build/q25-modern-status-bar-icons.apk
