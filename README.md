# Roomify BLE pilot

Kotlin Android student and lecturer apps for direct Bluetooth LE check-ins.
This is a prototype: check-ins are not authenticated or encrypted, and it
must not be used as official attendance. The pilot does not collect location.

## Build the Android pilot

Use JDK 17 and the Android SDK:

```sh
./gradlew :pilot:testStudentDebugUnitTest :pilot:testLecturerDebugUnitTest :pilot:assembleStudentDebug :pilot:assembleLecturerDebug
```

Debug APKs are written under `pilot/build/outputs/apk/`. `app/` is a separate
experimental mesh prototype; it is not the direct BLE pilot and can collect
location in its experiments.

`ios/` contains an unverified iOS prototype; see `ios/README.md`. Building and
testing it requires macOS, Xcode, and physical devices.
