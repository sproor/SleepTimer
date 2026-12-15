# Sleep Timer

> Fall asleep to music or video: Sleep Timer fades the sound out, pauses the player and turns off the screen.

A sleep timer for Android. Spin the dial to set the time and tap **Start**. When the time is up, Sleep Timer fades the volume out, pauses whatever is playing in any app, turns off the screen and then puts the volume back.

<p>
  <img src="docs/screenshots/phone-portrait.png" alt="Dial set to 45 minutes on a phone" height="420">
  <img src="docs/screenshots/phone-running.png" alt="Countdown with the Stop button" height="420">
  <img src="docs/screenshots/setup.png" alt="Setup screen" height="420">
</p>
<p>
  <img src="docs/screenshots/phone-landscape.png" alt="Landscape layout: dial on the left, controls on the right" height="260">
  <img src="docs/screenshots/tablet.png" alt="Tablet layout" height="260">
</p>

## Features

- **Endless dial.** Each full turn clockwise adds an hour, counter-clockwise takes time away. Steps of one minute, from 0 to 8 hours, with a light tick on every minute and a stronger one on every hour. The dial remembers the last time you used.
- **Works with any player.** YouTube, Spotify, VLC, podcast apps: in the last 30 seconds the volume fades, then the app asks the player to pause, turns off the screen and restores the volume.
- **Fingerprint and face unlock keep working.** The screen is turned off the same way as with the power button, through an accessibility service that does nothing else.
- **Countdown notification** with **+5 min** and **Stop**. The timer keeps running when you close the app.
- **Quick Settings tile** that starts the timer at the last used time and shows the minutes left.
- **Home screen widget** with 15, 30 and 60 minute buttons.
- **Black AMOLED theme** and layouts for phones, tablets and foldables, in portrait and landscape.

## Install

Sleep Timer runs on **Android 9 and newer**. It is not on Google Play.

1. Download `SleepTimer-X.Y.Z.apk` from the latest [GitHub release](../../releases/latest). To make sure it is the genuine file, see [Check the APK](docs/setup.md#check-the-apk).
2. Open the APK on the phone and allow your browser or file manager to install apps when Android asks.
3. Open Sleep Timer. If it shows **Finish setup**, tap it and go through the items. Only the ones your phone needs are listed.

Each Setup item is explained in [Install and setup](docs/setup.md), including the greyed-out "Restricted setting" switch on Android 13 and newer.

## Privacy

- No `INTERNET` permission: the app never connects to the network. The links on the Setup screen open in your browser.
- App info also lists two permissions that come from WorkManager, a Google library the home screen widget uses: **view network connections** (`ACCESS_NETWORK_STATE`) and **run at startup** (`RECEIVE_BOOT_COMPLETED`). Neither gives network access.
- The accessibility service cannot read window content (`canRetrieveWindowContent="false"`) and receives no accessibility events. It only uses the "lock screen" action.
- No analytics, no accounts, no ads. The only stored data is the last used time and the state of a running timer.

---

## Documentation

| Guide | Description |
|-------|-------------|
| [Install and setup](docs/setup.md) | Installing the APK, the Setup items, the tile and the widget |
| [How it works](docs/how-it-works.md) | The end of the timer, keeping time at night, known limitations |
| [Development](docs/development.md) | Building from source, tests, logs and CI |
| [Releasing](docs/releasing.md) | The signing key, GitHub secrets and publishing a version |

## Security

Please report vulnerabilities privately, as described in the [security policy](SECURITY.md).

## License

[MIT](LICENSE)
