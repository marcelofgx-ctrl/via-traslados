#!/usr/bin/env bash
set -euo pipefail
package=uy.viatraslados.conductor.autoprecalcqa
runner="$package.test/uy.viatraslados.conductor.PremiumLayoutInstrumentation"
mkdir -p visual-qa
adb install -r android-driver/app/build/outputs/apk/debug/app-debug.apk
adb install -r android-driver/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell wm size 720x1544
adb shell wm density 280
# Instrumentation uses synthetic responses. Disable device networking as a second boundary.
adb shell svc wifi disable
adb shell svc data disable
for night in no yes; do
  adb shell cmd uimode night "$night"
  adb shell am force-stop "$package"
  graphite=false; if [ "$night" = yes ]; then graphite=true; fi
  adb shell am instrument -w -e visual_only true -e graphite "$graphite" "$runner" | tee "visual-qa/test-$night.txt"
  if ! grep -F PREMIUM_LAYOUT_OK "visual-qa/test-$night.txt"; then
    diagnostic=$(grep -m1 -E 'LAYOUT FAILED|INSTRUMENTATION_FAILED|Error:' "visual-qa/test-$night.txt" || true)
    printf '::error::Android visual QA (%s): %s\n' "$night" "${diagnostic:-instrumentation did not report completion}"
    exit 1
  fi
  for image in geo-dashboard geo-policy geo-policy-overlay admin-detail-light admin-detail-dark trip-detail trip-detail-new traffic-overview; do
    adb exec-out run-as "$package" cat "files/$image-synthetic.png" > "visual-qa/$image-$night.png"
    test -s "visual-qa/$image-$night.png"
  done
done
# In both real handset cases the approved light palette must remain the default, even when Android is dark.
# Reproduce the real handset's narrower logical layout and the observed-country fixture.
adb shell wm size 720x1544
adb shell wm density 300
for night in no yes; do
  adb shell cmd uimode night "$night"
  adb shell am force-stop "$package"
  adb shell am instrument -w -e visual_only true -e real_sample true "$runner" | tee "visual-qa/test-real-$night.txt"
  grep -F PREMIUM_LAYOUT_OK "visual-qa/test-real-$night.txt"
  for image in geo-dashboard geo-policy geo-policy-overlay traffic-overview trip-detail-new; do
    adb exec-out run-as "$package" cat "files/$image-synthetic.png" > "visual-qa/real-$image-$night.png"
    test -s "visual-qa/real-$image-$night.png"
  done
done
adb shell wm size 720x1280
adb shell wm density 360
adb shell settings put system font_scale 1.35
adb shell am force-stop "$package"
adb shell am instrument -w -e visual_only true -e compact_viewport true "$runner" | tee visual-qa/test-compact.txt
if ! grep -F PREMIUM_LAYOUT_OK visual-qa/test-compact.txt; then
  diagnostic=$(grep -m1 -E 'LAYOUT FAILED|INSTRUMENTATION_FAILED|Error:' visual-qa/test-compact.txt || true)
  printf '::error::Android compact viewport: %s\n' "${diagnostic:-instrumentation did not report completion}"
  exit 1
fi
adb exec-out run-as "$package" cat files/geo-dashboard-synthetic.png > visual-qa/geo-dashboard-compact.png
test -s visual-qa/geo-dashboard-compact.png
