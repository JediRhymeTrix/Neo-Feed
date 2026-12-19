#!/usr/bin/env bash
# Package an aligned, non-installable signing kit. Never reads the real release key.
set -euo pipefail
umask 077
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -eq 3 ]] || die 'Usage: build-signing-kit.sh TAG UNSIGNED_APK OUTPUT_DIRECTORY'
tag=$1
input=$2
out=$3
[[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9][A-Za-z0-9.-]*)?$ ]] || die 'Invalid version tag.'
[[ -f $input && ! -L $input ]] || die 'Expected a regular APK input.'
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
tools="${ANDROID_BUILD_TOOLS:-${sdk}/build-tools/37.0.0}"
for tool in aapt2 apksigner zipalign; do
    [[ -x "$tools/$tool" ]] || die "Missing Android build tool: $tool"
done
for tool in keytool python3 sha256sum zip unzip; do
    command -v "$tool" >/dev/null || die "Missing command: $tool"
done
lookup=$(LC_ALL=C "$tools/aapt2" dump badging "$input") || die 'Cannot inspect release APK manifest.'
read -r manifest <<< "$lookup"
[[ $manifest =~ ^package:\ name=\'com\.saulhdev\.neofeed\'\ versionCode=\'([1-9][0-9]*)\'\ versionName=\'([^\']*)\' ]] ||
    die 'Unexpected application ID or bad release version.'
version=${BASH_REMATCH[1]}
[[ v${BASH_REMATCH[2]} == "$tag" ]] || die 'Tag does not match APK versionName.'
if "$tools/apksigner" verify "$input" >/dev/null 2>&1; then
    die 'Refusing signed APK input. Kits may contain only unsigned signing payloads.'
fi
# Also reject ZIP signatures and APK signing blocks that are present but invalid.
if unzip -Z1 "$input" | LC_ALL=C awk 'toupper($0) ~ /^META-INF\/[^/]+\.(RSA|DSA|EC)$/ { found=1 } END {exit !found}'; then
    die 'Unexpected JAR signer entry in release input.'
fi
python3 - "$input" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as apk, open(sys.argv[1], "rb") as file:
    file.seek(max(apk.start_dir - 16, 0))
    if file.read(16) == b"APK Sig Block 42":
        sys.exit("Unexpected APK signing block in release input.")
PY

here=$(cd -- "$(dirname -- "$0")" && pwd)
mkdir -p -- "$out"
out=$(cd -- "$out" && pwd)
name="Neo-Feed-$tag-Termux-Signing-Kit.zip"
[[ ! -e "$out/$name" && ! -e "$out/$name.sha256" && ! -L "$out/$name" && ! -L "$out/$name.sha256" ]] ||
    die 'A kit or checksum already exists; refusing to overwrite.'
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/kit"
"$tools/zipalign" -f -P 16 4 "$input" "$work/kit/update.payload"
"$tools/zipalign" -c -P 16 4 "$work/kit/update.payload"
cp -- "$here/sign-update-on-phone.sh" "$work/kit/"
cp -- "$here/TERMUX-KIT.md" "$work/kit/README.md"
printf '%s\n' "$tag" > "$work/kit/release-version"
printf '%s\n' "$version" > "$work/kit/release-version-code"
(
    cd "$work/kit"
    sha256sum update.payload > payload.sha256
    sha256sum --strict -c payload.sha256
    zip -q -X -0 "$work/$name" README.md release-version release-version-code sign-update-on-phone.sh payload.sha256 update.payload
)
unzip -tq "$work/$name"

# Prove the exact payload signs and verifies with a throwaway test-only key. The
# actual signer is unavailable in CI, and neither this key nor APK is packaged.
keytool -genkeypair -noprompt -storetype PKCS12 -keystore "$work/smoke.p12" -alias ci-test     -keyalg RSA -keysize 2048 -validity 1 -dname 'CN=Ephemeral Neo Feed CI'     -storepass ci-smoke-only -keypass ci-smoke-only >/dev/null 2>&1
"$tools/apksigner" sign --ks "$work/smoke.p12" --ks-pass pass:ci-smoke-only --ks-key-alias ci-test     --out "$work/smoke.apk" "$work/kit/update.payload"
verification=$("$tools/apksigner" verify --verbose --print-certs "$work/smoke.apk")
grep -qF 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$verification"
"$tools/zipalign" -c -P 16 4 "$work/smoke.apk"

( set -C; cat "$work/$name" > "$out/$name" )
( cd "$out"; set -C; sha256sum "$name" > "$name.sha256"; sha256sum --strict -c "$name.sha256" )
printf 'Verified signing kit: %s/%s\n' "$out" "$name"
