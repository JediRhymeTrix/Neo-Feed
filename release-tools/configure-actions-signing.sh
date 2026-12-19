#!/data/data/com.termux/files/usr/bin/bash
# One-time owner setup: decrypt in Termux private storage and upload directly to GitHub Actions.
set -euo pipefail
umask 077

die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -ge 1 && $# -le 2 ]] || die 'Usage: bash configure-actions-signing.sh TERMUX_PRIVATE_KEY [ENCRYPTED_BACKUP]'
for cmd in gh age keytool tar sha256sum base64; do
    command -v "$cmd" >/dev/null || die "Missing $cmd. In Termux run: pkg install gh age openjdk-21"
done

repo=JediRhymeTrix/Neo-Feed
environment=neo-feed-release
identity=$1
backup=${2:-"$HOME/storage/downloads/Neo-Feed-Signing-Backup.age"}
[[ -f $identity && $identity != *.pub ]] || die 'Use the SSH private key path, not its .pub file.'
[[ -f $backup ]] || die "Encrypted signing backup not found: $backup"
owner=$(gh api user --hostname github.com --jq .login) || die 'Run gh auth login --hostname github.com --git-protocol https --web first.'
[[ $owner == JediRhymeTrix ]] || die "GitHub CLI is signed in as $owner, not JediRhymeTrix."
gh api --hostname github.com "repos/$repo/environments/$environment" --jq '.deployment_branch_policy.custom_branch_policies' |
    grep -Fxq true || die 'The environment is missing its selected-branch protection.'
rules=$(gh api --hostname github.com "repos/$repo/environments/$environment/deployment-branch-policies" \
    --jq '[.branch_policies[] | [.name, .type]] | sort | tojson')
[[ $rules == '[["main","branch"]]' ]] || die 'The signing environment must allow only the exact main branch.'

backup_sum=$(sha256sum "$backup")
[[ ${backup_sum%% *} == c820d793a01f252db69dcdbaf00f6d6af0a31a8b428ec09adddcfae13f2294b7 ]] ||
    die 'Encrypted backup checksum does not match the known signing backup.'
private="$HOME/.neo-feed-release"
mkdir -p -m 700 "$private"
chmod 700 "$private"
work=$(mktemp -d "$private/authorize.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

age -d -i "$identity" "$backup" | tar -xf - -C "$work" -- release.p12 pass
[[ -f "$work/release.p12" && ! -L "$work/release.p12" && -f "$work/pass" && ! -L "$work/pass" ]] ||
    die 'The backup could not be restored.'
fingerprint=$(LC_ALL=C keytool -list -v -storetype PKCS12 -keystore "$work/release.p12" \
    -storepass:file "$work/pass" -alias neo-feed-overlay | awk '/SHA256:/{ print tolower($2); exit }' | tr -d ':')
[[ $fingerprint == ea7d59134f6a6021c66a81460403e1c8bc4c194c1743fe7e61a92593e45158af ]] ||
    die 'Wrong release certificate. Nothing was uploaded.'

# gh encrypts these using the environment public key. Contents never appear in the terminal or arguments.
base64 -w0 "$work/release.p12" | gh secret set NEO_SIGN_KEYSTORE_B64 --env "$environment" --repo "$repo"
gh secret set NEO_SIGN_KEYSTORE_PASSWORD --env "$environment" --repo "$repo" < "$work/pass"
printf 'Both protected GitHub signing secrets were set for %s (%s).\n' "$repo" "$environment"
