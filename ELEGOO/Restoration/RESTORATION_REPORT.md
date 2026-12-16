# ELEGOO ESP32-S3 camera restoration results

Date: 2026-12-15. The untouched-source ELEGOO `ESP32_CameraServer_AP_2023_V1.3` channel 9 build was flashed to the camera module on COM11. The camera was disconnected from the Arduino shield and powered by PC USB only, as confirmed by the user. The Arduino Uno and other software were not accessed.

## Preflight

- COM11 identified as ESP32-S3 silicon revision v0.2, Espressif USB-Serial/JTAG, MAC `28:84:85:81:01:60`, 8 MB flash, 8 MB PSRAM.
- Recovery image `COM11_before_restoration_full_8MB.bin` was 8,388,608 bytes. SHA-256 before and after flashing: `88A47D32564AA64986BC48B75EB008D7898BC033E493BDEF866D07343CC7E442`.
- All packaged binary hashes matched `SHA256SUMS.txt` before flashing. `PRE_FLASH_REPORT.md` records source provenance, build settings, and static safety checks.

## Flash

- esptool 5.3.1, ROM loader, COM11, 115200, DIO 80 MHz, 8 MB flash; no whole-flash erase.
- Wrote bootloader at `0x0000`, partition table at `0x8000`, OTA boot selector at `0xE000`, and compiled factory app at `0x10000`. The NVS configuration partition at `0x9000?0xDFFF` was not erased or written.
- esptool reported `Hash of data verified` for each of the four images, then reset the module. Final flash exit code: `0`. Full transcript: `FLASH_LOG.txt`.
- An initial preflight script stopped with a manifest lookup `KeyError` before any write. The manifest check was corrected and passed before the successful flash.

## Boot and functional checks

- The captured boot log (`BOOT_LOG.txt`) printed `wifi_name:ELEGOO-REVIEW_DEVICE`, `Camera Ready! Use 'http://192.0.2.1' to connect`, and `Elegoo-2020...`.
- It also printed `MFN: Partition Not found` and `MFN: Please Set the Partition`. This comes from the ESP32 face-model library; the factory code continued through camera initialization and AP startup. Seeed Studio documents the same warning as non-blocking for its camera example: https://wiki.seeedstudio.com/xiao_esp32s3_camera_usage/ . A wireless client later confirmed live video in the ELEGOO app. Direct access to `/Test` was not separately checked.
- The user connected a wireless device to the factory AP and reported live video in the ELEGOO app. The image appeared inverted. The unmodified S3 source has its `set_vflip` and `set_hmirror` calls commented out; the cause of the observed orientation was not determined. The PC has no Wi-Fi interface, so direct `/Test` HTTP access was not checked. Motor power remained disconnected.
- UART2 settings, heartbeat, and stop-on-disconnect remain in the unchanged manufacturer source. They were not exercised against the disconnected Arduino Uno.

## Recovery

Keep `COM11_before_restoration_full_8MB.bin` and `Current_Configuration/` private and intact. They preserve the pre-restoration diagnostic firmware and settings. No rollback was needed.
