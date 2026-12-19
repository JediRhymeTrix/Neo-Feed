#!/data/data/com.termux/files/usr/bin/bash
# Sign a prepared Neo Feed update with the owner's existing key, entirely on this phone.
set -euo pipefail
umask 077
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -ge 1 && $# -le 3 ]] || die 'Usage: bash sign-update-on-phone.sh TERMUX_PRIVATE_KEY [ENCRYPTED_BACKUP] [OUTPUT_APK]'
for bin in age java curl unzip tar sha256sum; do
    command -v "$bin" >/dev/null || die "Missing $bin. In Termux run: pkg install age openjdk-21 curl unzip"
done

kit=$(cd -- "$(dirname -- "$0")" && pwd)
downloads="$HOME/storage/downloads"
identity=$1
backup=${2:-"$downloads/Neo-Feed-Signing-Backup.age"}
tag=
if [[ -r "$kit/release-version" ]]; then
    IFS= read -r tag < "$kit/release-version"
    [[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[A-Za-z0-9][A-Za-z0-9.-]*)?$ ]] ||
        die 'Invalid signing kit version.'
fi
output=${3:-"$downloads/Neo-Feed-${tag:-Personal-Update}.apk"}
payload="$kit/update.payload"
[[ -f $identity && $identity != *.pub ]] || die 'Choose the matching SSH private key file, without .pub.'
[[ -f $backup ]] || die "Encrypted backup not found: $backup"
[[ -r $payload && -r "$kit/payload.sha256" ]] || die 'Extract the entire signing kit together first.'
[[ -d "$(dirname -- "$output")" && ! -e $output ]] || die 'Choose a new output file in an existing directory.'

check() {
    local path=$1 expected=$2 actual
    actual=$(sha256sum "$path")
    [[ ${actual%% *} == "$expected" ]]
}
backup_sha=c820d793a01f252db69dcdbaf00f6d6af0a31a8b428ec09adddcfae13f2294b7
pinned_signer=ea7d59134f6a6021c66a81460403e1c8bc4c194c1743fe7e61a92593e45158af
jar_sha=2defad215d7ff52968a409cde528cdaef7918b115e276b8e3378ca7a178e4180
archive_sha=01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060

check "$backup" "$backup_sha" || die 'The backup does not match the verified Neo Feed signing backup.'
read -r payload_sha payload_file < "$kit/payload.sha256"
[[ -z $payload_file || $payload_file == update.payload ]] || die 'Unexpected signing payload filename.'
[[ $payload_sha =~ ^[a-f0-9]{64}$ ]] && check "$payload" "$payload_sha" || die 'The update payload failed integrity verification.'

# Keep everything that can access the signing key in Termux's private app directory.
private="$HOME/.neo-feed-release"
mkdir -p -m 700 "$private"
chmod 700 "$private"
work=$(mktemp -d "$private/sign.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
signer="$private/apksigner-r37.jar"
if ! check "$signer" "$jar_sha" 2>/dev/null; then
    printf '%s\n' 'Downloading Android Build Tools from Google (first run only)…'
    curl --proto '=https' --fail --location --retry 2 --max-time 180 \
        https://dl.google.com/android/repository/build-tools_r37_linux.zip -o "$work/buildtools.zip"
    check "$work/buildtools.zip" "$archive_sha" || die 'Android Build Tools archive failed integrity verification.'
    unzip -p "$work/buildtools.zip" android-37.0/lib/apksigner.jar > "$work/apksigner.jar"
    check "$work/apksigner.jar" "$jar_sha" || die 'The APK signing tool failed integrity verification.'
    mv -- "$work/apksigner.jar" "$signer"
    rm -- "$work/buildtools.zip"
fi

# age is interactive if the SSH key is passphrase protected. The clear archive is never written.
age -d -i "$identity" "$backup" | tar -xf - -C "$work" -- release.p12 pass
[[ -f "$work/release.p12" && ! -L "$work/release.p12" && -f "$work/pass" && ! -L "$work/pass" ]] ||
    die 'The encrypted backup does not contain the required signing files.'
java -jar "$signer" sign --ks "$work/release.p12" --ks-type PKCS12 --ks-pass "file:$work/pass" \
    --ks-key-alias neo-feed-overlay --out "$work/verified.apk" "$payload"
verification=$(java -jar "$signer" verify --verbose --print-certs "$work/verified.apk")
actual=$(printf '%s\n' "$verification" | awk '/certificate SHA-256 digest: / {print $NF}')
[[ $actual == "$pinned_signer" ]] || die 'Signer mismatch. No APK was copied to Downloads.'
printf '%s\n' "$verification" | grep -F 'Verified using v2 scheme (APK Signature Scheme v2): true' >/dev/null ||
    die 'APK Signature Scheme v2 verification failed.'
# Only a fully verified APK crosses into Android shared storage; never overwrite an existing file.
( set -C; cat "$work/verified.apk" > "$output" )
printf 'Signed and verified: %s\n' "$output"
