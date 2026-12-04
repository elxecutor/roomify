<div align="center">

<img src="assets/roomify-icon.png" alt="Roomify icon" width="96" />

# Roomify

*Direct Bluetooth attendance check-in pilot for Android*

[Getting started](#getting-started) • [Check-in](#try-a-check-in) • [Privacy](#privacy-and-limitations) • [Contributing](CONTRIBUTING.md)

</div>

Roomify explores offline classroom check-ins using separate student and lecturer
apps. A student sends a check-in directly to a lecturer's phone over Bluetooth
Low Energy (BLE); the lecturer saves and can share the received records.

> [!WARNING]
> This is an experimental pilot, **not an official attendance system**. BLE
> check-ins are not authenticated or encrypted and can be forged, observed or
> replayed. Use test data and obtain consent before involving participants.

## What the pilot does

- Sends a matric number, class ID, timestamp and app-generated installation ID
  over a direct BLE connection. It does not collect location.
- Saves accepted records on the lecturer's device and confirms successful
  writes to the student. Records can be reviewed and shared.
- Retries transient connection failures and rescans for nearby lecturers.
- Provides optional, manually shared student diagnostics for BLE testing.
- Requests LE Coded PHY when supported; the devices determine the actual mode.

> [!NOTE]
> The apps need to stay open during a check-in. Range, simultaneous submissions,
> and compatibility vary by phone and environment; theatre-wide coverage is not
> established. A class ID alone does not authenticate a lecturer.

## Getting started

### Requirements

- JDK 17 and the Android SDK, including Android API 35.
- Android 12 (API 31) or later on BLE-capable test devices.
- Two physical phones for a meaningful Bluetooth check-in test.

Set `ANDROID_HOME` to your SDK directory, or set `sdk.dir` in a local
`local.properties` file. Build the two debug APKs and run unit tests:

```sh
./gradlew :pilot:testStudentDebugUnitTest :pilot:testLecturerDebugUnitTest \
  :pilot:assembleStudentDebug :pilot:assembleLecturerDebug --no-daemon
```

The APKs are created at:

- `pilot/build/outputs/apk/student/debug/pilot-student-debug.apk`
- `pilot/build/outputs/apk/lecturer/debug/pilot-lecturer-debug.apk`

Install one on each phone with `adb install -r <path-to-apk>`. Debug APKs are
for testing; this repository does not configure a production release.

### Try a check-in

1. On the lecturer phone, grant the requested nearby-device permissions,
   enable Bluetooth and the requested battery setting, then open a test class.
2. On the student phone, enter the same class ID and a **dummy** matric number.
   Complete the setup prompts and agree to send the check-in.
3. Confirm that the student sees a receipt and the lecturer can view the saved
   record. Stop the session when finished.

For diagnostics, use the student header's three-dot menu to enable collection
before testing. Students can preview and choose whether to share the report;
collection can be stopped and saved events cleared. Reports omit matric number,
class ID, app ID and location, but device model and timing can still be
identifying in context. Share only with authorised recipients.

## Repository layout

| Path | Purpose |
| --- | --- |
| `pilot/` | Current direct-BLE Android student and lecturer apps |
| `app/` | Separate, older mesh experiments; some experiments collect location |
| `ios/` | Unverified Kotlin-based iOS prototype with a small Swift launcher |

The iOS prototype has not been built or tested on hardware. Its setup requires
macOS and Xcode; see [iOS instructions](ios/README.md).

## Privacy and limitations

The app-generated ID identifies an installation, not a verified person or
physical device. It can change after clearing app data or reinstalling. The
lecturer's records include matric numbers and installation IDs and are shared
as plaintext; protect access and decide how long to retain them. If upgrading
from older experiments, review old records before sharing because they may
contain location data.

We welcome improvements and test reports. See [contributing](CONTRIBUTING.md)
and the [code of conduct](CODE_OF_CONDUCT.md).

## License

Project code is available under the [MIT License](LICENSE). The bundled Geist
font has its own [SIL Open Font License](pilot/src/student/assets/GEIST-OFL.txt).
