#!/bin/bash
# Copyright (c) 2027 Brenno Giovanini de Moura
# SPDX-License-Identifier: MIT
#
# Installs both checks on a running device and runs them: android-check/run.sh <serial>
# Build first, from the root of the repository:
#   ./gradlew publishAllPublicationsToConsumerCheckRepository
#   ./gradlew -p android-check assembleAndroidTest :app:assembleRelease
set -euo pipefail

serial=${1:?use: android-check/run.sh <serial>}
adb=("${ANDROID_HOME:?}/platform-tools/adb" -s "$serial")
cd "$(dirname "$0")"

"${adb[@]}" install -r -t app/build/outputs/apk/release/app-release.apk
"${adb[@]}" install -r -t app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
"${adb[@]}" install -r -t conformance/build/outputs/apk/androidTest/debug/conformance-debug-androidTest.apk

failed=0
for package in check.app.test check.conformance.test; do
    output=$("${adb[@]}" shell am instrument -w "$package/androidx.test.runner.AndroidJUnitRunner")
    echo "$output"
    # `am instrument` succeeds even when tests fail or the process crashes.
    grep -q '^OK (' <<<"$output" || failed=1
done

for package in check.app.test check.app check.conformance.test; do
    "${adb[@]}" uninstall "$package" >/dev/null
done
exit $failed
