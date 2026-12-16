# ELEGOO Smart Robot Car V4.0 integration plan

Status: analysis only. No firmware was flashed and physical motor output remains disabled.

## Verified board and protocol

The tablet identifies the motor board as `0x1A86:0x7523` (CH340). The Android serial port opens at 9600 baud, but the installed firmware has emitted no unsolicited telemetry. The main Arduino remains the source of the verified four-channel ultrasonic stream.

ELEGOO's official V4.0 firmware is `SmartRobotCarV4.0`, version 2.1.2. Its serial protocol is newline-delimited JSON, maximum message length 128 bytes, with fields `N`, `H`, `D1`–`D4`, and `T`. Relevant commands include:

- `N=100` / `N=110`: clear functions and stop/idle.
- `N=2` / `N=3`: directional movement, with direction and speed parameters.
- `N=4`: independent left/right speed control.
- `N=21`: ultrasonic query.
- `N=101`: tracking, obstacle-avoidance or follow mode.
- `N=102`: rocker-control mode.

The official implementation drives the TB6612-style motor interface using right/left direction pins, right/left PWM pins and a standby pin. It also contains the IR remote state machine, MPU6050 initialization/calibration, voltage monitoring, ultrasonic and line sensors, RGB control and servo control. The board starts at 9600 baud and prints a startup line, but the current connected board did not produce it during observation.

References: [official V4.0 repository](https://github.com/elegooofficial/ELEGOO-Smart-Robot-Car-Kit-V4.0-New), [official README/protocol](https://github.com/elegooofficial/ELEGOO-Smart-Robot-Car-Kit-V4.0-New/blob/main/README.md).

## Safe integration plan

1. Preserve and checksum the factory firmware before any upload. Do not overwrite the board until an adult-approved rollback image and wiring checklist exist.
2. Add a tablet-side protocol adapter that sends only validated, bounded commands. Default to `N=100` stop and keep the physical actuator gate disabled.
3. Require an explicit supervised enable sequence: developer mode, motor power physically connected, emergency-stop held ready, obstacle sensors valid, controller present, and fresh board heartbeat.
4. Enforce a command watchdog. If no valid command/heartbeat arrives within a short fixed deadline, send stop and locally mark the board unsafe. A disconnect, malformed response, stale telemetry, low battery, invalid sensor data or controller loss must also stop.
5. Keep independent safety layers: Android actuator gate, serial command validator, board-side timeout/standby, and a physical power/emergency stop. A 50% PWM cap is not treated as a guaranteed safe speed.
6. Use the four ultrasonic sensors for a stop zone and obstacle warning, but do not assume they identify the camera-selected person. Unknown or stale distance data blocks motion.
7. Preserve IR remote behavior. Android commands must not replace or disable the factory IR state machine; the revised firmware, if needed, must retain the original IR mappings and standby behavior.
8. Add telemetry only through a separately reviewed firmware revision: device identity/version, heartbeat, battery voltage, MPU6050 readings, motor state and command acknowledgements. Telemetry must be bounded and must not starve IR processing.
9. Test first with motor power disconnected, then wheels lifted, then supervised floor testing with a physical stop. Never test autonomous navigation around students.

## Controller verification

Android `dumpsys input` currently identifies the connected controller as `DualSense Wireless Controller`, Sony vendor `0x054c`, product `0x0ce6`. LivingSchoolOS now consumes Android gamepad/joystick motion events and displays R2, L2, left-stick steering and capped simulated left/right outputs. Physical output remains disabled.

To complete physical input verification, move R2, L2 and the left stick while Developer mode is open and confirm the displayed values change proportionally, return to zero at neutral, and never exceed ±50% simulated output. No controller input is sent to the ELEGOO board.

## Current limitations

- No factory firmware image/backup was found in the local workspace; the official source is identified, but no upload or backup extraction was attempted.
- The connected ELEGOO port is open, but its installed firmware has not provided a startup line, heartbeat or telemetry. Its exact installed firmware revision therefore remains unverified.
- Battery, MPU6050 and IR behavior are source-confirmed in the official firmware, not physically verified on this board.
- Physical motor control remains intentionally disabled.
