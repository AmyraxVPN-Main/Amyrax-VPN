#!/usr/bin/env bash
# try-android.sh <apk> <folder> : opens the app on a fresh emulator, connects once, and keeps pictures and the log.
set -uo pipefail
APK="$1"; OUT="$2"; ID=com.amyrax.vpn; mkdir -p "$OUT"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
export ANDROID_AVD_HOME="$HOME/.android/avd"; mkdir -p "$ANDROID_AVD_HOME"
IMAGE="system-images;android-34;google_apis;x86_64"
sudo chmod 666 /dev/kvm
yes | sdkmanager "$IMAGE" emulator platform-tools > /dev/null
[ -d "$ANDROID_HOME/${IMAGE//;//}" ] || { df -h "$ANDROID_HOME"; echo "The system of the emulator could not be fetched."; exit 1; }
echo no | avdmanager create avd -n try -k "$IMAGE" -d pixel_6 --force > /dev/null
emulator -avd try -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 > "$OUT/emulator.log" 2>&1 &
timeout 120 adb wait-for-device || { cat "$OUT/emulator.log"; echo "The emulator does not start."; exit 1; }
for _ in $(seq 150); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
# This machine is slow: the system needs a while to settle, and its complaints about itself would cover the app.
adb shell settings put global hide_error_dialogs 1
for what in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $what 0; done
for _ in $(seq 30); do sleep 4; adb shell cat /proc/loadavg | awk '{exit !($1 < 4)}' && break; done
picture() { adb exec-out screencap -p > "$OUT/$1.png"; }
# press <words> : the middle of the first thing on the screen that says one of the words
press() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb exec-out cat /sdcard/ui.xml > "$OUT/last.xml"
  local at; at="$(python3 - "$OUT/last.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as E
for node in E.parse(sys.argv[1]).iter('node'):
    if re.search(sys.argv[2], node.get('text', '') + ' ' + node.get('content-desc', '')):
        a, b, c, d = map(int, re.findall(r'\d+', node.get('bounds'))); print((a + c) // 2, (b + d) // 2); break
PY
)"; [ -n "$at" ] || { echo "nothing says: $1"; return 1; }; adb shell input tap $at; }
running() { adb shell pidof "$ID" > /dev/null; }

adb install -g "$APK" || exit 1
adb shell appops set "$ID" ACTIVATE_VPN allow
adb logcat -c; adb shell monkey -p "$ID" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 12; picture 1-open; running || { adb logcat -d > "$OUT/log.txt"; echo "The app does not stay open."; exit 1; }
press "^Wait " && sleep 3
press "^ ?(اتصال|وصل شو|Connect)" || adb shell input tap 540 1080
up=0
for n in $(seq 40); do
  sleep 4; [ "$n" = 2 ] && picture 2-connecting
  adb shell ip addr show 2>/dev/null | grep -q "tun0" && { up=1; [ "$n" -ge 6 ] && break; }
done
sleep 10; picture 3-after
adb logcat -d > "$OUT/log.txt"
echo "tunnel: $up"; adb shell "curl -s -m 20 https://www.cloudflare.com/cdn-cgi/trace" 2>/dev/null | grep -E "^(ip|loc|warp)=" | sed 's/^ip=.*/ip=(hidden)/'
adb shell dumpsys activity services "$ID" | grep -E "ServiceRecord" | head -8
bad="$(grep -E "FATAL EXCEPTION|UnsatisfiedLinkError|JNI DETECTED ERROR|ClassNotFoundException.*amyrax|Fatal signal" "$OUT/log.txt" | head -20)"
[ -z "$bad" ] || { echo "$bad"; exit 1; }
running && [ "$up" = 1 ]
