# COM14 Uno readback

Date: 2026-12-15

## Result

COM14 is a USB-SERIAL CH340 device. With the Uno in upload mode, avrdude 8.0 synchronized using the Arduino/STK500v1 protocol at 115200 baud. It identified an ATmega328P with signature `1E 95 0F`.

Read-only dumps completed:

- `COM14_uno_flash_backup.hex` - 32,768 Intel HEX bytes, SHA-256 `91BA8B66B3420D07055E0E9D243193A2692CC692BA7B09A93C75520311EBF134`
- `COM14_uno_flash_backup.bin` - reconstructed 32,768-byte raw image, SHA-256 `77F3EEF9AE5B33FD4E85F6C547E7BAE414CA52765E6C6FB9F6716EDBFE68234B`
- `COM14_uno_eeprom_backup.hex` - 1,024 bytes, SHA-256 `E1090444FBFF6413F8248318B579265AF2F9F90CAB480E102D04B28385F13DDD`
- Fuse read attempts returned `0x00` for low, high, and extended fuses; these are not trusted as valid fuse values through this bootloader and are excluded from the usable backup.

The attempted fuse reads all returned `0x00`, which is not consistent with ordinary Uno fuse settings. Optiboot can return placeholder values for unsupported memory reads; treat these fuse files as invalid. The flash image contains the readable string `Smart Robot Car V4.0 - System Ready`, consistent with ELEGOO V4.0 code, but this alone does not identify the exact source revision.

An avrdude lock-byte read did not produce a file: this STK500v1 session did not return a usable lock-memory result. Lock bits are therefore **unknown**.

## Safety and scope

All avrdude memory operations were reads. No flash, EEPROM, fuse, or lock bits were written; no erase or sketch upload was attempted. These HEX files are backups of bytes read through the active bootloader, not a recovered Arduino IDE source sketch. The matching ELEGOO V4.0 source archive remains available separately for comparison.


