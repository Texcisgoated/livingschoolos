# ELEGOO ESP32-S3 camera network assessment

## Passive COM11 evidence

COM11 was opened at 115200 baud with DTR/RTS disabled. No commands or reset sequence were sent. The device emitted:

```text
wifi_name:ELEGOO-REVIEW_DEVICE
Camera Ready! Use 'http://192.0.2.1' to connect
Elegoo-2020...
ESP-ROM:esp32s3-20210327
...
E (820) MFN: Partition Not found
E (820) MFN: Please Set the Partition
```

This proves the running image is operating as an ELEGOO access point (SoftAP), not as a Wi-Fi station connected to the HONOR hotspot. It also reports a missing partition lookup, which must be resolved from the correct manufacturer image/configuration rather than by guessing a partition table.

## Traffic separation

- Camera traffic is the ESP32 camera web/streaming interface on its Wi-Fi address.
- Arduino/actuator traffic is a separate controller path; it must remain read-only and safety-gated during this work.
- No public exposure or direct physical motor command is part of the station-mode work.

## Station-mode readiness

The desired architecture requires a verified ELEGOO ESP32-S3 camera source with:

1. the exact V1.3 camera pin map;
2. the matching ESP32-S3 board profile and flash/PSRAM settings;
3. the manufacturer partition table;
4. the original camera streaming implementation;
5. a local, uncommitted credential configuration;
6. reconnect and DHCP reporting behavior.

The newer official V4.0 repository contains the Uno firmware only; it does not contain the S3 camera source or partition files. The older WROVER package is incompatible and is not used. Therefore no station-mode image was built or uploaded.

## Safe next step

Obtain the manufacturer `ESP32-S3-WROOM-1-Camera` package interactively, verify its checksum and pin/partition files, then add station credentials through an ignored local configuration file. A supervised upload to COM11 can only proceed after the package and a recoverable current image/configuration have been verified.

Current state: factory image untouched; AP-mode behavior physically evidenced; station-mode implementation blocked by the missing verified manufacturer S3 package.
