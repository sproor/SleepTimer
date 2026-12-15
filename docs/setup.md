[Back to README](../README.md) · [How it works →](how-it-works.md)

# Install and setup

Sleep Timer runs on **Android 9 and newer**. It is distributed as an APK on GitHub Releases, not on Google Play.

## Install the APK

1. Download `SleepTimer-X.Y.Z.apk` from the latest [GitHub release](../../../releases/latest). To make sure it is the genuine file, see [Check the APK](#check-the-apk).
2. Open the APK on the phone. When Android asks, allow your browser or file manager to install apps.
3. Google Play Protect may suggest scanning the app because it has not seen it before. Scan it, or choose **More details → Install without scanning**.
4. Open Sleep Timer. If it shows **Finish setup**, tap it.

Updates install over the old version as long as they come from the same releases page: Android checks that both are signed with the same key.

## Check the APK

Optional. These checks make sure the APK was built and signed by this project and is not a modified copy. Run them on a computer before you copy the APK to the phone.

**Signing certificate.** Every Sleep Timer release is signed with the same key. Releases after 0.1.0 list the SHA-256 fingerprint of its certificate at the top of the release notes. With the [Android SDK build tools](https://developer.android.com/tools/releases/build-tools) installed, print the fingerprint of the file you downloaded and compare:

```powershell
apksigner verify --print-certs SleepTimer-X.Y.Z.apk
```

The `Signer #1 certificate SHA-256 digest` line must match the fingerprint, ignoring the colons and letter case. If it does not, do not install the file.

**Build provenance.** Releases after 0.1.0 also carry a [GitHub artifact attestation](https://docs.github.com/en/actions/how-tos/secure-your-work/use-artifact-attestations/use-artifact-attestations). With the [GitHub CLI](https://cli.github.com/) it proves that the APK came out of this repository's release workflow and shows the commit it was built from:

```powershell
gh attestation verify SleepTimer-X.Y.Z.apk -R sproor/SleepTimer
```

**Checksum.** `SHA256SUMS.txt` in the release only shows that the download is complete: it sits next to the APK, so it cannot prove where the APK came from. Compare it with:

```powershell
Get-FileHash SleepTimer-X.Y.Z.apk -Algorithm SHA256
```

## Setup items

The Setup screen lists only the items your phone needs. Each one shows its status and a button that opens the right system screen.

| Item | Why | If you skip it |
|------|-----|----------------|
| **Notifications** (Android 13+) | Shows the countdown with **+5 min** and **Stop**, and the warnings after the end | The timer still works, but you only see it in the app and the tile. You also miss the **Restore volume** warning when a player ignores the pause and the volume is left at zero |
| **Alarms & reminders** (Android 12, only if it was turned off) | Ends the timer exactly on time | The timer may end a few minutes late |
| **Screen lock service** | Turns off the screen at the end | Media still pauses, but the screen stays on |
| **Battery optimization** (recommended) | Stops the system from killing the timer at night | Some phones may stop the timer |

### Screen lock service

Tap **Open settings**, find **Sleep Timer screen lock** and turn it on.

Android warns that the service could see and control the screen. Sleep Timer does not read the screen and does not subscribe to any accessibility events. It only uses the "lock screen" action, the same one the power button triggers, so fingerprint and face unlock keep working.

### "Restricted setting" (Android 13+)

For apps installed from a browser or a file manager, Android greys out the accessibility switch. The Setup screen shows these steps:

1. Tap the greyed-out switch once and close the dialog.
2. Open **App info** for Sleep Timer, tap **⋮** in the top corner and choose **Allow restricted settings**.
3. Come back and turn the service on.

### Battery optimization

Tap **Allow** to exempt Sleep Timer. Xiaomi, Samsung, Huawei, OnePlus, Oppo, Realme, Vivo and some other makers add their own background limits on top of Android's. For those phones the Setup screen links to the matching page on [dontkillmyapp.com](https://dontkillmyapp.com/).

## Quick Settings tile

1. Swipe down twice to open Quick Settings and tap the pencil (edit) button.
2. Drag **Sleep Timer** into the active tiles.

The tile shows the last used time. A tap starts the timer with that time; during the countdown the tile shows the minutes left and a tap stops it. A long press opens the app.

## Home screen widget

Long-press an empty spot on the home screen, choose **Widgets** and add **Sleep Timer**. It has three buttons: 15, 30 and 60 minutes. A tap starts the timer; during a countdown it restarts the timer with the new time.

## See Also

- [How it works](how-it-works.md): what happens at the end and why each Setup item matters
- [Development](development.md): build and install the app yourself
