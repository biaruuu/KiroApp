#!/usr/bin/env bash
# Shows every caption format on a connected Android phone or emulator and copies screenshots to $1.
# It installs a debug build, so a device that has the released Kiro installed will refuse it.
set -euo pipefail
cd "$(dirname "$0")/../.."
out="${1:-caption-shots}"

if [ "$(adb shell getprop ro.boot.qemu | tr -d '\r')" = 1 ]; then
  # Emulator only: the same 1600x720 screen as the reference screenshots.
  adb shell wm size 720x1600
  adb shell wm density 320
fi

./gradlew installDebug installDebugAndroidTest
adb shell pm grant com.biaruuu.kiro android.permission.POST_NOTIFICATIONS || true
adb shell settings put secure immersive_mode_confirmations confirmed

adb logcat -c
result="$(timeout 300 adb shell am instrument -w -e class com.biaruuu.kiro.data.stream.CaptionScreenTest \
  com.biaruuu.kiro.test/androidx.test.runner.AndroidJUnitRunner || echo "TIMED OUT")"
echo "$result"
if ! grep -q "OK (1 test)" <<<"$result"; then
  adb logcat -d -s CaptionScreenTest:I TestRunner:I AndroidRuntime:E ActivityManager:E | tail -60
fi

mkdir -p "$out"
adb exec-out run-as com.biaruuu.kiro tar c -C files captions | tar x -C "$out" || echo "No screenshots to copy."
grep -q "OK (1 test)" <<<"$result" || { echo "The test on the device failed."; exit 1; }
ls "$out/captions"
# Size and position against the reference. Needs Pillow and the 1600x720 screen set above.
python3 tools/caption-test/measure_shots.py "$out"
