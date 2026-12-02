#!/bin/bash
# Runs inside the emulator: install the APK, run the bundled selftest.js through TaskService, check the output.
set -u
adb install -r -t host-debug.apk || exit 1
adb logcat -c
adb shell am start-foreground-service -n site.meiyo.host/.TaskService --es asset selftest.js
ok=1
for i in $(seq 1 45); do
  if adb logcat -d | grep -q "SELFTEST OK"; then ok=0; break; fi
  if adb logcat -d | grep -q "SELFTEST \(fetch FAIL\|TIMEOUT\)"; then break; fi
  sleep 2
done
echo "===== logcat (node / app) ====="
adb logcat -d | grep -E "SELFTEST|MEIYO|AndroidRuntime|FATAL|UnsatisfiedLink|dlopen" | tail -60
exit $ok
