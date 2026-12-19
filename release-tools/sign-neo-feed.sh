#!/usr/bin/env bash
# Sign on the key custodian's computer. Never echo or pass a password on the command line.
set -euo pipefail
if [ "$#" -ne 4 ]; then
  echo "Usage: $0 UNSIGNED_APK OUTPUT_APK KEYSTORE EXPECTED_CERT_SHA256" >&2
  exit 2
fi
input=$1 output=$2 key=$3 expected=$(printf '%s' "$4" | tr -d ':' | tr '[:upper:]' '[:lower:]')
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Pin a valid signing certificate SHA-256.' >&2; exit 2; }
[[ ! -e "$output" ]] || { echo 'Output exists; choose a new APK filename.' >&2; exit 2; }
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
: "${sdk:?Set ANDROID_HOME to your Android SDK}"
build_tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/37.0.0}"
alias="${NEO_SIGN_ALIAS:-neo-feed-overlay}"
tmp=$(mktemp -d); chmod 700 "$tmp"; trap 'rm -rf "$tmp"' EXIT
if [ -n "${NEO_SIGN_PASS_FILE:-}" ]; then
  pass_file=$NEO_SIGN_PASS_FILE
else
  read -r -s -p 'Neo Feed signing key password: ' pass
  printf '\n' >&2
  pass_file="$tmp/key.pass"
  (umask 077; printf '%s\n' "$pass" > "$pass_file")
  unset pass
fi
actual=$(LC_ALL=C keytool -list -v -storetype PKCS12 -keystore "$key" -storepass:file "$pass_file" -alias "$alias" |
  awk '/SHA256:/{print $2; exit}' | tr -d ':' | tr '[:upper:]' '[:lower:]')
[ "$actual" = "$expected" ] || { echo 'Wrong signer; nothing was published.' >&2; exit 1; }
"$build_tools/zipalign" -f -P 16 4 "$input" "$tmp/aligned.apk"
"$build_tools/apksigner" sign --ks "$key" --ks-type PKCS12 --ks-pass "file:$pass_file" --ks-key-alias "$alias" --out "$tmp/signed.apk" "$tmp/aligned.apk"
"$build_tools/zipalign" -c -P 16 4 "$tmp/signed.apk"
"$build_tools/apksigner" verify --verbose --print-certs "$tmp/signed.apk"
"$build_tools/aapt2" dump badging "$tmp/signed.apk" | grep "^package: name='com.saulhdev.neofeed'"
cp "$tmp/signed.apk" "$output"
