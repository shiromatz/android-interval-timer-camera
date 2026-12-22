<p align="center">
  <img src="docs/icon.svg" width="84" height="84" alt="">
</p>

<h1 align="center">LongIntervalCamera</h1>

<p align="center">
  English · <a href="README.ja.md">日本語</a> · <a href="https://github.com/shiromatz/android-interval-timer-camera/releases/latest">Download the APK</a>
</p>

Watch a flower open over an hour or follow a garden through the seasons. LongIntervalCamera uses your Android phone’s rear camera to take photos at intervals from one second to several days. Each session saves individual JPEGs and a CSV log.

| New session | During capture | Photos |
| :---: | :---: | :---: |
| ![Start now and take a photo every minute for 30 minutes, with 31 photos expected](docs/screenshots/en/setup.png) | ![Latest flower photo, countdown to the next shot and 15 of 30 photos saved](docs/screenshots/en/capture.png) | ![Grid of 15 flower photos, newest first](docs/screenshots/en/photos.png) |

*The setup screen shows v1.5.0. The capture and photo screens show v1.4.1. All three were taken on an Android 15 emulator. The [flower images](#license) and times are examples.*

## Try It Quickly

1. Open [GitHub Releases](https://github.com/shiromatz/android-interval-timer-camera/releases/latest) on your Android device and download `LongIntervalCamera-release.apk`.
2. Open the APK. If Android prompts you, allow the app you used to open the file to install unknown apps.
3. Install LongIntervalCamera and open it. The [default session](#usage) takes one photo per minute for 30 minutes.

If you downloaded the APK on a computer, you can install it over USB with ADB.

```powershell
adb install -r LongIntervalCamera-release.apk
```

## Features

- Start now or schedule a start. Stop after a duration, at a specific time, after saving a set number of photos, or manually.
- Check framing and file size with a test shot. Lock exposure, focus, and white balance independently. Set the folder name, JPEG quality, and battery and storage limits.
- Follow progress from the ongoing notification. Pause, resume, or use the black screen to keep the display dim.
- Review, share, and delete photos by session. Filter the log to see failed or skipped captures and share the CSV.
- Choose a light or dark theme, or follow the device setting. The app uses Japanese on devices set to Japanese and English otherwise.

## Requirements

- Android 8.0 or later
- A rear camera

## Usage

1. Tap `Test shot` to check the framing. Select any [settings to lock](#locking-settings-from-a-test-shot) and tap `Done`. The app discards the photo but uses its size to estimate storage as long as the JPEG quality stays the same.
2. Tap a highlighted value in the sentence at the top to change the start, interval, or [end condition](#choosing-when-to-stop). Enter a number (including full-width digits) or choose a preset, then tap `Done`. Dates and times also have calendar and clock pickers.
3. Choose a [screen and power mode](#screen-and-power). Check the estimated photo count, storage, and end time. Review [Device status](#device-status) for any warnings. If you see `Check the settings`, correct the indicated value to enable `Start capture`.
4. To change the folder name, JPEG quality, battery and free space limits, or theme, tap the sliders at the top right to open `Advanced settings`.
5. Tap `Start capture`, review the schedule, and tap `Start`. With the defaults, the first photo is due immediately and the 31st at 30 minutes.

| Capture interval | When to end | Advanced settings |
| :---: | :---: | :---: |
| ![Setting a 10-second interval with the number field, stepper or presets](docs/screenshots/en/interval.png) | ![Photos selected with a target of 300 saved photos and an estimate of 600 MB](docs/screenshots/en/end-condition.png) | ![Folder name, JPEG quality, low battery and free space limits, and theme](docs/screenshots/en/settings.png) |

### Locking settings from a test shot

Select `Exposure`, `Focus`, or `White balance` in any combination. The session uses the selected values from the displayed photo from the first shot onward, even after a pause or when the camera reopens. Unchecked settings stay automatic. For a sunrise, for example, you can lock focus and white balance and let exposure follow the changing light.

<img src="docs/screenshots/en/test-shot.png" width="420" alt="Test shot controls on a Pixel 9 with focus and white balance locked and exposure left on automatic">

`Retake` takes a new automatic photo and clears the checkboxes. Tap `Done` to replace your choices, or go back to keep the previous ones. To clear all locks, take another test shot and tap `Done` with nothing checked. Review the locks on the setup screen or before confirming the start. A new session starts with no locks.

A setting is unavailable if the camera cannot report or reapply its value. Image processing can still affect how the photos look.

### Screen and power

Tap `Screen & power` before starting. The app remembers your choice for the next session.

<img src="docs/screenshots/en/screen-power.png" width="300" alt="Screen and power settings showing the three modes and when to use them">

| Mode | How it works |
| --- | --- |
| Keep screen dim (default) | Keeps a dim black screen on to help stabilize timing. Pressing the power button turns the display off and can delay shots. |
| Reduce delays when screen is off | Lets the display turn off normally. At intervals of 1 minute or more, the app uses exact alarms when available to wake up for each shot. This may use more battery. |
| Prioritize battery life | Lets the display turn off normally. Android can group wakeups to save power, so shots may be late. |

Below 1 minute, all modes keep the camera active between shots. Only the display behavior changes. If you previously turned off `Black screen during capture`, the app keeps that behavior with `Prioritize battery life`.

### Device status

In the development build, `Device status` shows the battery level, whether the device is plugged in, and free space. This section is read-only. You can shoot on battery power. Plug in your device for long sessions.

If the battery falls below your limit, the app skips shots until the battery recovers. Check the storage estimate against the space available after reserving the minimum free space set in `Advanced settings`.

If Android is optimizing battery use for the app, a separate `Open power settings` button appears below the warning. You can also open power settings at any time from `Advanced settings`.

### During and after capture

Tap the black screen to check progress. Press and hold for 1.5 seconds and confirm to close it. Capture continues. In any mode, tap `Show black screen` to dim the display without changing the selected mode.

The capture screen shows the latest photo, the countdown to the next shot, the number saved, and any failures. You can pause or resume from this screen or the notification. To finish early, tap `End` and confirm with `Stop`.

Tap `Photos` during capture or `Previous session` on the setup screen. Tap a thumbnail to open it, or use `Select` or a long press to share or delete photos. Open `Other sessions` to review earlier sessions.

The app sends a notification when a session finishes, stops with an error, or is interrupted by a device restart. After a restart, open the app and tap `Resume` to continue an unfinished session.

### Choosing when to stop

| End condition | What to set |
| --- | --- |
| Duration | Enter whole seconds, minutes, hours, or days, or tap 30 min (default), 1 hour, 1 day, 1 week, 30 days, or 365 days. |
| End date | Type a date and time to the minute, or pick them from a calendar and a clock. |
| Photos | Enter the number of photos to save, or tap 100, 300, 600, or 1,000. |
| Manual | Check the capture rate and keep an eye on free space. Tap `End` on the capture screen when you are done. |

The first shot is due at the start. A shot scheduled exactly at the end of a timed session is included. For example, a 5-minute session at 10-second intervals has 31 scheduled shots.

`Photos` includes only photos successfully saved during this session. Existing files do not count, and deleting a photo does not reduce the total. At 10-second intervals, the 31st photo is due after 5 minutes at the earliest. A pause, skipped shot, or failure can delay the finish. The app continues on the original schedule until it reaches the target.

Low storage stops capture. In `Photos` and `Manual`, repeated capture or save failures can also pause the session.

If the app is interrupted between saving a photo and updating the count, the folder can contain an extra photo. If this happens on the final shot, the app pauses and asks you to check the photos. Resume only if one is missing.

### Capturing every few seconds

Select `Seconds` and enter 1–59. Start and end times still use whole minutes. The camera stays open between shots, so the [warm-up](#camera-warm-up) only runs when the camera opens or reopens.

If the next shot is due while the app is still preparing the camera, capturing, or saving a photo, the app skips that shot and keeps the original schedule. Shots skipped this way do not appear in the missed capture count or as separate CSV entries.

At a **1-second interval**, the confirmation screen warns that the device may heat up and some shots may be missed.

Use blackout mode to keep the screen on at low brightness. Timing may vary when the screen is off. Short intervals keep the camera active, which can increase heat and battery use. At 10-second intervals, one hour includes up to 361 photos, or about 722 MB at 2 MB per JPEG. Actual file sizes vary.

### Camera warm-up

For intervals of a minute or more, the app uses its own timer while the screen is on, including in black screen mode. It opens the camera up to 6 seconds before each scheduled shot and releases it after saving. The camera indicator may appear during preparation. The app waits until the scheduled time to request the photo. If you start immediately, camera setup begins when you tap `Start`.

When the display turns off, the app sets one wakeup alarm for the start of preparation. It keeps the CPU awake from preparation through saving and lets it sleep between shots. If exact alarms are unavailable, the app uses a flexible alarm. Android can limit even exact alarms in deep sleep. Camera startup or saving can also delay shots.

Each time the app opens the camera, including for a test shot, it allows up to 5 seconds after camera setup for the remaining automatic settings to settle. It looks for five consecutive frames in which the device reports no adjustments in progress. If the wait times out, the app still requests the photo.

## Storage

Each session saves JPEGs in shared storage. You can browse them with a file manager.

```text
Pictures/LongIntervalCamera/{session_id}/yyyyMMdd_HHmmss_SSS.jpg
```

The default folder name is based on the start time, for example `session_20260505_120000`. To choose a name, open `Advanced settings` before you start.

Tap `Log` on the capture screen or in the photo grid to review the session. The app saves `capture_log.csv` with the photos or in app storage. `Share CSV` exports the entire log as `{session_id}_capture_log.csv`, even when `Missed only` is selected.

To check timing, compare `scheduled_time` with `actual_time`. For a successful shot, `actual_time` is recorded just before the app requests the photo. The shutter may open and the file may be saved later.

## Notes

- Device power-saving settings and Doze may delay captures.
- For long-running operation, keep the device charging.
- For stable operation, exclude this app from battery optimization if needed.
- This app does not create videos. Use an external PC tool if you want to turn captured images into a timelapse video.

## For Developers

### Build

The app uses Kotlin, Android Views, and CameraX. See the [technical specification (Japanese)](docs/LongIntervalCamera_spec.md) for scheduling, storage, and error handling.

Build the debug APK with JDK 17 and Android SDK Platform 36 installed.

```powershell
.\gradlew.bat :app:assembleDebug
```

To include unit tests and lint, run the following command.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

The debug build writes the APK here.

```text
app/build/outputs/apk/debug/app-debug.apk
```

For a signed local release, set `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` before running the build.

```powershell
.\gradlew.bat :app:assembleRelease
```

The release build writes the APK here.

```text
app/build/outputs/apk/release/app-release.apk
```

The public `applicationId` is `com.shiromatz.longintervalcamera`.

### Install a Locally Built APK

Enable USB debugging, connect an Android device, and install with ADB.

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Use this command to list connected devices.

```powershell
adb devices -l
```

### Release

[GitHub Actions](.github/workflows/android-apk.yml) builds and publishes a signed APK when a `v*` tag is pushed.

Register the following GitHub repository secrets first.

```text
RELEASE_KEYSTORE_BASE64
RELEASE_KEYSTORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

`RELEASE_KEYSTORE_BASE64` is the Base64-encoded release keystore. The following PowerShell commands generate a new key. For updates to an existing app, keep using the original signing key.

```powershell
New-Item -ItemType Directory -Force .release
keytool -genkeypair -v -keystore .release\longintervalcamera-release.jks -alias longintervalcamera -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LongIntervalCamera, O=shiromatz, C=JP"
```

`keytool` is included in the JDK and Android Studio. Set `RELEASE_KEY_ALIAS` to `longintervalcamera`. Set `RELEASE_KEYSTORE_PASSWORD` and `RELEASE_KEY_PASSWORD` to the passwords entered when creating the keystore.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes(".release\longintervalcamera-release.jks"))
```

When the tag is pushed, GitHub Release assets will include `LongIntervalCamera-release.apk` and `LongIntervalCamera-release.apk.sha256`. Replace the example tag with an unused version for the release.

```powershell
git tag v1.0.1
git push origin v1.0.1
```

## CI/CD for documentation and local development

On pushes to `main` and pull requests, [the path filter](scripts/ci-impact.mjs) skips the Android build only when all changes fall into these groups.

- `.md` or `.txt` files under `docs/` or `notes/`, and `AGENTS.md`, `PLANS.md`, or `README.md` at the repository root
- `settings.json`, `extensions.json`, `launch.json`, or `tasks.json` under `.vscode/`
- Files under `.devcontainer/`, `local-dev/`, or `scripts/local-dev/`

Keep the local development directories for manual use. Runtime code, build scripts, and CI must not import them.

Changes to `README.ja.md`, screenshots, or any other file outside these groups trigger the normal build. The build also runs if Git cannot compare revisions, on manual runs, and for release tags. Run the path filter tests with `node --test scripts/ci-impact.node-test.mjs`.

## License

This project is released under the MIT License. See [LICENSE](LICENSE) for details.

The flower photos in the screenshots are frames extracted from Ajith Samuel’s [*Opening up to the world... a macro time lapse.*](https://commons.wikimedia.org/wiki/File:Time-lapse_of_a_flower_blooming.webm) on Wikimedia Commons, licensed under [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/). The app crops the frames to fit its preview and thumbnails.

The app includes the typefaces [Zen Maru Gothic](https://github.com/googlefonts/zen-marugothic) and [Saira](https://github.com/Omnibus-Type/Saira), distributed under the SIL Open Font License 1.1. The license texts are in [app/src/main/assets/licenses](app/src/main/assets/licenses). Zen Maru Gothic is reduced to commonly used characters, and its line metrics are adjusted so that digits and kanji sit in the middle of the line. Use [scripts/subset-fonts.py](scripts/subset-fonts.py) to rebuild it.
