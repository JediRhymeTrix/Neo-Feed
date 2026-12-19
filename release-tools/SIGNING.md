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
