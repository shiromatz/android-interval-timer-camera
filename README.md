# LongIntervalCamera

English | [日本語](README.ja.md)

LongIntervalCamera is a personal Android app that turns an Android phone into a long-term interval still-image camera.

Install the APK directly on your phone. The app takes photos with the rear camera at the interval you choose and saves JPEGs and a CSV log for each session.

## Try It Quickly

1. Open [GitHub Releases](https://github.com/shiromatz/android-interval-timer-camera/releases/latest).
2. Download the latest `LongIntervalCamera-release.apk` to your Android device.
3. Open the downloaded APK and install it.
4. If Android asks for permission to install an unknown app, allow installation for this APK.

If you downloaded the APK to a PC and want to install it with ADB:

```powershell
adb install -r LongIntervalCamera-release.apk
```

## Features

- JPEG capture with the rear camera only
- Start immediately or at a scheduled time, then stop by duration, date and time, saved photo count, or manual control
- Capture intervals in seconds, minutes, or hours
- Session-specific save folders
- CSV logging for capture success, failure, and skipped captures
- Long-running capture via foreground service and notification
- Pause, resume, and stop controls
- Blackout mode
- Detection of unfinished sessions after device reboot
- Test shot to check framing and file size
- Thumbnail view of saved photos, with sharing and deleting
- Capture log with a missed-captures filter and CSV sharing
- Light and dark themes, following the device setting by default
- Japanese UI when the device language is Japanese, and English otherwise

## Requirements

- Android 8.0 or later
- Device with a rear camera

Development and testing primarily target Pixel 6a.

## Usage

1. Open the app and tap `Check framing with a test shot`. Test shots are not saved.
2. Choose when to start, the capture interval, and an `End condition`. Check the schedule and estimated storage as you type.
3. Resolve any warnings in the device check.
4. To change the save folder name, JPEG quality, minimum battery level, minimum free space, or theme, open the advanced settings.
5. Tap `Start capture`.
6. During capture, the main screen shows the time to the next photo, progress, missed captures, and the latest photo. The notification also shows the status and lets you pause or resume.
7. Use blackout mode when you want to reduce screen output. Press and hold the screen to close it.

Tap `Photos` to see photos, newest first. Tap a photo to open it. To share or delete, tap `Select` or press and hold a photo. `Other sessions` opens earlier sessions.

The app notifies you when a session finishes, stops because of an error, or is interrupted by a device restart.

Each time the app opens the camera, including for a test shot, it allows up to 5 seconds after camera setup for auto exposure, autofocus, and auto white balance to settle. It looks for five consecutive frames in which the device reports no adjustments in progress. If the wait times out, the app still requests the photo.

### Choosing when to stop

| End condition | What to set |
| --- | --- |
| Duration | Enter whole seconds, minutes, hours, or days, or tap 1 hour, 1 day (default), 1 week, or 30 days. |
| End date | Pick a date and time to the minute. |
| Count | Enter the number of photos to save, or tap 100, 300, 600, or 1000. |
| Manual | Check the estimated photos and storage per hour. Tap `End session` when you are done. |

The first shot is due at the start. A shot scheduled exactly at the end of a timed session is included. For example, a 5-minute session at 10-second intervals has 31 scheduled shots.

`Count` includes only photos successfully saved during this session. Existing files do not count, and deleting a photo does not reduce the total. At 10-second intervals, the 31st photo is due after 5 minutes at the earliest. A pause, skipped shot, or failure can delay the finish. The app continues on the original schedule until it reaches the target.

Low storage stops capture. In `Count` and `Manual`, repeated capture or save failures can also pause the session.

If the app is interrupted between saving a photo and updating the count, the folder can contain an extra photo. If this happens on the final shot, the app pauses and asks you to check the photos. Resume only if one is missing.

### Capturing every few seconds

Select `sec` and enter 1–59. Start and end times still use whole minutes. The camera stays open between shots, so the app waits only when it opens or reopens the camera.

If the next shot is due while the app is still preparing the camera, capturing, or saving a photo, the app skips that shot and keeps the original schedule. Shots skipped this way do not appear in the missed capture count or as separate CSV entries.

At a **1-second interval**, the confirmation screen warns that the device may heat up and some shots may be missed.

Use blackout mode to keep the screen on at low brightness. Timing may vary when the screen is off. Short intervals keep the camera active, which can increase heat and battery use. At 10-second intervals, one hour includes up to 361 photos, or about 722 MB at 2 MB per JPEG. Actual file sizes vary.

## Storage

Captured images are stored under shared Pictures.

```text
Pictures/LongIntervalCamera/{session_id}/
```

Each session folder contains JPEG images. The files are also visible from file manager apps such as Google Files. CSV logs are available from `Show log` inside the app, and `Share CSV` sends them to other apps.

Image filename:

```text
yyyyMMdd_HHmmss_SSS.jpg
```

Log filename:

```text
capture_log.csv
```

For each capture, `actual_time` records the time just before the app requests a photo. Shutter and save times can differ.

## Notes

- Device power-saving settings and Doze may delay captures.
- For long-running operation, keep the device charging.
- For stable operation, exclude this app from battery optimization if needed.
- This app does not create videos. Use an external PC tool if you want to turn captured images into a timelapse video.

## For Developers

### Build

The development environment uses Kotlin, Android Gradle Plugin, and CameraX.

Run the following in an environment with Android SDK available to build a debug APK.

```powershell
.\gradlew.bat :app:assembleDebug
```

To verify with tests and lint:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

Generated debug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The release APK for public distribution requires release signing environment variables.

```powershell
.\gradlew.bat :app:assembleRelease
```

Generated release APK:

```text
app/build/outputs/apk/release/app-release.apk
```

The public `applicationId` is `com.shiromatz.longintervalcamera`.

### Install a Locally Built APK

Enable USB debugging, connect an Android device, and install with ADB.

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

To confirm that the device is detected:

```powershell
adb devices -l
```

### Release

Signed APKs for GitHub Releases are generated automatically when a `v*` tag is pushed.

Register the following GitHub repository secrets first.

```text
RELEASE_KEYSTORE_BASE64
RELEASE_KEYSTORE_PASSWORD
RELEASE_KEY_ALIAS
RELEASE_KEY_PASSWORD
```

`RELEASE_KEYSTORE_BASE64` is the Base64-encoded release keystore. You can create it in PowerShell as follows.

```powershell
New-Item -ItemType Directory -Force .release
keytool -genkeypair -v -keystore .release\longintervalcamera-release.jks -alias longintervalcamera -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=LongIntervalCamera, O=shiromatz, C=JP"
```

`keytool` is included in the JDK and Android Studio. Set `RELEASE_KEY_ALIAS` to `longintervalcamera`. Set `RELEASE_KEYSTORE_PASSWORD` and `RELEASE_KEY_PASSWORD` to the passwords entered when creating the keystore.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes(".release\longintervalcamera-release.jks"))
```

When the tag is pushed, GitHub Release assets will include `LongIntervalCamera-release.apk` and `LongIntervalCamera-release.apk.sha256`.

```powershell
git tag v1.0.1
git push origin v1.0.1
```

## License

This project is released under the MIT License. See [LICENSE](LICENSE) for details.

## CI/CD for documentation and local development

Builds and publication are skipped only when every changed path is prose in
`docs/` or `notes/` (`.md` or `.txt`), root `AGENTS.md`, `PLANS.md`, or
`README.md`, selected `.vscode` settings (`settings.json`, `extensions.json`,
`launch.json`, `tasks.json`), or files in `.devcontainer/`, `local-dev/`, or
`scripts/local-dev/`. The local-dev directories are reserved for manual local
development tooling; runtime code, builds, and CI must not import them.

Runtime code, public assets, data, dependency manifests/locks, interpreter
version files, general scripts, CI configuration, and deployment configuration
retain normal validation. Mixed changes, unavailable comparison history,
manual Actions runs, and release tags retain normal builds. The path-policy tests run with
`node --test scripts/ci-impact.node-test.mjs`.
