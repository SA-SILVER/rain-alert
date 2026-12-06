#!/bin/bash
# Design check: debug build on an emulator, screenshots of each demo state.
set -x
mkdir -p shots
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 1
shoot() {
  adb shell am force-stop com.sasilver.rainalert
  adb shell am start -n com.sasilver.rainalert/.MainActivity --es demo "$1"
  sleep 7
  adb exec-out screencap -p > "shots/$2-top.png"
  adb shell input swipe 540 1900 540 300 600
  sleep 2
  adb exec-out screencap -p > "shots/$2-mid.png"
  adb shell input swipe 540 1900 540 300 600
  sleep 2
  adb exec-out screencap -p > "shots/$2-end.png"
}
for m in soon now dry night; do shoot "$m" "light-$m"; done
adb shell cmd uimode night yes
sleep 3
shoot soon dark-soon
adb logcat -d -s AndroidRuntime:E > shots/crash.txt || true
ls -la shots
