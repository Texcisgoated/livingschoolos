# ESP32 Bluetooth Classic SPP protocol

The tablet selects a paired Bluetooth Classic SPP device. Pairing is done in Android settings. The app opens the standard SPP UUID, then sends a line-oriented JSON `AUTH` message using its separate hardware credential. ESP32 firmware must validate it before any control command and return an authentication acknowledgement. Each command has an ID and requires an acknowledgement with that ID. The app reports a command as successful only after this acknowledgement.

Allowlisted commands are door open/close, servo position, RGB color, brightness, lighting animation, stop and reset to safe idle. Servo positions are constrained to 0–180 degrees in the app; firmware must enforce its own tighter mechanical limits. Hardware should stop movement and enter safe idle on heartbeat loss, connection loss or authentication failure. The app reconnects automatically and shows actual telemetry/acknowledgements. HuskyLens sends recognized IDs, labels and optional tracking coordinates through the main ESP32 as metadata, without raw images.

The physical ESP32 and firmware were unavailable for end-to-end validation. Do not connect actuators until the mechanical limits and safe idle firmware behavior have been checked on the actual hardware.
