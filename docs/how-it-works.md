[← Install and setup](setup.md) · [Back to README](../README.md) · [Development →](development.md)

# How it works

## The end of the timer

The end starts 30 seconds before the time is up and runs these steps:

| Step | What happens |
|------|--------------|
| 1. Fade | The media volume goes down one step at a time until it reaches zero at the end time. |
| 2. Pause | Sleep Timer takes the audio focus and sends the media "pause" key. After 1.5 seconds it checks whether music is still playing and tries once more if it is. |
| 3. Lock | The accessibility service turns off the screen the way the power button does. |
| 4. Volume | 3 seconds later, the volume goes back to where it was before the fade. |

Only the media volume changes. Ring, alarm and notification volumes are never touched.

If the player ignores both the audio focus and the pause key, putting the volume back would start the sound again at full level. In that case the volume stays at zero and a **Restore volume** notification appears. Tap it in the morning to get the volume back.

## Changing your mind

- **+5 min** in the notification adds five minutes, up to 8 hours left. During the fade it also puts the volume back right away.
- **Stop** in the app, the notification or the tile cancels the timer at any point and puts the volume back.
- The dial is locked during the countdown, so a touch in the dark cannot change the time. Use **+5 min**, or **Stop** and set a new time.

## Keeping time at night

A phone lying still with the screen off goes into Doze, and Android postpones most background work. Sleep Timer uses:

- **An exact alarm** that wakes the phone 30 seconds before the end, even in Doze. Android 9–11 need no permission for it. Android 12 has the **Alarms & reminders** permission, which is on unless you turned it off. Android 13+ grants it to alarm and timer apps.
- **A foreground service** with the countdown notification. It keeps the app running while the timer counts down.
- **Saved state.** The running timer is saved, so if Android stops the app, the alarm still fires and the timer ends on time.

When something does not go as planned:

| Situation | What Sleep Timer does |
|-----------|-----------------------|
| The screen lock service is off | Media pauses and the volume comes back, but the screen stays on. A **Screen was not turned off** notification leads to Setup. |
| The system refuses to start the service at the alarm | The timer ends right away, 30 seconds early and without the fade: pause, lock, volume. |
| Android stopped the app in the middle of the fade | The next time the app starts, a **Restore volume** notification offers to put the volume back. |
| **Alarms & reminders** is off (Android 12) | An inexact alarm is used. The timer can end a few minutes late. |

## Known limitations

- **Players that ignore audio focus and media keys** keep playing. The volume stays at zero and the **Restore volume** notification appears.
- **A reboot cancels the timer.** It does not start again after the phone restarts.
- **Force stop cancels the timer.** "Force stop" in App info, and the cleaners some makers ship, also remove the app's alarms. Exempting Sleep Timer from battery optimization helps on those phones.
- **With notifications off**, the **Restore volume** warning is not shown either. If a player ignored the pause, raise the volume with the volume buttons.
- **The screen lock service** can be blocked on some devices by policies such as Android's Advanced Protection. Pausing media still works.

## Layouts

The screen layout follows the window size, so it also changes when you rotate, fold or resize:

- **Portrait phones and tablets, folded foldables:** the dial on top, the controls below.
- **Landscape phones and tablets, unfolded foldables:** the dial on the left, the controls on the right.

The chosen time and a running countdown survive rotation and folding.

## See Also

- [Install and setup](setup.md): turning on the screen lock service and the other Setup items
- [Development](development.md): logs that show each step of the end
