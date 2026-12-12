#!/usr/bin/env bash
set -euo pipefail

if [[ -f /etc/profile.d/android-sdk.sh ]]; then
  # shellcheck disable=SC1091
  source /etc/profile.d/android-sdk.sh
fi

: "${JAVA_HOME:?JAVA_HOME is not set. Run setup-ubuntu.sh and source /etc/profile.d/android-sdk.sh}"
: "${ANDROID_SDK_ROOT:?ANDROID_SDK_ROOT is not set. Run setup-ubuntu.sh and source /etc/profile.d/android-sdk.sh}"

./gradlew --no-daemon clean \
  :app:assembleDebug \
  :app:assembleRelease \
  :app:testDebugUnitTest \
  :app:lintRelease

printf '\nBuild outputs:\n'
find app/build/outputs/apk -maxdepth 3 -type f -name '*.apk' -print
