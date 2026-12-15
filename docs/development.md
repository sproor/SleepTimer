[← How it works](how-it-works.md) · [Back to README](../README.md) · [Releasing →](releasing.md)

# Development

## Requirements

- **JDK 17**, for example [Eclipse Temurin](https://adoptium.net/).
- **Android SDK** with platform `android-37.2` and build-tools `36.0.0`. Android Studio installs them, or use `sdkmanager` from the command-line tools.

Gradle itself comes with the wrapper (`gradlew.bat` on Windows, `./gradlew` on Linux and macOS).

Tell Gradle where the SDK is. Either set `ANDROID_HOME`, or create `local.properties` in the project root. The file is git-ignored; never commit it.

```properties
sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk
```

## Build, test and install

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat lintDebug
```

The APK is in `app/build/outputs/apk/debug/`. Install it on a connected phone:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

The unit tests cover the pure logic in `domain/`: the dial math, the timer state machine, the fade plan and the layout rules. They also cover the vendor links on the Setup screen.

## Debug test player

The debug build also installs **ST Debug Player**, a test tone player for checking the end of the timer on emulators without YouTube or Spotify:

- it plays a tone and pauses on audio focus loss or the media pause key;
- **Ignore focus and media keys** makes it keep playing, to test the **Restore volume** path;
- **Lock now** checks the screen lock service.

The release APK does not contain it.

## Project structure

The app is one Gradle module, `app/`, with the package `io.github.sproor.sleeptimer`:

| Package | Contents |
|---------|----------|
| `domain/` | Pure Kotlin, no Android: dial math, the timer state machine, the fade plan, layout rules |
| `data/` | `SettingsRepository` on Preferences DataStore: the last used time and the running timer |
| `timer/` | `TimerController` (the only class that changes the timer state), the foreground service, alarms, notifications |
| `endgame/` | The end of the timer: volume fade, media pause, screen lock through the accessibility service |
| `setup/` | Checks behind the Setup screen and the vendor links |
| `ui/`, `tile/`, `widget/` | Entry points: the Compose screens, the Quick Settings tile, the Glance widget |
| `core/` | Logging, intents and time formatting shared by the others |

Entry points never change the timer themselves: they send commands to `TimerController` and show its state.

## Logs

All log lines use the tag `SleepTimer`:

```powershell
adb logcat -s SleepTimer:V
```

Debug builds log from `DEBUG`, release builds from `WARN`. Change the level at build time with one of `VERBOSE`, `DEBUG`, `INFO`, `WARN` or `ERROR`; any other value fails the build:

```powershell
.\gradlew.bat assembleDebug "-Psleeptimer.logLevel=INFO"
.\gradlew.bat assembleRelease "-Psleeptimer.releaseLogLevel=DEBUG"
```

In PowerShell, keep the quotes around each `-P…` argument: without them, PowerShell splits the argument at the dot.

At `INFO`, the end of the timer logs every step with its duration: the wake lock, the fade, the wait for the end time, the pause, the lock and the volume.

## Continuous integration

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) runs on every push to `main` and on pull requests:

1. validates the Gradle wrapper;
2. installs the SDK packages the build needs;
3. runs `testDebugUnitTest`, `lintDebug`, `assembleDebug` and `assembleRelease`.

The release build runs R8, which can break things a debug build never shows. In CI it is signed with the debug key and only built, never published.

The workflows give the token only the permissions each job needs, pin every action to a commit SHA and check out the code without storing the token in `.git/config`. Pull requests from forks run CI without secrets.

### Dependency updates

[`.github/dependabot.yml`](../.github/dependabot.yml) opens weekly pull requests for the GitHub Actions and the Gradle dependencies in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml). A new version is proposed only after it has been public for 7 days. Minor and patch Gradle updates come as one grouped pull request; CI must pass before you merge it.

## See Also

- [Releasing](releasing.md): signed release builds and GitHub Releases
- [How it works](how-it-works.md): the end sequence the logs describe
