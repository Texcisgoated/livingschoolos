# ELEGOO ESP32-S3 camera factory restoration preparation

Date: 2026-12-15. Status: **prepared; no flash/write/erase performed**. Motor power must remain disconnected for any later work. Only the camera module on COM11 was accessed for read-only identification and backup. The Arduino Uno, LivingSchoolOS, and AI backend were not modified.

## Hardware and source match

- COM11: USB VID 303A / PID 1001, Espressif USB-Serial/JTAG; ESP32-S3 silicon revision v0.2; 8 MB flash (quad, 3.3 V); embedded 8 MB PSRAM. Secure Boot and Flash Encryption are disabled.
- The manufacturer archive was downloaded again from https://drive.google.com/file/d/19IENruwaLPVMKnKpy1bk7TjwF5JThqie/view and matched the pre-existing archive exactly: SHA-256 `22858AAB0412F8260F01CD5F5D08C88CC56E35F025F6F82E208957A86A8A4D5D`. All 114 extracted files matched archive bytes. The eight selected source files in `Manufacturer_Source/ESP32_CameraServer_AP_2023_V1.3` match the archive exactly.
- Correct source family: `ESP32-S3-WROOM-1-Camera`, sketch `ESP32_CameraServer_AP_2023_V1.3.ino` (manufacturer package label V1.3, October 2023). The archive also includes the older ESP32-WROVER firmware; that branch is incompatible with this ESP32-S3.
- Selected manufacturer variant: open AP on channel 9. The archive also contains channels 5 through 8 and a password-protected channel 9 variant. Channel 9 matches the existing project?s selected original source. The channel used when this individual unit first shipped cannot be recovered from its currently installed diagnostic app.

## Current firmware and backup

- Full flash read from 0x000000 through 0x7FFFFF with esptool 5.3.1 ROM reader (`--no-stub --before usb-reset`) in 16 verified 512 KB chunks. File: `COM11_before_restoration_full_8MB.bin`, size 8,388,608 bytes, SHA-256 `88A47D32564AA64986BC48B75EB008D7898BC033E493BDEF866D07343CC7E442`.
- Extracted current partition table, NVS, OTA metadata, SPIFFS and coredump are in `Current_Configuration/`. Treat NVS and the full backup as private; they may contain device settings.
- The current partition table exactly matches the selected factory build: NVS 0x9000 (20 KB), OTA data 0xE000 (8 KB), app0 0x10000 (0x330000 bytes), app1 0x340000, SPIFFS 0x670000, coredump 0x7F0000.
- The currently installed app bytes exactly match `Diagnostic_Firmware/ESP32_CameraServer_UART.ino.bin` from the existing project. They do not match the factory app. This identifies the current camera firmware as the existing diagnostic build.
- Independent reads matched the backup?s partition table and app regions. Earlier reads of the first 128 KB differed only within live NVS (0x9000?0xDFFF), which can change while firmware runs. The full image is a complete capture assembled from the verified chunks, not a byte-for-byte immutable snapshot taken at one instant.

## Untouched factory build

- Arduino ESP32 core 2.0.14 installed in an isolated environment; the existing global 3.3.12 installation was not changed.
- Target: `esp32:esp32:esp32s3:CDCOnBoot=cdc,FlashSize=8M,PartitionScheme=default_8MB,PSRAM=opi`. These are the settings in ELEGOO's `Notes.txt`; the live flash and PSRAM agree.
- Compilation succeeded without source edits. Sketch uses 2,964,645 of 3,342,336 app bytes (88%); binary size 2,965,008 bytes. Built app SHA-256 `3D03E896C970E59C51F1FE9E5BF16BF73CC707A46B1CAB5CF70E1BA439678375`. esptool image validation passed and identifies an ESP32-S3 8 MB image.
- ELEGOO's included prebuilt app SHA-256 `1F0075A5E922908BD11907AB8595EE8C000B4BE981B34F9B58FC131CA2892B3C`. It is not bit-identical to this build: its bundled ESP-IDF metadata is v4.4.5, while core 2.0.14 embeds v4.4.6. Both are valid ESP32-S3 images for 8 MB flash.

## Factory behavior checked in source

- Wi-Fi: `ELEGOO-` plus eFuse MAC suffix, open SoftAP, channel 9, default AP IP printed by firmware. ELEGOO's FAQ uses `http://192.0.2.1/Test`.
- Camera: ESP32S3_EYE pin block from the manufacturer source, JPEG capture with PSRAM buffers and `esp_camera_init`, plus `/Test` and `/stream` HTTP handlers. Physical sensor streaming with the restored image remains untested until after a supervised flash.
- UART to car controller: `Serial2.begin(9600, SERIAL_8N1, 3, 40)`; TCP control server on port 100 forwards brace-delimited commands to UART2.
- Factory safety: sends a heartbeat every second and exits after more than three missed replies; sends `{"N":100}` stop command when no AP station remains, on client disconnect, and when the client is idle. Factory test responses (`BT_detection`, `WA_detection`) and connection LED behavior remain in the untouched sketch. This is a source/build verification; a powered motor test was deliberately not performed.

## Future flash plan (not executed)

The package contains the compiled bootloader, partition table, OTA boot selector (`boot_app0.bin`), and app binary. Intended addresses are 0x0000, 0x8000, 0xE000, and 0x10000 respectively. A later flash should be reviewed against the saved 8 MB recovery image and should preserve NVS unless a factory reset is explicitly intended. Reconfirm COM11 and the ESP32-S3/8 MB identity immediately before any write. No flash command has been run.

After any later approved flash, check the ELEGOO AP, `http://192.0.2.1/Test`, camera stream, UART handshake, and stop-on-disconnect with motor power still disconnected.
