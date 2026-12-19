# Neo Feed signing kit

This ZIP is **not installable**. The APK payload must be signed on your phone before installation. Never rename the payload to an APK or install it directly. This kit contains no private keys or passwords.

1. Download the ZIP and its matching .sha256 from the same release. In Termux, change to their folder and run `sha256sum -c Neo-Feed-v<VERSION>-Termux-Signing-Kit.zip.sha256`, replacing `<VERSION>` with the version in the filename.
2. Extract the ZIP intact. If needed, run `termux-setup-storage` and `pkg install age openjdk-21 curl unzip`.
3. From the extracted folder, run `bash sign-update-on-phone.sh ~/.ssh/YOUR_EXISTING_PRIVATE_KEY`. The default encrypted backup is `~/storage/downloads/Neo-Feed-Signing-Backup.age`. An explicit backup path and output path are optional second and third arguments.
4. Install **only** the newly generated APK after the script reports success. The script checks the expected SHA-256 release signing certificate and v2 signature before exporting it.

You must already have the verified Neo Feed signing backup and a matching private key. Do not regenerate the key to fix a signer mismatch, upload it to GitHub, or paste its password into chat. This signing identity updates this fork’s matching install, not stock Neo Feed or a build signed with another identity. An update also requires a higher Android version code than the installed build.
