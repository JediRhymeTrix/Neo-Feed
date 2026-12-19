#!/usr/bin/env bash
# Print the APK version tag only after checking its package, signer, scheme and ZIP alignment.
set -euo pipefail
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -ge 2 && $# -le 3 ]] || die 'Usage: verify-apk.sh APK CERT_SHA256 [EXPECTED_TAG]'
apk=$1 expected=$2 expected_tag=${3:-}
[[ -f $apk && ! -L $apk ]] || die 'Expected a regular APK.'
[[ $expected =~ ^[0-9a-f]{64}$ ]] || die 'Invalid expected signing certificate.'
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
tools=${ANDROID_BUILD_TOOLS:-"${sdk:?Set ANDROID_HOME}/build-tools/37.0.0"}
verified=$(LC_ALL=C "$tools/apksigner" verify --verbose --print-certs "$apk")
grep -Fxq 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$verified" ||
    die 'APK Signature Scheme v2 verification failed.'
grep -Fxq 'Number of signers: 1' <<< "$verified" || die 'Expected exactly one APK signer.'
# Build Tools 37 labels the certificate by signing scheme; older releases
# called it Signer #1. SourceStamp digests never match these scheme labels.
actual=$(awk '/^[[:space:]]*(Signer #[0-9]+|V[0-9]+([.][0-9]+)* Signer( #[0-9]+)?):? certificate SHA-256 digest: / { print $NF }'     <<< "$verified" | sort -u)
[[ $actual == "$expected" ]] || die 'APK signer mismatch or multiple signing certificates.'
"$tools/zipalign" -c -P 16 4 "$apk"
badging=$(LC_ALL=C "$tools/aapt2" dump badging "$apk")
read -r manifest <<< "$badging"
[[ $manifest =~ ^package:\ name=\'com\.saulhdev\.neofeed\'\ versionCode=\'([1-9][0-9]*)\'\ versionName=\'([^\']*)\' ]] ||
    die 'Unexpected application ID or release version.'
tag=v${BASH_REMATCH[2]}
[[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9][A-Za-z0-9.-]*)?$ ]] || die 'Malformed APK version name.'
[[ -z $expected_tag || $tag == "$expected_tag" ]] || die 'APK versionName does not match the release tag.'
printf '%s\n' "$tag"
