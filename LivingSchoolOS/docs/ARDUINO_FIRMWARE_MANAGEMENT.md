# Arduino firmware management and wireless-upload assessment

## Current read-only evidence

The HONOR tablet enumerates the boards as:

- Main Arduino CDC ACM: `0x2341:0x0043`.
- ELEGOO CH340: `0x1A86:0x7523`.

Both have Android USB permission and the app can open both serial ports at 9600 baud. The main board streams ultrasonic telemetry. The ELEGOO port opens but has not produced a startup line or response to documented non-motion queries.

No reset, bootloader handshake, upload, or firmware overwrite was performed.

## Technical support assessment

Wireless firmware transfer is technically feasible if the board exposes its ATmega328P bootloader through the USB-serial bridge. The Android serial library can open CDC ACM and CH340 ports and provides DTR/RTS control-line operations; those lines are commonly used to reset an Uno-class board into its bootloader. The bootloader then requires an STK500v1-compatible uploader, board signature read, page writes, verification and a reset back to the application.

The current application does not yet contain an STK500 uploader. Therefore it must not claim that uploading is supported merely because serial communication works. A safe implementation must add:

1. Board selection by VID/PID and explicit role confirmation.
2. Artifact SHA-256 verification before transfer.
3. A factory-firmware backup artifact and checksum before any reset/write.
4. DTR/RTS reset sequencing with a cancellable timeout.
5. STK500 signature read-only handshake first; expected ATmega328P signature `1E 95 0F`.
6. Explicit user confirmation before page erase/write.
7. Page-level write verification and post-upload checksum.
8. Automatic safe failure and recovery without motor power.

Until those pieces are implemented and reviewed, wireless upload status is **prepared-only**, not operational.

## Safe artifact workflow

`scripts/Prepare-ArduinoFirmware.ps1` compiles the diagnostic sketch with Arduino CLI, writes a SHA-256 manifest, and optionally transfers the HEX file to the tablet with ADB. It never resets or flashes a board.

`firmware/ping_pong_diagnostic/ping_pong_diagnostic.ino` is intentionally non-motor code. If approved for a later supervised test, it responds to `PING` with `PONG` and `INFO` with an identity string. It does not preserve the factory car firmware, so it must not be uploaded without a verified factory backup and explicit approval.

## Recovery and safety requirements

- Keep motor power physically disconnected.
- Keep the original factory firmware and checksum outside the tablet before any write.
- Select only one board per operation; never upload based on a generic serial port.
- Reject a mismatched VID/PID, board signature, artifact hash or bootloader response.
- Abort on controller disconnect, stale ultrasonic data, obstacle proximity, serial loss, timeout, low battery or malformed acknowledgements.
- Require an emergency stop and adult supervision for any future motor-enabled test.

Current conclusion: serial access is verified for both boards; bootloader accessibility and wireless uploading remain unverified because they require a reset/bootloader handshake, which is intentionally not performed without approval and a factory backup.
