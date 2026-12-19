#!/usr/bin/env bash
# This entry point is used only by the protected signing step. Do not enable xtrace.
set +x
set -euo pipefail
umask 077
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# == 3 ]] || die 'Usage: sign-ci-apk.sh UNSIGNED_APK OUTPUT_DIRECTORY CERT_SHA256'
input=$1 out=$2 expected=$3
[[ $expected =~ ^[0-9a-f]{64}$ ]] || die 'Invalid expected signing certificate.'
if [[ -z ${NEO_SIGN_KEYSTORE_B64:-} || -z ${NEO_SIGN_KEYSTORE_PASSWORD:-} ]]; then
    die 'Configure the existing signing key and password in the neo-feed-release GitHub environment; no APK was created.'
fi
[[ $NEO_SIGN_KEYSTORE_PASSWORD != *$'\n'* && $NEO_SIGN_KEYSTORE_PASSWORD != *$'\r'* ]] ||
    die 'The signing password must be a single line.'
here=$(cd -- "$(dirname -- "$0")" && pwd)
work=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/neo-feed-signer.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
if ! printf '%s' "$NEO_SIGN_KEYSTORE_B64" | base64 --decode > "$work/release.p12"; then
    die 'The keystore secret is not valid base64.'
fi
printf '%s\n' "$NEO_SIGN_KEYSTORE_PASSWORD" > "$work/pass"
unset NEO_SIGN_KEYSTORE_B64 NEO_SIGN_KEYSTORE_PASSWORD
NEO_SIGN_PASS_FILE="$work/pass" NEO_SIGN_ALIAS=neo-feed-overlay \
    "$here/sign-neo-feed.sh" "$input" "$work/signed.apk" "$work/release.p12" "$expected"
tag=$("$here/verify-apk.sh" "$work/signed.apk" "$expected")
mkdir -p -- "$out"
out=$(cd -- "$out" && pwd)
name="Neo-Feed-$tag.apk"
[[ ! -e "$out/$name" && ! -e "$out/$name.sha256" && ! -L "$out/$name" && ! -L "$out/$name.sha256" ]] ||
    die 'A signed APK or checksum already exists; refusing to overwrite.'
( set -C; cat "$work/signed.apk" > "$out/$name" )
( cd "$out"; set -C; sha256sum "$name" > "$name.sha256"; sha256sum --strict -c "$name.sha256" )
