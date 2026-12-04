# Roomify for iPhone

This is the source for two apps: **Roomify Student** and **Roomify Lecturer**.
The screens, validation, record storage, and Core Bluetooth code are Kotlin.
The Swift launcher just creates the window and selects the app's role.

Both apps target iOS 15 or later. They use the same direct BLE GATT service,
start/data/commit frames, and JSON fields as the current Android pilot.
There is no location permission, internet service, or relaying. The apps do
not verify identity or encrypt the protocol. Keep both apps open in the
foreground during a check-in. iOS does not expose Android's advertising power
or LE Coded PHY controls to these apps.

## Build on a Mac

Use macOS with Xcode, JDK 17, and XcodeGen. From this directory:

```sh
xcodegen generate
open Roomify.xcodeproj
```

In Xcode, select a signing team for each target (change the bundle identifiers
if necessary). Select `RoomifyStudent` or `RoomifyLecturer` and run it on a
physical iPhone. The build invokes the repository Gradle Wrapper to link the
Kotlin framework. If Xcode cannot find Java, make the JDK available to its
build script via `JAVA_HOME`. Simulator builds are useful for screen checks;
use physical devices to test BLE.

For a first test, open the same class ID on the lecturer and student devices,
send a dummy matric number, and check that it appears once in the lecturer's
saved records and that the student receives confirmation. Repeat with iPhone
to iPhone, iPhone student to Android lecturer, and Android student to iPhone
lecturer. These combinations have not yet been verified on hardware.
