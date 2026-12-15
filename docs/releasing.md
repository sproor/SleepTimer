[← Development](development.md) · [Back to README](../README.md)

# Releasing

A release is a signed APK on GitHub Releases. Pushing a tag `vX.Y.Z` starts [`.github/workflows/release.yml`](../.github/workflows/release.yml), which tests, builds, signs, verifies, attests and publishes it.

The signing key is what lets an update install over the old version, so the workflow keeps it away from everything that does not need it:

- The **Unsigned APK** job runs the tests and the Gradle build with a read-only token and no secrets, so no Gradle plugin or dependency can see the key.
- The **Sign and publish** job checks out no code and runs no Gradle. It signs the APK with `apksigner` from the Android SDK, using the secrets of the `release` environment, which only `v*` tags can use.

## One-time setup: the signing key

Do this once, on your own computer, outside the repository. Never commit the keystore or its passwords.

1. Create the keystore (`keytool` ships with the JDK):

   ```powershell
   keytool -genkeypair -v -keystore "$env:USERPROFILE\keys\sleeptimer-release.jks" -alias sleeptimer -keyalg RSA -keysize 4096 -validity 10000
   ```

   It asks for a store password, a key password and a name for the certificate.

2. **Back up the keystore and both passwords** somewhere safe, for example a password manager. Android only installs an update if it is signed with the same key. If the key is lost, users have to uninstall the app to get new versions.

3. Copy the keystore as base64 to the clipboard. If clipboard sync across devices is on (**Settings → System → Clipboard**), turn it off first. Use this PowerShell command; `certutil -encode` does not work because it adds header lines:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\keys\sleeptimer-release.jks")) | Set-Clipboard
   ```

   After you paste it into the secret in the next section, clear the clipboard. If clipboard history (**Win+V**) is on, also delete the entry there.

   ```powershell
   Set-Clipboard -Value ' '
   ```

## One-time setup: GitHub

### The `release` environment and its secrets

1. Open **Settings → Environments → New environment**, name it `release` and choose **Configure environment**.
2. Under **Deployment branches and tags** choose **Selected branches and tags**, then **Add deployment branch or tag rule**: ref type **Tag**, name pattern `v*`.
3. Optional: under **Deployment protection rules** tick **Required reviewers** and add yourself. Each release then waits for your **Approve and deploy** in the Actions tab, so a stolen SSH key or token alone cannot publish a release.
4. Under **Environment secrets** add four secrets:

   | Secret | Value |
   |--------|-------|
   | `SIGNING_KEYSTORE_BASE64` | the base64 text from step 3 above |
   | `SIGNING_STORE_PASSWORD` | the store password |
   | `SIGNING_KEY_ALIAS` | the alias, `sleeptimer` in the example |
   | `SIGNING_KEY_PASSWORD` | the key password |

5. In **Settings → Secrets and variables → Actions**, delete any repository secrets with the same names. Repository secrets are visible to every workflow on every branch; environment secrets only to jobs the environment lets in.

If a secret is missing, the release workflow stops with a message that names it.

### Rulesets

In **Settings → Rules → Rulesets**:

1. **New ruleset → New tag ruleset**, name `Release tags`, enforcement **Active**. Under **Bypass list** add **Repository admin**. Under **Target tags** add the pattern `v*`. Tick **Restrict creations**, **Restrict updates** and **Restrict deletions**. Only an admin can then create, move or delete a release tag.
2. **New ruleset → New branch ruleset**, name `Protect main`, enforcement **Active**, target **Include default branch**. Tick **Restrict deletions** and **Block force pushes**. Leave the bypass list empty.

## Publishing a version

1. Make sure CI is green on `main`.
2. Tag the commit and push the tag:

   ```powershell
   git tag v1.2.3
   git push origin v1.2.3
   ```

3. If the `release` environment has required reviewers, open the run in the **Actions** tab and choose **Review deployments → Approve and deploy**.

The tag must be `vX.Y.Z` with `Y` and `Z` below 100. The workflow sets `versionName = X.Y.Z` and `versionCode = X*10000 + Y*100 + Z`, so `v1.2.3` becomes version code `10203`. Each new tag must be higher than the last one, or Android refuses the update.

The workflow then:

1. runs the unit tests and builds the unsigned release APK (job **Unsigned APK**);
2. signs it with `apksigner` (APK signature schemes v2 and v3), checks the alignment with `zipalign` and prints the signing certificate;
3. creates a [build provenance attestation](setup.md#check-the-apk) for the APK;
4. publishes `SleepTimer-X.Y.Z.apk` and `SHA256SUMS.txt` as a GitHub release. The notes start with the SHA-256 fingerprint of the signing certificate, followed by the generated list of changes.

## Building a release locally

Without the `SIGNING_*` environment variables, `assembleRelease` signs with the debug key and Gradle prints a warning. Such an APK is only for testing; do not publish it.

```powershell
.\gradlew.bat assembleRelease "-PversionName=1.2.3" "-PversionCode=10203"
```

In PowerShell, keep the quotes around each `-P…` argument: without them, PowerShell splits it at the dot and Gradle fails with "Task '.2.3' not found".

To sign locally with the real key, set `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD` in the shell first. Add `"-Psleeptimer.requireReleaseSigning=true"` to make the build fail instead of falling back to the debug key.

`"-Psleeptimer.unsignedRelease=true"` builds `app-release-unsigned.apk` without any signature, as the release workflow does.

## See Also

- [Development](development.md): building, testing and CI
- [Install and setup](setup.md): what users do with the published APK and how they check it
