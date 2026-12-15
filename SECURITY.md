# Security policy

## Supported versions

Only the latest release on [GitHub Releases](https://github.com/sproor/SleepTimer/releases/latest) gets security fixes.

## Reporting a vulnerability

Please report it privately through GitHub: open the repository's **Security** tab and choose **Report a vulnerability**, or go straight to [the private report form](https://github.com/sproor/SleepTimer/security/advisories/new). Do not open a public issue for a security problem.

Please include the app version, the Android version and device, and the steps to reproduce. You will get an answer in the report thread. Once a fix is released, the advisory is published with credit to you, unless you ask otherwise.

## What counts

For example:

- another app on the phone can start, stop or change the timer, or make Sleep Timer do something on its behalf;
- the screen lock service does more than turn the screen off, or reads anything;
- the app sends or stores data it should not (it has no `INTERNET` permission);
- a published APK that is not signed with the project's key or does not match its attestation (see [Check the APK](docs/setup.md#check-the-apk)).

Problems in Android itself, in the phone maker's software or in apps that ignore the media pause are out of scope.
