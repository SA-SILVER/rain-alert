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
# full-screen radar with real data: drag test
adb shell cmd uimode night no
adb shell pm grant com.sasilver.rainalert android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.sasilver.rainalert android.permission.ACCESS_COARSE_LOCATION
adb emu geo fix 34.78 32.08
adb shell am force-stop com.sasilver.rainalert
adb shell am start -n com.sasilver.rainalert/.MainActivity --ez homeRadar true
sleep 30
adb shell input keyevent KEYCODE_BACK
sleep 2
adb exec-out screencap -p > shots/home-0.png
adb shell input swipe 800 2150 300 2000 900
sleep 8
adb exec-out screencap -p > shots/home-1.png
adb shell input swipe 540 1300 540 500 900
sleep 3
adb exec-out screencap -p > shots/home-2.png
adb shell am force-stop com.sasilver.rainalert
adb shell am start -n com.sasilver.rainalert/.MainActivity --ez openRadar true
sleep 12
adb emu geo fix 34.78 32.08
sleep 6
adb exec-out screencap -p > shots/radar-0.png
sleep 24
adb exec-out screencap -p > shots/radar-1.png
adb shell input swipe 300 1000 800 1300 800
sleep 6
adb exec-out screencap -p > shots/radar-2.png
adb shell input swipe 700 1000 200 900 800
adb shell input swipe 700 1000 200 900 800
sleep 8
adb exec-out screencap -p > shots/radar-3.png
adb shell input tap 960 1750
sleep 3
adb exec-out screencap -p > shots/radar-4.png
adb shell cmd uimode night yes
sleep 3
shoot soon dark-soon
adb logcat -d -s AndroidRuntime:E > shots/crash.txt || true
ls -la shots
