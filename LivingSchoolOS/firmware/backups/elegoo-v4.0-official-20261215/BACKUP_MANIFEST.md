# ELEGOO V4.0 preservation bundle

Created on the current Windows development PC: 2026-12-15.

## Board identification observed

- Role: ELEGOO motor controller
- USB bridge: CH340
- VID/PID: `0x1A86:0x7523`
- Android serial speed: 9600 baud
- USB permission: granted to LivingSchoolOS
- Physical motor output: disabled; motor power disconnected

This identifies the USB board and controller role, but does not prove the exact installed firmware revision.

## Official source reference

Source: `elegooofficial/ELEGOO-Smart-Robot-Car-Kit-V4.0-New`

- Git commit: `76d82704b20b8b38d3eb874afd865b349cbc1a48`
- Main sketch: `ELEGOO-Smart-Robot-Car-Kit-V4.0-New.ino`
- Main sketch SHA-256: `95608AAECB0F05496840D00A5FB1788883819519592EFA06B977C92106762C82`
- Reported official firmware version: 2.1.2

Compiling this source would not prove binary identity with the installed factory firmware. No compiled factory HEX or flash readback is available. No reset, bootloader entry, erase, upload or flash readback was attempted.

## Restoration requirements

Before any supervised upload:

1. Obtain or create an approved factory backup and checksum.
2. Confirm the board signature through a read-only bootloader handshake.
3. Verify the selected board by VID/PID and physical role.
4. Disconnect motor power and preserve the IR remote hardware.
5. Use an adult-supervised emergency stop and a bounded upload timeout.
6. Verify the post-upload checksum and restore the factory image if the test fails.

The current bundle is an official source preservation/reference bundle, not a factory binary backup.
