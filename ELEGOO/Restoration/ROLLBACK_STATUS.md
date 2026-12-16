# Rollback status

Date: 2026-12-15

## ESP32-S3

- Built and flashed a no-gyro STA/tablet controls image from the retained STA/tablet source, removing the gyro poll, parser, `/gyro` endpoint, and gyro display. Control UART forwarding and stop handling remain present.
- Board: COM11, ESP32-S3 rev v0.2, MAC `28:84:85:81:01:60`.
- App image: `Modified_Source/ESP32-S3-WROOM-1-Camera/channel9/ESP32_CameraServer_STA_Tablet_PreGyroRollback_2026/build/ESP32_CameraServer_STA_Tablet_PreGyroRollback_2026.ino.bin`, SHA-256 `E47AAF58E9AFB8FE89F2714C3F3191718C32321B9574439D984CC9C0A258294D`.
- esptool reported `Hash of data verified`. Only the app at `0x10000` was written; the bootloader, partition table, NVS, and full-flash recovery backup were preserved.
- The currently installed app before rollback was saved as `COM11_STA_GYRO_UARTFIX_before_revert.bin`, SHA-256 `AF701871DFC73BB53460E5F750716C3005C6A73DB3C195A6E291652C996598D9`.
- Post-flash checks: `/tablet-health` returned connected at `10.141.62.19`; `/tablet` returned HTTP 200; `/gyro` returned HTTP 404 as expected; a safe N100 stop frame returned `forwarded:true`. No movement command was sent.
- The exact earlier pre-gyro binary recorded in the old verification report (SHA-256 `10714313849B6C956E101884D1B76906AF4C6C64307E736E5650B3502629F7C7`) was not present in the available files. This is a rebuilt no-gyro image, not a byte-for-byte restoration of that missing binary.
- Restored the tablet page to its first arrow-and-speed-slider interface and removed DualSense polling. New app SHA-256: `7A4BC94B99F1199DD8CBCBD207588B534EC72CC07D30D38D510B0F317A587221`. esptool reported `Hash of data verified`; `/tablet` returned HTTP 200 and served the four arrows and speed slider. `/gyro` remains unavailable as requested by the no-gyro rollback.
- Saved the immediately previous no-gyro app as `COM11_STA_TABLET_nogyro_before_site_revert.bin`, SHA-256 `E47AAF58E9AFB8FE89F2714C3F3191718C32321B9574439D984CC9C0A258294D`.

## Advanced gyro and DualSense build restored

- Recompiled and uploaded the Uno gyro telemetry sketch on COM14. Compile used 31,442 bytes of flash (97%); upload exited successfully.
- Restored the STA tablet ESP32 build with gyro display and DualSense support. The gamepad loop reads browser input every animation frame, sends changed commands no faster than every 60 ms, and refreshes held commands every 75 ms. It sends a single stop when input releases or the controller disconnects. No movement command was sent during verification.
- ESP32 app SHA-256: `35541234EB5F47C503DBF9151FD50342BFE3E47FEE2DB496EFFF8301CB088BCD`; esptool reported `Hash of data verified`.
- The tablet page returned HTTP 200 at `10.141.62.19`; it includes the DualSense handler. `/gyro` is registered.
- A read-only `N:24` query over COM14 returned all six raw axes, and that reply appeared at `/gyro`, proving the Uno sensor and Uno-to-ESP receive path work. The ESP's periodic polls had not received a fresh reply at the last check (`valid:false`), so ESP-to-Uno transmission through the shield remains unverified. Check that the camera/shield selector is set to CAM for operation. No physical motor movement was tested.

## Uno

- The saved pre-telemetry backup remains intact: `COM14_uno_flash_backup.bin`, SHA-256 `77F3EEF9AE5B33FD4E85F6C547E7BAE414CA52765E6C6FB9F6716EDBFE68234B`.
- A bootloader-safe app-only Intel HEX restore image was prepared as `COM14_uno_flash_backup_app_only.hex` from the first 32,256 bytes of the backup. App SHA-256: `F60010126FF82199CE72B8DEA3D5B9B4E54C53422D2219B767DE3212776F3ECA`.
- After the user connected the Uno on COM14 with the motor battery unplugged, avrdude confirmed ATmega328P signature `1E 95 0F`.
- Restored the 32,256-byte application area from the prepared backup HEX with chip erase disabled; avrdude readback verification passed. The bootloader was not written.
- The original 32,768-byte backup checksum remains unchanged. No motor command was sent. The ESP32 tablet health endpoint remains online at `10.141.62.19`.
- Serial startup text was not captured during the final read; flash readback verification did pass.
