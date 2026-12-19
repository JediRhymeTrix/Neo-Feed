# APK release signing
The December 19 overlay build used a different signing certificate. Its
original signing key has not been recovered. A new key cannot update it.

Keep the replacement PKCS#12 and its password separately under the
owner's control. Use a persistent machine or a protected CI environment
with an off-machine encrypted backup. Do not add either to source,
build outputs, ordinary cloud file storage, or chat.

1. Use JDK 21 / Android SDK 37.0 and 37.1. Build with:
   ./gradlew :app:assembleRelease
2. Create the replacement key only on the chosen custody host. Standard
   interactive keytool -genkeypair -storetype PKCS12 -keyalg RSA
   -keysize 3072 -validity 10000 -alias neo-feed-overlay may be used.
3. Record the public certificate SHA-256 using keytool -list -v.
   The signing script requires this fingerprint and refuses a wrong key.
4. Run release-tools/sign-neo-feed.sh UNSIGNED_APK OUTPUT_APK KEYSTORE CERT_SHA256
5. Only install once signature and package identity have been verified.
   Back up the existing Neo Feed install's data before a one-time migration.
   Keep the same key for later updates.

The source workspace can be restored from a Git bundle. No signing
material is included in that bundle.

## GitHub Actions on this fork

The trusted default branch's pushes and manual runs test, build and sign with the
existing release key. Untrusted branches, forks and pull requests run checks only
and never receive release credentials. No unsigned build or kit is uploaded.

In Settings → Environments, create `neo-feed-release` and restrict deployment
branches to the trusted default branch **only**. Do not allow tags or other
branches. Use required reviewer approval and branch/tag protection as appropriate.
Add two environment secrets:

- `NEO_SIGN_KEYSTORE_B64`: one-line base64 encoding of your **existing** PKCS#12
  containing the `neo-feed-overlay` alias.
- `NEO_SIGN_KEYSTORE_PASSWORD`: the existing PKCS#12 password.

Keep the original backup. Do not paste the key, base64, or password into chat, commits,
logs or ordinary repository variables. Missing credentials or a mismatched signer
fail closed. Signing uses the pinned certificate
`ea7d59134f6a6021c66a81460403e1c8bc4c194c1743fe7e61a92593e45158af`.
Only the verified APK and SHA-256 are uploaded; decrypted inputs are removed at
the end of the signing step.

For a prerelease, first let the default-branch run for the release commit finish.
Then push a new `v<versionName>` tag pointing to that exact commit. The tag job
does not receive signing secrets; it checks default-branch ancestry, retrieves
the same commit's signed artifact, and checks the checksum, package, version,
alignment, v2 scheme and signer again before publishing those exact bytes. If
the signing run hasn't completed, rerun the tag workflow afterward. Artifacts
are retained for 30 days. Increment Android's versionCode for every new update.

### One-time key setup for this repository

The signing environment is `neo-feed-release` and permits only `main`.
From Termux, authenticate GitHub CLI as the repository owner, then download
and run `release-tools/configure-actions-signing.sh` using the same private
SSH key that opened your encrypted signing backup. It verifies the certificate
before sending the two encrypted environment secrets directly to GitHub.
Never paste credentials into chat, Git, or a workflow file.

For a simpler release, choose **Actions → Android CI and signed releases →
Run workflow** from **main**, and select **Publish the signed APK as a
prerelease for this version**. The APK is signed, uploaded by the signing
job, and independently verified in the separate publication job. An existing
version tag is never changed.
