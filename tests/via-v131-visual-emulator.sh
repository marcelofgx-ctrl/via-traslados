#!/usr/bin/env bash
set -euo pipefail
package=uy.viatraslados.conductor.autoprecalcqa
runner="$package.test/uy.viatraslados.conductor.PremiumLayoutInstrumentation"
mkdir -p visual-qa
adb install -r android-driver/app/build/outputs/apk/debug/app-debug.apk
adb install -r android-driver/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell wm size 1080x2400
adb shell wm density 440
# Instrumentation uses synthetic responses. Disable device networking as a second boundary.
adb shell svc wifi disable
adb shell svc data disable
for night in no yes; do
  adb shell cmd uimode night "$night"
  adb shell am force-stop "$package"
  adb shell am instrument -w -e visual_only true "$runner" | tee "visual-qa/test-$night.txt"
  grep -F PREMIUM_LAYOUT_OK "visual-qa/test-$night.txt"
  for image in geo-dashboard geo-policy admin-detail-light admin-detail-dark; do
    adb exec-out run-as "$package" cat "files/$image-synthetic.png" > "visual-qa/$image-$night.png"
    test -s "visual-qa/$image-$night.png"
  done
done
