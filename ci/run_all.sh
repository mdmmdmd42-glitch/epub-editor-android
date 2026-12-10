#!/usr/bin/env bash
cd "$(dirname "$0")/.."
mkdir -p ci-out; : > ci-out/report.txt
adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_HOME
sleep 45
[ -f ci/baseline.apk ] && [ "$RUN_BASELINE" = 1 ] && bash ci/test.sh ci/baseline.apk base
bash ci/test.sh apk/EditorEPUB.apk new full
exit 0
