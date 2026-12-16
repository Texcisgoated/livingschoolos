# ELEGOO factory joystick communication architecture

Analyzed 2026-12-15. Scope: restored ESP32-S3-WROOM-1 channel 9 V1.3 camera firmware, official ELEGOO app package from the manufacturer's Smart Robot Car V4.0 kit archive, official communication protocol PDF, and the packaged Uno V1 reference source. The Uno reference is evidence of protocol interpretation, **not** a claim about the firmware currently installed on the user's disconnected Uno.

## Evidence levels

- **Firmware source:** directly establishes what the factory ESP32 sketch implements.
- **Official protocol and Uno reference:** establish frame semantics at the Arduino side.
- **Packaged app metadata:** establishes shipped class and method names and string literals; native IL2CPP method bodies were not recovered, so exact app touch timing and release choice are not proven.
- **User observation:** the restored camera sends video visible in the ELEGOO app, but the image is inverted. That confirms a working camera path from the user's phone, not the joystick packet contents.
- **Offline simulation:** locally generated example frames. No TCP, UART, or movement command was sent to the live hardware.

## Architecture

```mermaid
flowchart LR
  P["Phone: ELEGOO app<br/>JoyStick / RobotCarControlUIForm<br/>NetManager / SocketHelper"] -->|Wi-Fi AP channel 9| AP["ESP32-S3 AP<br/>ELEGOO-[MAC derived]<br/>192.0.2.1"]
  AP -->|raw TCP, port 100<br/>brace-framed commands| S["ESP32 SocketServer_Test<br/>ESP32_CameraServer_AP_2023_V1.3.ino"]
  S -->|9600 8N1, ESP RX GPIO3 / TX GPIO40<br/>command frames| U["Arduino Uno serial parser<br/>N102 D1 direction D2 speed"]
  U -->|reply frames ending in }| S
  S -->|reply frames| P
  AP -->|HTTP port 80<br/>/, /status, /control, /capture, /Test| H["camera_httpd"]
  AP -->|HTTP port 81<br/>/stream MJPEG| V["stream_httpd"]
  H --> C["Camera sensor"]
  V --> C
  S -.->|{Heartbeat} every ~1 s| P
  P -.->|{Heartbeat} reply expected| S
  S -.->|{&quot;N&quot;:100} on disconnect / timeout| U
```

## Network services and transport

| Port | Transport | Factory purpose | Evidence |
|---|---|---|---|
| 80 | TCP/HTTP | Camera page and camera controls: `/`, `/status`, `/control`, `/capture`; also `/Test`, `/test1`, `/test2`. `/Test` uses the MJPEG stream handler. | `app_httpd.cpp` lines 1212-1401. ESP-IDF `HTTPD_DEFAULT_CONFIG()` gives port 80; camera handler registration shown directly. |
| 81 | TCP/HTTP | MJPEG `/stream`, `multipart/x-mixed-replace` with JPEG parts. | `app_httpd.cpp` lines 92-94, 1267-1273, 1403-1408. |
| 100 | Raw TCP | App control connection. The ESP32 reads brace-delimited messages, intercepts `{Heartbeat}`, and passes other frames to UART. No HTTP upgrade, WebSocket framing, or UDP processing appears in this control path. | `.ino` lines 13, 21-120, 193. |

These are **source-defined listening services**, not live port-scan results. The sketch configures an open `ELEGOO-` AP on Wi-Fi channel 9 and prints its AP IP on boot: `CameraWebServer_AP.h` lines 25-27 and `CameraWebServer_AP.cpp` lines 145-162. The packaged app contains the literal `192.0.2.1` and an HTTP camera setting URL. The usual ESP32 soft-AP address is 192.0.2.1; a contemporaneous live network trace was unavailable because the PC has no Wi-Fi adapter.

## Connection lifecycle

1. The user joins the ESP32 AP and connects in the app. Packaged Unity IL2CPP metadata identifies `ProConst.SocketAddress` and `SocketPort`, `NetManager.Init/OnConnect/OnDisConnect/SendMessage`, and `SocketHelper.Connect/ConnectedCallback/ReceiveSorket/AnalyticalData/Closed/SendMes`. The package contains `begin connect`, `connect success!`, `OnDisconnected`, and `{Heartbeat}` string literals. These strongly identify the app's socket layer, but do not expose its call sequence or retry interval.
2. The ESP32's `server.available()` accepts a TCP client and then runs a single `while (client.connected())` loop. It reads one byte at a time, starts at `{`, removes ASCII spaces, ends at `}`, and forwards complete frames except `{Heartbeat}` unchanged to `Serial2`. It collects Uno UART bytes until `}` and writes each complete reply to the TCP client. Source: `.ino` lines 21-74.
3. The ESP32 sends `{Heartbeat}` to the TCP client when more than 1000 ms have passed. Receipt of the exact same frame sets a flag; each heartbeat check clears the flag and resets the miss count, or increments misses. At more than three misses, it breaks the client loop. The effective timeout is roughly four check intervals; exact wall time depends on scheduling and when a client attaches. Source: `.ino` lines 76-96. App metadata contains a matching heartbeat literal and `SocketHelper.AnalyticalData`, but the native body was not decoded, so the app's echo implementation is inferred from the pair.
4. Once per roughly 1 s, the ESP32 checks the soft-AP station count. If zero, it sends `{"N":100}` on UART and breaks. Every exit from the client loop sends `{"N":100}` again, calls `client.stop()`, and logs disconnect. If no client is available on the next outer pass, it sends one further stop frame because `ED_client` was set. Duplicate stop frames are therefore possible and intentional in the source. Source: `.ino` lines 97-120.

The loop is synchronous and handles one accepted control client at a time. The camera HTTP servers are separate ESP-IDF services.

## Joystick frame semantics

The official protocol PDF page 4 defines `{"N":102,"D1":direction,"D2":speed}`. The official Uno V1 reference parser reads `N`, `D1`, and `D2`, enters `Rocker_mode`, and maps direction codes in `ApplicationFunctionSet_xxx0.cpp` lines 1983-2025. It applies the stored direction and speed in lines 547-554. `D2` is read as an 8-bit speed in the reference source; the exact app formula from finger distance to `D2`, dead zone, and update rate are unverified.

| `D1` | Movement | Reference Uno motor behavior at speed `s` |
|---:|---|---|
| 1 | Forward | Both motors forward, with straight-line correction |
| 2 | Backward | Both motors backward, with straight-line correction |
| 3 | Left | Opposite motor directions, each `s` |
| 4 | Right | Opposite motor directions, each `s` |
| 5 | Left-forward | Both forward; one `s`, the other `s/2` |
| 6 | Left-backward | Both backward; one `s`, the other `s/2` |
| 7 | Right-forward | Both forward; one `s/2`, the other `s` |
| 8 | Right-backward | Both backward; one `s/2`, the other `s` |
| 9 | Stop | Switches to standby; stop is the stored movement |

The motor behavior is from the reference Uno source, lines 240-317. It was not exercised on the user's Uno. The official protocol describes `N:100` as "Joystick clear mode" and "Clear all functions being executed" (page 3); the reference Uno handler for `N:100` enters standby and stops motors at lines 1488-1506 and 1925-1931. The `D1:9` case switches to standby at lines 2014-2017, and the standby loop calls motor stop at lines 880-887. The app class `JoyStick` has `OnPointerDown`, `OnDrag`, and `OnPointerUp`; the robot control and camera forms have `JostyHandle`, `JostyNotice`, and `ResetStick`. This supports an input-to-control-message flow, but the IL2CPP metadata alone does not establish whether touch release emits `N:102,D1:9`, `N:100`, both, or another intermediate frame.

The ESP32 does **not** parse joystick direction or speed. It is a transport bridge. It also does not apply a speed limit or detect stale joystick values within a still-responsive TCP session. Those semantics belong to the app and Uno reference code.

## Offline simulation

`simulate_joystick_protocol.py` prints representative complete frames with illustrative speed **128** and the ESP32's expected UART forwarding. It opens no socket or serial port. Result:

| Simulated input | TCP frame | ESP32 UART result |
|---|---|---|
| Forward | `{"N":102,"D1":1,"D2":128}` | Same |
| Backward | `{"N":102,"D1":2,"D2":128}` | Same |
| Left | `{"N":102,"D1":3,"D2":128}` | Same |
| Right | `{"N":102,"D1":4,"D2":128}` | Same |
| Left-forward | `{"N":102,"D1":5,"D2":128}` | Same |
| Left-backward | `{"N":102,"D1":6,"D2":128}` | Same |
| Right-forward | `{"N":102,"D1":7,"D2":128}` | Same |
| Right-backward | `{"N":102,"D1":8,"D2":128}` | Same |
| Release, Uno stop case | `{"N":102,"D1":9,"D2":0}` | Same |
| Release, documented clear | `{"N":100}` | Same |
| Heartbeat reply | `{Heartbeat}` | Intercepted, no UART |
| TCP loss / timeout | No app frame | ESP32 emits `{"N":100}` |

The two release rows show supported **alternatives**, not a claim that the official app sends both. The published PDF lists directions 1-8 and `N:100`; the Uno source adds direction 9. The chosen speed 128 is arbitrary and does not represent an observed app value.

## Source map

| Layer | Original source or packaged component |
|---|---|
| Wi-Fi AP and camera startup | `CameraWebServer_AP.cpp`, `CameraWebServer_AP.h` |
| HTTP camera API and MJPEG | `app_httpd.cpp`, `camera_index.h` |
| TCP server, frame parsing, heartbeat, UART bridge, fail-stop | `ESP32_CameraServer_AP_2023_V1.3.ino` |
| App touch input | `EleRobot.apk` IL2CPP types `JoyStick`, `RobotCarControlUIForm`, `RobotCarCamViewUIForm` in `global-metadata.dat`; original C# source was not supplied |
| App socket layer | `EleRobot.apk` IL2CPP types `ProConst`, `NetManager`, `SocketClient`, `SocketHelper`; original C# source was not supplied |
| Official protocol | `Communication protocol for Smart Robot Car.pdf`, pages 3-4 |
| Uno reference parser and movement mapping | Official kit archive, `TB6612 & MPU6050/SmartRobotCarV4.0_V1_20230201/ApplicationFunctionSet_xxx0.cpp` |

## Open questions

- The actual app's release packet, speed scaling function, direction boundaries, frame cadence during drag, and reconnect backoff require either a passive phone-side capture or recovery of the IL2CPP method bodies. These were not observed.
- The installed Uno firmware version and its exact parser behavior are unknown because the Uno remained disconnected. The table above describes the official packaged V1 reference.
- The phone's live camera display was reported by the user; no live traffic capture or port scan was performed. The app's inverted video is a camera orientation issue outside this communication analysis.

The live ESP32 was not flashed or sent joystick commands. The Uno, motor supply, LivingSchoolOS application, and AI backend were not touched.

