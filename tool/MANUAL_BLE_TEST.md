# Manual BLE Test Procedure

## Prerequisites

- 2 Android devices with Roomify installed (`flutter build apk --debug`)
- Both devices on, Bluetooth enabled, location permission granted
- Place devices within ~10m of each other

## Step 1: Start the professor device

1. Open Roomify → tap **Professor**
2. Verify the **green dot** appears (advertising active)
3. The device is now broadcasting rank 0 every 2 seconds

## Step 2: Start the student device

1. Open Roomify → tap **Student**
2. Within a few seconds, **"Professor Detected"** should appear
3. If it stays on "Searching...":
   - Check Bluetooth is enabled on both devices
   - Check location permission is granted
   - Move devices closer (< 5m)
   - Some manufacturers (Xiaomi, Huawei) restrict BLE — check battery optimization settings

## Step 3: Submit attendance

1. On the student device, tap **Submit Attendance**
2. The status changes to "Sending to Professor..."
3. Within 5–15 seconds, it should change to **"Confirmed"**

## Step 4: Verify on the professor device

1. The professor log should show the received packet with the student's ID, GPS coordinates, and hex dump
2. A receipt confirmation is sent back automatically

## Troubleshooting

- **"ADVERTISE_FAILED_TOO_MANY_ADVERTISERS" (code 2):** Restart Bluetooth or close other apps using BLE advertising
- **Packet received but not confirmed:** Check TOTP secret matches on both devices
- **No packets received:** Ensure both devices have the Roomify app open (not backgrounded)
- **No packets received:** Ensure both devices have location permission granted
- **Some manufacturers** (Xiaomi, Huawei) have aggressive BLE scanning restrictions — disable battery optimization for Roomify
