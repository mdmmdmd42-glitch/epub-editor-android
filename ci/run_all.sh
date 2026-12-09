#!/usr/bin/env bash
cd "$(dirname "$0")/.."
mkdir -p ci-out; : > ci-out/report.txt
[ -f ci/baseline.apk ] && [ "$RUN_BASELINE" = 1 ] && bash ci/test.sh ci/baseline.apk base
bash ci/test.sh apk/EditorEPUB.apk new full
exit 0
