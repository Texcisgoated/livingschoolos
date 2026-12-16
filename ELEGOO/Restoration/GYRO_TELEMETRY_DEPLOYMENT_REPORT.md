# Gyro telemetry deployment report

Date: 2026-12-15

## Changes installed

- The copied ELEGOO Uno V4.0 sketch now handles read-only JSON command `N:24` and returns raw MPU6050 accelerometer and gyroscope axes.
- The ESP32-S3 STA camera firmware polls the Uno over UART2, parses `N:24` responses, and exposes readings at `http://10.141.62.19/gyro`. The tablet page reads that endpoint.
- The ESP32 poll includes the Uno serial sequence field `H:"000000"`. The endpoint also exposes poll and received-byte counters for diagnosis.
- No motion command was sent during this deployment. No LivingSchoolOS or AI backend files were touched.

## Identity and recovery

- Uno: COM14 CH340; avrdude read signature `1E 95 0F` (ATmega328P).
- Saved pre-change Uno flash: `COM14_uno_flash_backup.bin`, SHA-256 `77F3EEF9AE5B33FD4E85F6C547E7BAE414CA52765E6C6FB9F6716EDBFE68234B`.
- ESP32: COM11, ESP32-S3 revision v0.2, MAC `28:84:85:81:01:60`, 8 MB flash and 8 MB PSRAM.
- Saved pre-change ESP32 flash: `COM11_factory_before_STA_tablet_8MB.bin`, SHA-256 `9A964E95F9DC94E937E2C0568CA043A9DEB92D11EEC05D44B6D4021400718987`.
- ESP32 update wrote only the application at `0x10000`. Bootloader, partition table, NVS, and full-flash recovery image were left intact.

## Build and upload

- Uno compiled successfully: 31,442 bytes (97% of flash), 1,217 bytes (59% of RAM). Upload to COM14 completed with exit code 0.
- ESP32 compiled with Arduino ESP32 core 2.0.14 and ELEGOO settings `CDCOnBoot=cdc,FlashSize=8M,PartitionScheme=default_8MB,PSRAM=opi`: 2,974,377 bytes (88% of app partition), 76,220 bytes (23% of RAM).
- ESP32 application SHA-256: `072A68981AAB459C7C1F9A59973EC56A557B844B7CCDC68C0BE6C63830BC10D2`.
- esptool identified the expected ESP32-S3 and reported `Hash of data verified` after writing the application.

## Verification results

- A read-only `{"H":"000000","N":24}` query to the Uno returned all six axes. Example raw values: `AX=1936, AY=-10480, AZ=16884, GX=382, GY=7137, GZ=-599`.
- ESP32 `/tablet-health` returned `connected:true` with IP `10.141.62.19`.
- ESP32 `/capture` completed successfully, confirming a camera frame can be captured.
- ESP32 `/gyro` returned `valid:false`; after 1,293 polls it showed `uart_rx_bytes:1`. Therefore end-to-end gyro delivery over the ESP32↔Uno UART is **not verified and currently not working**, despite the Uno sensor query and ESP32 web service working individually.
- ESP32 boot text was not captured in this session. The HTTP health and capture responses confirm the application started.

## Remaining hardware check

The firmware uses ESP32 UART2 RX GPIO3 / TX GPIO40 at 9600 8N1, and the Uno uses its hardware serial port at 9600. Check that the UART is actually connected across the boards (ESP TX to Uno RX, Uno TX to ESP RX, and common ground), through the intended shield/level shifting. Do not connect a bare Uno 5 V TX signal directly to ESP32 GPIO3; use the shield's intended interface or a suitable level shifter. After correcting the link, `/gyro` should report `valid:true` and a changing `age_ms`.

## Motor-control regression follow-up

- Confirmed the live `/tablet-sim` handler writes N102 direction/speed frames and N100 stop frames to UART2; a safe N100 request returned `forwarded:true`.
- Added a FreeRTOS mutex around ESP32 UART writes so HTTP control frames, stop frames, and telemetry polls cannot interleave. Added the standard `H:"000000"` field to the N102/N100 frames and reduced the gyro poll rate from 10 Hz to 2 Hz.
- Rebuilt and flashed only the ESP32 app at `0x10000`; esptool verified the image hash. New app SHA-256: `AF701871DFC73BB53460E5F750716C3005C6A73DB3C195A6E291652C996598D9`.
- Preserved the immediately previous ESP32 app partition before this update as `COM11_STA_GYRO_APP_before_UART_FIX.bin` (3,342,336 bytes), SHA-256 `8C050C145081C7CB6A4609EAA9EA96C3EF478473A02F834CC7FD378AB66FBDE2`.
- `/tablet-health` is online after the update. No movement command was issued. End-to-end actuation remains unverified: at last check the Uno was not enumerated on COM14, and the ESP32 had no fresh gyro response. Check the shield's CAM/operation setting and UART wiring, then reload `/tablet` before testing.
