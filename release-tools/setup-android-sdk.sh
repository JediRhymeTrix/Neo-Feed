#!/usr/bin/env bash
# Install the Android SDK on a fresh Linux runner, or reuse its configured SDK.
set -euo pipefail

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-"$HOME/android-sdk"}}
if [[ -d $sdk && ! -w $sdk ]]; then sdk="$HOME/android-sdk"; fi
mkdir -p "$sdk"
sdk=$(cd "$sdk" && pwd)
manager="$sdk/cmdline-tools/latest/bin/sdkmanager"

if [[ ! -x $manager ]]; then
    work=$(mktemp -d)
    trap 'rm -rf -- "$work"' EXIT
    archive="$work/commandlinetools.zip"
    curl --proto '=https' --fail --location --silent --show-error --retry 3 --max-time 240 \
        https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip -o "$archive"
    printf 'c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3  %s\n' "$archive" | sha256sum --strict -c -
    unzip -q "$archive" -d "$work"
    mkdir -p "$sdk/cmdline-tools"
    mv "$work/cmdline-tools" "$sdk/cmdline-tools/latest"
fi

"$manager" --sdk_root="$sdk" --licenses < <(yes) >/dev/null
"$manager" --sdk_root="$sdk" 'platform-tools' 'platforms;android-37.0' 'platforms;android-37.1' 'build-tools;36.0.0' 'build-tools;37.0.0'
test -r "$sdk/platforms/android-37.1/android.jar"
test -x "$sdk/build-tools/37.0.0/apksigner"
if [[ -n ${GITHUB_ENV:-} ]]; then
    printf 'ANDROID_HOME=%s\nANDROID_SDK_ROOT=%s\n' "$sdk" "$sdk" >> "$GITHUB_ENV"
fi
