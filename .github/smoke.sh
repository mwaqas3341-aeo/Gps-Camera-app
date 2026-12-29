#!/bin/sh
# Installs the latest APK on an emulator, opens it and reports the result as an annotation
if [ "$API" -ge 23 ]; then adb install -g app.apk; else adb install app.apk; fi
adb logcat -c
adb shell am start -W -n pk.waqas.gpscamera/pk.waqas.gpscamera.MainActivity
sleep 25
adb logcat -d > log.txt
if adb shell ps | grep -q pk.waqas.gpscamera && ! grep -A3 'FATAL EXCEPTION' log.txt | grep -q pk.waqas.gpscamera; then
  echo "::notice::Android API $API: installed, opened and still running after 25 seconds"
else
  echo "::error::Android API $API crashed: $(grep -A25 'FATAL EXCEPTION' log.txt | grep -E 'Exception|Error|Caused|pk.waqas.gpscamera' | cut -c30-200 | head -8 | tr '\n' ' ')"
  exit 1
fi
