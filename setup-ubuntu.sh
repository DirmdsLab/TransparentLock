#!/usr/bin/env bash
set -euo pipefail

# Ubuntu 24.04 build-container bootstrap for TransparentLock.
# Override CMDLINE_TOOLS_REVISION if Google publishes a newer compatible archive.
CMDLINE_TOOLS_REVISION="${CMDLINE_TOOLS_REVISION:-13114758}"
SDK_ROOT="${ANDROID_SDK_ROOT:-/opt/android-sdk}"
JAVA_HOME="/usr/lib/jvm/java-17-openjdk-amd64"

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends \
  openjdk-17-jdk-headless \
  ca-certificates curl wget unzip zip git file python3 nano \
  libc6-i386 lib32stdc++6 lib32z1

if [[ ! -x "${JAVA_HOME}/bin/java" ]]; then
  echo "OpenJDK 17 was not found at ${JAVA_HOME}" >&2
  exit 1
fi

mkdir -p "${SDK_ROOT}/cmdline-tools" /tmp/android-command-line-tools
curl -fL --retry 3 \
  "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_REVISION}_latest.zip" \
  -o /tmp/android-command-line-tools.zip
unzip -q -o /tmp/android-command-line-tools.zip -d /tmp/android-command-line-tools
rm -rf "${SDK_ROOT}/cmdline-tools/latest"
mkdir -p "${SDK_ROOT}/cmdline-tools/latest"
cp -a /tmp/android-command-line-tools/cmdline-tools/. "${SDK_ROOT}/cmdline-tools/latest/"

cat > /etc/profile.d/android-sdk.sh <<PROFILE
export JAVA_HOME=${JAVA_HOME}
export ANDROID_SDK_ROOT=${SDK_ROOT}
export ANDROID_HOME=${SDK_ROOT}
export PATH=\$JAVA_HOME/bin:\$ANDROID_SDK_ROOT/cmdline-tools/latest/bin:\$ANDROID_SDK_ROOT/platform-tools:\$ANDROID_SDK_ROOT/build-tools/36.0.0:\$PATH
PROFILE

export JAVA_HOME
export ANDROID_SDK_ROOT="${SDK_ROOT}"
export ANDROID_HOME="${SDK_ROOT}"
export PATH="${JAVA_HOME}/bin:${SDK_ROOT}/cmdline-tools/latest/bin:${SDK_ROOT}/platform-tools:${SDK_ROOT}/build-tools/36.0.0:${PATH}"

set +o pipefail
yes | sdkmanager --sdk_root="${SDK_ROOT}" --licenses >/dev/null
set -o pipefail
sdkmanager --sdk_root="${SDK_ROOT}" \
  "platform-tools" \
  "platforms;android-36" \
  "build-tools;36.0.0"

java -version
sdkmanager --sdk_root="${SDK_ROOT}" --list_installed

echo
echo "Android build environment is ready. Run: source /etc/profile.d/android-sdk.sh"
