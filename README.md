<div align="center">

# Roomify

### Offline BLE Mesh Attendance System

[![Flutter](https://img.shields.io/badge/Flutter-3.32-02569B?style=flat-square&logo=flutter&logoColor=white)](https://flutter.dev)
[![Dart](https://img.shields.io/badge/Dart-3.8-0175C2?style=flat-square&logo=dart&logoColor=white)](https://dart.dev)
[![Tests](https://img.shields.io/badge/Tests-43_passing-22c55e?style=flat-square)](#testing)
[![Analyze](https://img.shields.io/badge/Analyze-0_issues-22c55e?style=flat-square)](#)
[![Android](https://img.shields.io/badge/Android-BLE-34a853?style=flat-square&logo=android&logoColor=white)](#)
[![License](https://img.shields.io/badge/License-MIT-yellow?style=flat-square)](LICENSE)

<img src="./android/app/src/main/res/mipmap-xxhdpi/ic_launcher.png" alt="Roomify" width="96" />

[Architecture](#architecture) • [Features](#features) • [Getting Started](#getting-started) • [Usage](#usage) • [Android Setup](#android-setup) • [Testing](#testing) • [Limitations](#limitations)

</div>

Roomify is an **offline Bluetooth Low Energy mesh attendance system** for Android. A professor collects attendance from 100+ students in a classroom without internet, Wi-Fi, or cloud infrastructure — using only BLE advertising packets and a self-healing gradient mesh protocol.

> [!NOTE]
> Roomify is in **validation testing phase**. Core BLE transport, gradient mesh routing, receipt confirmation, and TOTP anti-spoofing are implemented and passing 43 unit tests. Production UI, background failsafe, authentication, and GPS clustering are planned.

---

## Architecture

The system uses a **Self-Healing Gradient Mesh** — a directed mesh where the professor is the sink (rank 0) and students route packets downhill toward it.

```
                         ┌──────────────────┐
                         │   PROFESSOR      │
                         │   Rank 0 (sink)  │
                         └────────┬─────────┘
                                  │
              ┌───────────────────┼───────────────────┐
              ▼                   ▼                   ▼
        ┌──────────┐       ┌──────────┐       ┌──────────┐
        │ Student A│       │ Student B│       │ Student C│
        │ Rank 1   │       │ Rank 1   │       │ Rank 1   │
        └──────────┘       └──────────┘       └──────────┘
              │
              ▼
        ┌──────────┐
        │ Student D│
        │ Rank 2   │  ← hears A, sets own rank to A+1
        └──────────┘
```

**Directed forwarding rule:** A packet is accepted only when `receiverRank < senderRank` — data always flows downhill, preventing loops.

### Packet Format (21 bytes)

Every BLE advertisement carries exactly 21 bytes of payload:

```
[STUDENT_ID: 4B] [TIMESTAMP: 4B] [LATITUDE: 4B] [LONGITUDE: 4B] [HOP_SCORE: 1B] [TOTP_HASH: 4B]
```

| Field | Size | Range | Encoding |
|-------|------|-------|----------|
| Student ID | 4 bytes | 0–4.2B | uint32 big-endian |
| Timestamp | 4 bytes | 1970–2106 | uint32 unix seconds |
| Latitude | 4 bytes | ±90° | int32 ×100,000 (~1.1m precision) |
| Longitude | 4 bytes | ±180° | int32 ×100,000 (~1.1m precision) |
| Hop Score | 1 byte | 0–255 | uint8 (0=professor, 255=panic) |
| TOTP Hash | 4 bytes | 0–2^32 | uint32 from RFC 6238 TOTP |

### Service UUIDs and Detection

Three 128-bit custom BLE service UUIDs:

| Purpose | UUID | Used By |
|---------|------|---------|
| Attendance | `0000ff00-0000-1000-8000-00805f9b34fb` | Students |
| Rank | `0000ff01-0000-1000-8000-00805f9b34fb` | Everyone |
| Receipt | `0000ff02-0000-1000-8000-00805f9b34fb` | Professor |

When the student phone scans, it passes these three UUIDs to the Android BLE scanner as a filter. Android's BLE stack uses this filter at the **hardware level** — it only wakes the CPU for advertisements matching these UUIDs, ignoring all other BLE chatter (headphones, lightbulbs, nearby phones). This saves battery and prevents the app from seeing non-Roomify devices.

Detection is **sticky**: once a valid rank-0 packet is received, the student stays in "detected" state even if a single broadcast drops. The professor sends rank packets every 2 seconds, so the next one fills any gap.

---

## Features

- **Dual-package BLE** — `flutter_reactive_ble` for scanning, `flutter_ble_peripheral` for advertising, abstracted behind a `BleTransport` interface.
- **Gradient mesh routing** — Automatic rank discovery, directed forwarding, and 8-second staleness timeout.
- **Collision avoidance** — `BackoffRelay` jitters retransmissions by `random(10–150ms) + rank × 5ms`. Duplicate packets are deduped and cancelled.
- **End-to-end receipts** — Professor broadcasts chunked `ReceiptLedger` packets; students verify their ID and confirm.
- **TOTP anti-spoofing** — RFC 6238 time-based OTP, validated against a ±30s window. Secret distributed via QR code out-of-band.
- **Dead-zone failsafe** — `PanicShoutController` broadcasts at max power when no rank is heard (planned, Plan 011).
- **Foreground service** — `flutter_foreground_task` with `dataSync` service type keeps BLE active through Android Doze mode.

---

## Getting Started

### Prerequisites

- **Flutter 3.32+** and **Dart 3.8+**
- **Java 17**
- **Android SDK** with NDK 26.3.11579264
- **Two Android devices** (API 31+) with BLE hardware for real-device testing

### Build

```bash
git clone https://github.com/elxecutor/roomify
cd roomify
flutter pub get
flutter analyze
flutter build apk --debug
```

### Build Configuration

In `android/app/build.gradle.kts`:

| Setting | Value | Notes |
|---------|-------|-------|
| `compileSdk` | 36 | Required by BLE plugin dependencies |
| `ndkVersion` | `"26.3.11579264"` | NDK 27 partial install does not work |
| `minSdk` | 26 | BLE peripheral/advertising requires Android 8.0+ |
| `targetSdk` | Flutter default | Inherits from `flutter.targetSdkVersion` |

---

## Usage

### Professor Device

1. Tap **Professor** on the role picker.
2. The app starts broadcasting rank 0 and scanning for student packets.
3. A green dot indicates active advertising.
4. Incoming packets appear in a live log (student ID, GPS, hop score, hex dump).
5. On valid receipt (TOTP verified), a `ReceiptLedger` chunk is sent back through the mesh.

### Student Device

1. Tap **Student** on the role picker.
2. Scanning begins. Once a rank-0 packet is heard, the UI shows **"Professor Detected"**.
3. Tap **Submit Attendance** — the app captures GPS, generates a TOTP hash, and broadcasts the 21-byte packet every 2 seconds.
4. When the `ReceiptLedger` chunk contains the student's ID, the BLE transmitter stops and the UI shows **"Confirmed"**.

### Manual 2-Device Test

```
Prerequisites:
  1. Install the debug APK on both devices
  2. Ensure Bluetooth is on and location permission is granted on both
  3. Place devices within ~10m of each other

Step 1: Start the professor device
  - Open Roomify → tap "Professor"
  - Verify the green dot appears (advertising active)
  - The device is now broadcasting rank 0 every 2 seconds

Step 2: Start the student device
  - Open Roomify → tap "Student"
  - Within a few seconds, "Professor Detected" should appear
  - If it stays on "Searching...":
    • Check Bluetooth is enabled on both devices
    • Check location permission is granted
    • Move devices closer (< 5m)
    • Some manufacturers (Xiaomi, Huawei) restrict BLE — check battery optimization settings

Step 3: Submit attendance
  - On the student device, tap "Submit Attendance"
  - The status changes to "Sending to Professor..."
  - Within 5–15 seconds, it should change to "Confirmed"

Step 4: Verify on the professor device
  - The professor log should show the received packet with the student's ID, GPS coordinates, and hex dump
  - A receipt confirmation is sent back automatically

Troubleshooting:
  - "ADVERTISE_FAILED_TOO_MANY_ADVERTISERS" (code 2): Restart Bluetooth or close other apps using BLE advertising
  - Packet received but not confirmed: Check TOTP secret matches on both devices
  - No packets received: Ensure both devices have the Roomify app open (not backgrounded)
```

---

## Android Setup

### Permissions

The app requires five Android permissions, declared in `AndroidManifest.xml`:

| Permission | Required For |
|-----------|--------------|
| `BLUETOOTH_SCAN` | Scanning for Roomify advertisements (API 31+) |
| `BLUETOOTH_ADVERTISE` | Advertising rank and attendance packets (API 31+) |
| `ACCESS_FINE_LOCATION` | BLE scan results on Android (all API levels) |
| `FOREGROUND_SERVICE` | Keeping BLE alive when app is backgrounded |
| `FOREGROUND_SERVICE_BLUETOOTH` | Foreground service type for BLE work (API 34+) |

The hardware feature `android.hardware.bluetooth_le` is declared as **required** — the app will not appear in the Play Store for devices without BLE.

### Native Permission Bridge

Permissions are requested via a Kotlin `MethodChannel` (`com.roomify.roomify/ble_permissions`) in `MainActivity.kt`. On API 31+, it requests `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, and `ACCESS_FINE_LOCATION`. On older APIs, only `ACCESS_FINE_LOCATION` is needed (BLE scanning was not permission-gated before Android 12).

### Foreground Service

The manifest registers two services for `flutter_foreground_task`:

```xml
<service
    android:name="com.pravera.flutter_foreground_task.service.ForegroundService"
    android:foregroundServiceType="dataSync"
    android:exported="false"/>
<service
    android:name="com.pravera.flutter_foreground_task.service.ForegroundServiceTask"
    android:foregroundServiceType="dataSync"
    android:exported="false"/>
```

The `dataSync` type allows reliable background BLE operation. Without it, Android Doze mode throttles or suspends scanning/advertising after the app is backgrounded.

---

## Testing

**43 tests** across 10 files, **0 analysis issues**.

| Test file | Tests | What it covers |
|-----------|-------|----------------|
| `attendance_packet_test.dart` | 5 | 21-byte round-trip, GPS precision, hopScore position |
| `backoff_relay_test.dart` | 4 | Jittered scheduling, dedup, cancel, dispose |
| `foreground_enforcer_test.dart` | 2 | Lifecycle observer setup/teardown |
| `panic_shout_test.dart` | 2 | Controller construction, rank-valid suppression |
| `rank_manager_test.dart` | 5 | Gradient assignment, directed-forwarding gate, professor mode |
| `receipt_ledger_test.dart` | 4 | Chunked packet building, size constraints |
| `receipt_listener_test.dart` | 3 | Confirmation on ID match, chunk accumulation |
| `test_run_metrics_test.dart` | 4 | Success rate, p99 latency, pass threshold |
| `totp_service_test.dart` | 4 | Hash generation, validation, clock skew tolerance |
| `widget_test.dart` | 1 | App launches, role picker renders |

```bash
flutter test              # run all
flutter test --coverage   # with coverage
flutter analyze           # static analysis
```

---

## Limitations

| Limitation | Impact | Mitigation |
|-----------|--------|-----------|
| BLE range ~10m | Dead zones in large rooms | Panic shout (max power) + manual entry fallback |
| Android Doze mode | Background BLE throttled | `flutter_foreground_task` foreground service |
| No single Flutter BLE package for central + peripheral | Extra integration | `BleTransport` abstraction |
| iOS not supported | No iPhone coverage | Out of scope for this revision |
| TOTP requires clock sync ±1 min | Forgery risk if clock drifts | Require time sync before class |
| Backoff relay adds latency | 15–20s submission time | Communicate expected wait to students |
| Single professor device | Single point of failure | Backup: manual entry form + paper roster |

---

## FAQ

**How does the mesh handle students outside BLE range?**

Students who never hear a rank-0 broadcast enter **panic shout mode** (planned, Plan 011) — broadcasting at max power with `hopScore = 255`. If that also fails, the instructor manually records attendance.

**Why BLE instead of Wi-Fi Direct or other wireless?**

BLE works without infrastructure, has hardware-level filtering that is extremely battery-efficient, advertisement packets are connectionless (no pairing overhead), and BLE 5.0+ is near-universal on Android.

**Is the data encrypted?**

BLE advertisements are not encrypted at the link layer. TOTP prevents forgery but not eavesdropping. Attendance data (student ID + GPS + timestamp) is generally low-sensitivity. The 21-byte payload leaves room for future encryption if needed.

**How are TOTP secrets distributed?**

Out-of-band before class — typically via QR code scanned in-app from the professor's device. Never transmitted over BLE.

**Can this handle 200+ students?**

The architecture targets 100 students. Beyond that, BLE congestion increases collision rates and latency. The `BackoffRelay` keeps packet loss at 3–5% in the 100-student range.

---

## Resources

- [Architecture specification](roomify.md) — full design doc with packet formats, algorithms, and protocol details
- [BLE detection guide](SCANNING.md) — how the professor is found by student devices
- [Manual test guide](tool/MANUAL_BLE_TEST.md) — 2-device BLE smoke test
- [Implementation plans](plans/) — numbered plans for all features
- [flutter_reactive_ble](https://pub.dev/packages/flutter_reactive_ble) — BLE scanning/central
- [flutter_ble_peripheral](https://pub.dev/packages/flutter_ble_peripheral) — BLE advertising/peripheral
- [RFC 6238 (TOTP)](https://datatracker.ietf.org/doc/html/rfc6238) — Time-Based One-Time Password Algorithm
