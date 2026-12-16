# MadHatter Arduino control integration

## Safety boundary

The development implementation has no physical actuator path. `NavigationSimulation` always returns `actuatorEnabled=false`, and `DualSenseInput` produces normalized simulated outputs capped at ±0.5. No firmware was flashed and no motor command was sent.

## Verified software work

- Added `ArduinoUsbManager` using `usb-serial-for-android` 3.12.0.
- Only VID/PID pairs `2341:0043` and `1A86:7523` are accepted.
- USB microphone/audio devices are ignored.
- Permission requests, detach handling, independent serial ports, background reads, line framing, timestamps and connection/error callbacks are implemented.
- Added `RobotOperatingMode` and deterministic `NavigationSimulation`.
- Added proportional `DualSenseInput` mapping with dead-zone and smoothing support.
- Added optional USB-host manifest declaration.
- Build dependency uses the upstream JitPack publication.

## Session verification (2026-12-15)

- Wireless ADB discovered automatically at `192.0.2.130:33705`.
- Matching signed `xiaozhiRelease` APK installed with `adb install -r`; package data was preserved.
- LivingSchoolOS launched and remained the foreground activity.
- USB inspection showed two USB audio devices, but no `2341:0043` or `1A86:7523` Arduino device.
- Camera permission is currently denied; front-camera person detection was not run.
- No serial permission prompts, telemetry, LED commands, DualSense device, ultrasonic readings or physical board identities could be verified.
- Added a localhost-only Windows diagnostic bridge at `127.0.0.1:8765` plus ADB forwarding script. It rejects motor targets.

## USB correction evidence (2026-12-15)

- Reconnected ADB at `192.0.2.130:38033`.
- Android `UsbDeviceManager` now visibly enumerates both target boards:
  - `/dev/bus/usb/001/006`, VID `9025` / PID `67` = `0x2341:0x0043`, Arduino CDC ACM.
  - `/dev/bus/usb/001/003`, VID `6790` / PID `29987` = `0x1A86:0x7523`, CH340 USB Serial.
- `dumpsys usb` confirms both devices have permission assigned to LivingSchoolOS UID `10192` after the in-app permission dialogs were accepted.
- Serial USB Terminal was force-stopped before retesting, removing its active application process.
- The previous “no Arduino detected” result was stale: the boards were present, but the earlier inspection occurred before they were attached/enumerated. Android host support was not the fault.
- Windows localhost bridge started and returned `{"devices":[],"telemetry":{},"actuators_enabled":false}`. This is expected because the Arduino boards are attached to the tablet, not Windows.
- Actual serial telemetry, ultrasonic values and LED acknowledgements were not exposed by the current presentation UI/logcat during this run, so those remain unverified. No motor or firmware command was sent.

## ADB-forwarded telemetry verification (2026-12-15)

The Windows bridge was corrected to stop enumerating Windows USB and instead forward `127.0.0.1:8765` to the Android app with `adb forward`. The Android app now hosts a loopback-only JSON endpoint backed by `ArduinoUsbManager`.

After rebuilding and installing the signed APK, the endpoint returned real live tablet data:

```json
{
  "MAIN_SENSOR": {
    "state": "ACTIVE",
    "last_line": "Front: 42.6 cm | Back: 1.2 cm | Left: 98.7 cm | Right: 141.1 cm",
    "front_cm": 42.6,
    "rear_cm": 1.2,
    "left_cm": 98.7,
    "right_cm": 141.1
  },
  "ELEGOO_MOTOR": {"state": "ACTIVE", "last_line": "", "age_ms": -1}
}
```

The main board is therefore producing real four-channel ultrasonic telemetry. The ELEGOO port opens successfully but emits no text telemetry; its firmware protocol and baud/output behavior remain unknown. LED commands were not sent because no verified LED command protocol is available in the preserved firmware.

## Not physically verified

Wireless ADB at `192.0.2.130:41215` refused the connection during this session. The two Arduino boards were therefore not enumerated, their roles were not physically confirmed, telemetry was not observed, and no APK was installed. Firmware backups were not created because no firmware source/hex files were present in the workspace and no board was accessible.

## Required next physical test

Connect the tablet over authorized wireless ADB and connect the USB-C hub with motors physically disconnected. Verify the VID/PID inventory in Developer Mode, approve Android USB permissions, capture telemetry from each board, and only then map roles. Keep all navigation and controller outputs simulated until supervised actuator testing is separately approved.
