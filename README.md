# LivingSchoolOS and the ELEGOO Smart Robot Car V4.0

Teacher review edition | 16 December 2026 | Android app version 11.0

This project connects an HONOR tablet to an ELEGOO robot car. The tablet interprets controller input, spoken commands, camera frames and distance readings. An ESP32-S3 camera module hosts the control page and passes movement requests to the car's Arduino Uno. The AI chat backend is a separate part of the project.

## A short review route

1. Open [MainActivity.java](LivingSchoolOS/app/src/main/java/com/livingschool/os/MainActivity.java). Search for armMotors, waitingForInput and disarmMotors to trace a Start button press through to Emergency Stop.
2. Read [RobotModeTest.java](LivingSchoolOS/app/src/test/java/com/livingschool/os/RobotModeTest.java) for examples of sensor input, target tracking, steering and recognized phrases.
3. Follow a request from [Esp32WebControl.java](LivingSchoolOS/app/src/main/java/com/livingschool/os/Esp32WebControl.java) to [app_httpd.cpp](ELEGOO/ESP32/ESP32_CameraServer_STA_Tablet_2026/app_httpd.cpp), then to [the Uno application](ELEGOO/Uno/SmartRobotCarV4_gyro_telemetry/ApplicationFunctionSet_xxx0.cpp).
4. Compare the modified firmware with the manufacturer references below. The bundled libraries, ELEGOO reference code and historical experiments are included for context. They should be distinguished from project changes.

## How the pieces connect

    DualSense over Bluetooth ----+
    Tablet rear camera ----------+--> Android app --HTTP over Wi-Fi--> ESP32-S3 --UART--> Uno --> wheels
    Four range sensors --USB-----+         ^                             ^
    Tablet microphone -----------+         +------ gyro readings --------+--------- Uno MPU6050

    Browser --> ESP32 /tablet --> same ESP32 control handlers
    Android chat --> gateway and server --> AI worker and speech services

The tablet camera supplies body tracking and scene analysis. The ESP32 has its own separate camera. The four range readings arrive through the tablet USB port independently of the Uno gyro data.

## Android source map

The [main Java directory](LivingSchoolOS/app/src/main/java/com/livingschool/os) contains the following implementation files.

| Area | Files and responsibilities |
| --- | --- |
| Manual control | DualSenseInput.java interprets triggers and steering. Esp32WebControl.java maps these to the web protocol. |
| Sensors | ArduinoUsbManager.java handles USB permission and serial lines. RobotTelemetry.java parses front, back, left and right readings. |
| AI driving | TabletVision.java reads camera frames and checks scene motion. AutonomousNavigator.java selects a maneuver. MainActivity.java schedules and scales its output. Driving decisions use local rules. |
| Follow | TabletVision.java estimates shoulder positions. FollowNavigator.java confirms a target over several frames, steers and stops on loss. It does not identify a particular individual. |
| Voice Control | OfflineCommands.java runs Vosk. VoicePhrase.java matches English commands. VoiceMovement.java times straight moves and integrates gyro measurements for turns. |
| Conversation | MainActivity.java, VoiceCommands.java, AudioEngine.java and NetClient.java cover speech recognition, wake phrases, playback and server messages. |
| UI and diagnostics | RobotEyesView.java, FaceView.java, LocalUsbBridge.java and the other Java files implement presentation and diagnostics. |

A complete line such as `Front: 120 cm | Back: NO ECHO | Left: 99 cm | Right: 85 cm` is accepted. A missing echo is represented by a nominal distance of 275 cm. It is not proof that the path is clear. An absent or stale stream is handled separately. AI and Follow wait up to 12 seconds after Start for fresh input. The 1.8 second range freshness check and emergency stop remain in place.

## Firmware and web interface

- [ESP32 tablet build](ELEGOO/ESP32/ESP32_CameraServer_STA_Tablet_2026) contains the station-mode sketch, camera files, HTTP handlers and the embedded [tablet page](ELEGOO/ESP32/ESP32_CameraServer_STA_Tablet_2026/tablet_control.h). The route named /tablet-sim can forward physical commands. Do not assume it is a simulator.
- [Uno gyro build](ELEGOO/Uno/SmartRobotCarV4_gyro_telemetry) contains the modified sketch, application logic, device drivers, MPU6050 code and bundled libraries. The parent folder holds reference files.
- [Factory camera variants](ELEGOO/Factory) and [the V1.3 restoration source](ELEGOO/Restoration/Manufacturer_Source) provide comparison material. The relevant board is ESP32-S3-WROOM-1, channel 9.
- [Protocol notes and simulator](ELEGOO/Protocol), [diagnostic firmware](ELEGOO/Diagnostics), [UART project](ELEGOO/UART), [Android TCP diagnostic](Esp32TcpDiagnostic) and [firmware references](LivingSchoolOS/firmware) document development. Earlier STA and pre-gyro versions are under ELEGOO/ESP32.
- [Official ELEGOO repository](https://github.com/elegooofficial/ELEGOO-Smart-Robot-Car-Kit-V4.0-New) is the upstream reference.

## Backend, experiments and tests

The [LivingSchoolOS project](LivingSchoolOS) includes server.js, gateway.js, speech-broker.js and live-context.js. See [backend](LivingSchoolOS/backend) for speech workers and [madhatter_gpu_worker.py](LivingSchoolOS/scripts/madhatter_gpu_worker.py) for PC inference. The MadHatterAI runtime directory holds external models, environments and runtime data. The worker source lives with LivingSchoolOS.

See scripts and deploy for setup utilities, ros2 for robotics experiments, tests for standalone tests, app/src/test for unit tests and app/src/androidTest for Android tests. History contains earlier source snapshots, including server versions. ThirdParty contains the RoboEyes reference. Older reports describe their own builds and may differ from the current source.

## Evidence and limitations

The previous development run passed 12 Android JVM tests. The tablet matched synthesized "Turn around" and "Please turn around" while disarmed. Live camera labels and pose processing were observed. Physical following, autonomous driving and voice-driven movement were not verified in that run. The review copy has not been run against hardware.

No separate sketch for the four-direction sensor board was located. The Android receiver, sample input and tests are included. No hardware was read during packaging. Firmware versions here are the local source snapshots.

## Reviewing without hardware

Open this directory in a text editor or IDE. No device or credentials are needed to read the files. This is a source review package. It omits real credentials, private signing material, raw firmware dumps, installed tools, generated builds, audio, large model files and unrelated third-party evaluation checkouts. Some network addresses and local paths are replaced. The original Gradle configuration expects private files, and the ESP32 station sketch expects credentials.h. For an independent build these must be provisioned separately along with dependencies, the Gradle wrapper binary and [Vosk small English US 0.15](https://alphacephei.com/vosk/models). No teacher needs the student's credentials.

The file SHA256SUMS.txt lists the exported files and their checksums. The ZIP contains the same review folder.