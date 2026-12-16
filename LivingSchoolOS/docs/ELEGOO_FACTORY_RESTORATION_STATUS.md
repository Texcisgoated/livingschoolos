# ELEGOO factory restoration status

This document records restoration preparation only. No board was reset, erased, or flashed.

## COM13 — Smart Robot Car V4.0 Arduino

- USB device: ELEGOO CH340, `VID:PID 1A86:7523`, COM13.
- Target MCU: Arduino Uno / ATmega328P, matching the preserved V4.0 source.
- Factory source: `firmware/backups/elegoo-v4.0-official-20261215/source`.
- Source revision: `76d82704b20b8b38d3eb874afd865b349cbc1a48`.
- Reported factory firmware: V4.0 version 2.1.2.
- Main sketch SHA-256: `95608AAECB0F05496840D00A5FB1788883819519592EFA06B977C92106762C82`.
- Serial protocol: newline-delimited JSON at 9600 baud.
- Libraries/configuration: bundled ArduinoJson; FastLED, Servo, IRremote, MPU6050, Wire.

The source is compatible with the identified Arduino role, but it is not proof of the exact binary currently installed. No factory HEX and no flash readback are available. Restoration is therefore **source-prepared, binary-unverified**.

## COM11 — suspected ELEGOO ESP32S3-Camera-V1.3

- USB device: Espressif native USB-Serial/JTAG, `VID:PID 303A:1001`, COM11.
- USB descriptor identifies the native ESP USB interface, not the ELEGOO PCB revision.
- The device is consistent with an ESP32-S3 camera module, but the exact V1.3 board and camera sensor still require physical marking or manufacturer documentation confirmation.

### Model-specific source reference

ELEGOO’s archived V4.0 repository contains the older `ESP32-WROVER-Camera.zip`, which is **not** suitable for the suspected S3 module. It must not be flashed to COM11.

The ELEGOO S3-WROOM-1 camera tutorial references a separate manufacturer package named `program for camera module.zip` and selects `ESP32-S3-WROOM-1-Camera`. The referenced package requires the S3 board profile, USB CDC on boot, 8 MB flash, 8M-with-SPIFFS partitioning (3 MB app / 1.5 MB SPIFFS), OPI PSRAM, and the matching ELEGOO camera pin configuration. The package could not be downloaded here because the official Google Drive artifact requires interactive sign-in.

Reference: https://drive.google.com/file/d/19IENruwaLPVMKnKpy1bk7TjwF5JThqie/view

Until that package is obtained and its source, partition table, camera pin definitions, required ESP32 core/libraries, and SHA-256 are verified, COM11 restoration is **blocked**. Generic ESP32-CAM, AI-Thinker, WROVER, or community firmware is explicitly rejected.

## Backup and supervised restoration requirements

1. Photograph or record the exact COM11 PCB marking, module marking, camera sensor marking, and revision.
2. Obtain the manufacturer S3-WROOM-1 camera package interactively and preserve the original ZIP/source before extraction.
3. Record SHA-256 checksums for every source, partition, bootloader, application, and filesystem artifact.
4. Preserve any recoverable flash image and calibration/NVS data separately. A compiled source package is not a backup of the installed image.
5. Verify the target chip and flash size with a read-only identification procedure before any write.
6. Keep motor power disconnected and require adult supervision for any future upload.
7. Restore one board at a time, with a documented rollback image and post-flash boot/camera verification.

Current conclusion: COM13 has a compatible official source package but no verified installed-image backup; COM11 has a model-specific manufacturer package reference but not yet a verified local artifact. Neither board has been modified.
