# COM11 ESP32-S3 read-only backup and analysis

## Chip and flash

Read-only `esptool` identification succeeded:

- Chip: ESP32-S3 QFN56, revision 0.2
- MAC: `28:84:85:81:01:60`
- Native USB-Serial/JTAG
- Flash: 8 MB, quad, 3.3 V
- PSRAM: 8 MB embedded

## Partition table

Read from `0x8000`, SHA-256:

`F4E3B6CFE370C81DCA210D57F3C463F924A539842A19FFF6EDA4615278EE97A2`

Entries:

- `nvs`: `0x9000`, `0x5000`
- `otadata`: `0xE000`, `0x2000`
- `app0`: `0x10000`, `0x330000`
- `app1`: `0x340000`, `0x330000`

## Read-only backup artifacts

The following regions were read successfully and were not modified:

- `regions/bootloader.bin` SHA-256 `2FD40EB460B3B7FBEA880ED7D2B93EA057FECA48D4BC7F397A4F12ADE0A58561`
- `regions/partition.bin` SHA-256 `A0BD4B3D99B724EAF3E9CDDD88B16D31A495354E6EE19D996047FD69EFE4BD03`
- `regions/nvs.bin` SHA-256 `F94C5D786A7A8FAB06AC5D10E33BF37711A6697636DC037559EA19CC410A17F0`
- `regions/otadata.bin` SHA-256 `F4E3B6CFE370C81DCA210D57F3C463F924A539842A19FFF6EDA4615278EE97A2`

The application image was read successfully through address `0x260000` in 64 KiB chunks. Reads beginning at `0x260000` consistently fail with `Packet content transfer stopped`, so a complete 8 MB flash image is **not** available. The chunk files are retained as partial evidence, not represented as a restorable full-image backup.

## Existing Wi-Fi configuration and behavior

The application image and NVS contain the factory AP identity `ELEGOO-REVIEW_DEVICE`. COM11 boot output reports `http://192.0.2.1`, confirming SoftAP startup. No verified Station-mode configuration or runtime credential-setting interface was found in the readable image/NVS data.

## Modification assessment

The existing image cannot be reliably modified in place. ESP32 application code is stored as a signed/structured binary with partition- and bootloader-dependent offsets; changing AP/Station behavior requires rebuilding a compatible application image or patching and revalidating the image, partition table, NVS, camera pin configuration, and checksums. The unreadable flash region prevents a complete binary-preserving patch workflow.

No firmware write, erase, or upload was performed. COM13 and all application/AI infrastructure were untouched.
