# Detection (2-Device Test)

## How the professor is found

The professor phone broadcasts a tiny packet every 2 seconds. This packet says, in essence: "I'm the professor, rank 0." It fits in 21 bytes.

The student phone is constantly listening for exactly this packet. It ignores all other BLE chatter (lightbulbs, headphones, other phones not running Roomify).

## The service UUID filter

Every BLE advertisement can optionally include a **service UUID** — a 128-bit identifier that says "this advertisement belongs to this application." Roomify defines three:

| Purpose | UUID |
|---------|------|
| Rank announcements | `0000ff01-0000-1000-8000-00805f9b34fb` |
| Attendance packets | `0000ff00-0000-1000-8000-00805f9b34fb` |
| Receipt confirmations | `0000ff02-0000-1000-8000-00805f9b34fb` |

These are defined in `lib/core/constants.dart`.

When the student phone scans, it passes these three UUIDs to the Android BLE scanner as a filter:

```dart
_ble.scanForDevices(
  withServices: [
    Uuid.parse(ATTENDANCE_SERVICE_UUID),
    Uuid.parse(RANK_SERVICE_UUID),
    Uuid.parse(RECEIPT_SERVICE_UUID),
  ],
)
```

Android's BLE stack uses this filter at the **hardware level** — it only wakes the CPU for advertisements matching these UUIDs, ignoring everything else. This saves battery and prevents the app from seeing non-Roomify devices.

When an advertisement arrives, the scanner extracts the **service data** — the raw bytes that the advertiser attached under that UUID — and passes it to `AttendancePacket.fromBytes()` to parse into a structured object.

## What "detected" means on the student screen

The screen shows "Professor detected" as soon as **one** valid rank-0 packet is received. There's no handshake, no pairing dialog, no bond — just a single received broadcast.

The detection is sticky: once detected, the student stays in "detected" state. It doesn't flip back to "searching" if a single broadcast is missed — the professor sends them every 2 seconds, so even if one drops, the next one will arrive.

## On the professor side

The professor doesn't need to detect the student. It just broadcasts its presence and listens for incoming packets. Any student within BLE range (~10m) that's running the app will find it automatically.

## If detection fails

- The student phone never hears a rank-0 packet within 8 seconds
- Possible reasons:
  - Professor isn't advertising (check the green dot on professor screen)
  - Phones are too far apart (>10m)
  - Bluetooth is off on either device
  - Location permission not granted (required for BLE scanning on Android 12+)
- The student screen stays on "Searching for professor..." with a spinner
- Move the phones closer and verify Bluetooth + permissions

## About the UUID format

These are **128-bit UUIDs** based on the standard BLE base: `0000XXXX-0000-1000-8000-00805f9b34fb`. The `XXXX` portion is a 16-bit identifier we chose — `ff00`, `ff01`, `ff02` — which are in the custom/vendor-assigned range. Any other app or BLE device would need to know these exact UUIDs to interact with Roomify, which is how the advertisement filtering works.
