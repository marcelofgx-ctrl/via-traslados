#!/usr/bin/env bash
# Reproduce the unsigned candidate from the exact CI revision and overlay.
set -euo pipefail
cd -- "$(dirname -- "$0")/../.."
revision=06875fd2578f6de90ac58b02885ff37e0671e91f
via_tools=${VIA_TOOLCHAIN_DIR:-/workspace/scratch/via-android-toolchain}
build=${VIA_APK_BUILD_DIR:-/workspace/scratch/via-v131-apk/$revision}
export JAVA_HOME="$via_tools/jdk17" ANDROID_HOME="$via_tools/sdk"
export ANDROID_USER_HOME="$via_tools/android-user" GRADLE_USER_HOME="$via_tools/gradle-user"
export GRADLE_OPTS="${GRADLE_OPTS:-} -Dandroid.prefs.root=$ANDROID_USER_HOME"
export PATH="$JAVA_HOME/bin:$via_tools/gradle-8.9/bin:$PATH"
if [[ ! -f "$build/.via-candidate-prepared" ]]; then
    mkdir -p "$build"
    git archive "$revision" | tar -x -C "$build"
    python3 - "$build" <<'PY'
import os
import re
import subprocess
import sys
import textwrap
from pathlib import Path

root = Path(sys.argv[1])
workflow = (root / ".github/workflows/via-apk-v131-geo-candidate.yml").read_text()
step = workflow.split("      - name: Fix AndroidX signature permission collision", 1)[1]
step = step.split("      - name: Compile and verify unsigned application", 1)[0]
overlay = re.search(r"python3 - <<'PY'\n(.*?)\n          PY", step, re.S)
if overlay is None:
    raise SystemExit("No se encontró el ajuste CI de la revisión fijada")
environment = {**os.environ, "BUILD_CODE": "4150", "BUILD_VERSION": "0.1.3.1"}
subprocess.run([sys.executable, "-c", textwrap.dedent(overlay[1])],
               cwd=root, env=environment, check=True)
PY
    touch "$build/.via-candidate-prepared"
fi
if [[ "${1:-}" == "--prepare-only" ]]; then
    exit 0
fi

gradle -p "$build/android-driver" :app:assembleRelease -PviaProductionRelease=true \
    --no-daemon --max-workers=3 --console=plain "$@"
apk="$build/android-driver/app/build/outputs/apk/release/app-release-unsigned.apk"
aapt="$ANDROID_HOME/build-tools/35.0.0/aapt"
badging=$("$aapt" dump badging "$apk")
grep -F "package: name='uy.viatraslados.conductor.production' versionCode='4150' versionName='0.1.3.1'" <<< "$badging"
grep -Fx "sdkVersion:'28'" <<< "$badging"
if "$aapt" dump permissions "$apk" | grep -F 'DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'; then
    exit 1
fi
unzip -tq "$apk"
sha256sum "$apk"
