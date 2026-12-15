[← Development](development.md) · [Back to README](../README.md)

# Releasing

A release is a signed APK on GitHub Releases. Pushing a tag `vX.Y.Z` starts [`.github/workflows/release.yml`](../.github/workflows/release.yml), which tests, builds, signs, verifies and publishes it.

## One-time setup: the signing key

Do this once, on your own computer, outside the repository. Never commit the keystore or its passwords.

1. Create the keystore (`keytool` ships with the JDK):

   ```powershell
   keytool -genkeypair -v -keystore "$env:USERPROFILE\keys\sleeptimer-release.jks" -alias sleeptimer -keyalg RSA -keysize 4096 -validity 10000
   ```

   It asks for a store password, a key password and a name for the certificate.

2. **Back up the keystore and both passwords** somewhere safe, for example a password manager. Android only installs an update if it is signed with the same key. If the key is lost, users have to uninstall the app to get new versions.

3. Encode the keystore as base64. Use this PowerShell command; `certutil -encode` does not work because it adds header lines:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\keys\sleeptimer-release.jks")) | Set-Clipboard
   ```

4. In the GitHub repository open **Settings → Secrets and variables → Actions** and add four repository secrets:

   | Secret | Value |
   |--------|-------|
   | `SIGNING_KEYSTORE_BASE64` | the base64 text from step 3 |
   | `SIGNING_STORE_PASSWORD` | the store password |
   | `SIGNING_KEY_ALIAS` | the alias, `sleeptimer` in the example |
   | `SIGNING_KEY_PASSWORD` | the key password |

   If one is missing, the release workflow stops with a message that names it.

## Publishing a version

1. Make sure CI is green on `main`.
2. Tag the commit and push the tag:

   ```powershell
   git tag v1.2.3
   git push origin v1.2.3
   ```

The tag must be `vX.Y.Z` with `Y` and `Z` below 100. The workflow sets `versionName = X.Y.Z` and `versionCode = X*10000 + Y*100 + Z`, so `v1.2.3` becomes version code `10203`. Each new tag must be higher than the last one, or Android refuses the update.

The workflow then:

1. runs the unit tests and builds the release APK with your key;
2. prints the signing certificate with `apksigner verify --print-certs`;
3. publishes `SleepTimer-X.Y.Z.apk` and `SHA256SUMS.txt` as a GitHub release with generated notes.

## Building a release locally

Without the `SIGNING_*` environment variables, `assembleRelease` signs with the debug key and Gradle prints a warning. Such an APK is only for testing; do not publish it.

```powershell
.\gradlew.bat assembleRelease "-PversionName=1.2.3" "-PversionCode=10203"
```

In PowerShell, keep the quotes around each `-P…` argument: without them, PowerShell splits it at the dot and Gradle fails with "Task '.2.3' not found".

To sign locally with the real key, set `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` in the shell first. Add `"-Psleeptimer.requireReleaseSigning=true"` to make the build fail instead of falling back to the debug key.

## See Also

- [Development](development.md): building, testing and CI
- [Install and setup](setup.md): what users do with the published APK
