# ELEGOO ESP32-S3 STA tablet protocol test

Date: 2026-12-15. Target: ELEGOO ESP32-S3-WROOM-1 camera module on COM11, chip revision v0.2, MAC `28:84:85:81:01:60`, 8 MB flash and 8 MB PSRAM. The user stated that the Arduino shield and motor supply were disconnected. This was not electronically measurable through COM11.

## Changes

- Wi-Fi is Station-only using the supplied HONOR hotspot credentials in private `credentials.h`. The ESP32 does not start its former SoftAP. On DHCP success, it prints the assigned IP; it retries connection after disconnection.
- The existing camera services remain on HTTP ports 80 and 81. Port 80 serves `/tablet`, `/tablet-health`, and `/tablet-sim` in addition to the camera handlers.
- The tablet page has forward, backward, left and right buttons and a 0-255 speed dial. A held arrow requests an example every 250 ms. Pointer release, pointer cancellation, browser blur and hidden-page events produce a simulated `{"N":100}` stop. Request failures display connection loss and a local stop frame.
- The simulator validates direction 1-9 and speed 0-255 and rejects out-of-range requests with HTTP 400. Directions 1-8 produce `N:102` frames; direction 9 produces `N:100`.
- All `/tablet-sim` responses contain `"forwarded":false`. The tablet endpoints have no UART write. They are for communication and protocol verification while the motor board is disconnected, not physical motor control.
- The inherited raw TCP port 100 keeps the manufacturer's heartbeat and stop-on-TCP-loss logic. This variant also retains the prior diagnostic gate that prevents actuator command forwarding from raw TCP; it accepts read-only diagnostic requests. The camera and HTTP server were restored from their inherited diagnostic switches for this tablet variant.
- UART2 remains at 9600 8N1, RX GPIO3 and TX GPIO40. The original source and recovery images were not edited.

## Build and installation

- Arduino ESP32 core 2.0.14, board `esp32:esp32:esp32s3:CDCOnBoot=cdc,FlashSize=8M,PartitionScheme=default_8MB,PSRAM=opi`.
- Final build: 2,971,417 bytes of program storage (88%); 76,180 bytes of global RAM (23%).
- Final application binary SHA-256: `10714313849B6C956E101884D1B76906AF4C6C64307E736E5650B3502629F7C7`.
- Final app-only flash at `0x10000` on COM11: 2,971,776 bytes written; esptool reported **Hash of data verified**. Bootloader, partition table and NVS were not written.
- The fresh 8 MB read-only backup before this change is `Factory_Restoration_2026-12-15/COM11_factory_before_STA_tablet_8MB.bin`, SHA-256 `9A964E95F9DC94E937E2C0568CA043A9DEB92D11EEC05D44B6D4021400718987`. The earlier recovery backup is unchanged.

## Live results from HONOR tablet through USB ADB

- Hotspot adapter `wlan2` had address `10.141.62.189/24`; neighbor table identified the ESP32 MAC at **10.141.62.19**.
- Two tablet-to-ESP32 ICMP pings succeeded.
- Final COM11 boot log: `Wi-Fi hotspot associated`, `DHCP IP: 10.141.62.19`, `Camera Ready! Use 'http://10.141.62.19' to connect`, `STA IP: 10.141.62.19`.
- `GET /tablet-health`: `{"connected":true,"ip":"10.141.62.19"}`.
- `GET /tablet`: HTTP 200.
- `GET /capture`: HTTP 200, `image/jpeg`, 18,790 bytes. `GET /status`: HTTP 200.
- Raw TCP port 100 returned `{Heartbeat}` on a passive connection.
- `GET /tablet-sim?d=1&s=128`: `{"N":102,"D1":1,"D2":128}`, `forwarded:false`.
- `d=2&s=255`, `d=3&s=0`, `d=4&s=64`: matching backward, left and right examples, all `forwarded:false`.
- `d=9&s=0`: `{"N":100}`, `forwarded:false`.
- `d=1&s=300` and `d=0&s=128`: HTTP 400.

Open **http://10.141.62.19/tablet** in the tablet browser while its hotspot is on. Automatic browser launch via ADB was rejected by the execution policy; the URL itself was verified using tablet-side HTTP requests. The address is assigned by the hotspot's DHCP and may change on reconnect.

The firmware contains the temporary hotspot password supplied by the user. The password is not repeated in this report. When the password changes, edit private `credentials.h`, rebuild and reflash only this ESP32 app image.

## Limits

The tablet page's button press and touch release were validated by source review, JavaScript syntax check, and direct tablet-side HTTP endpoint requests. Automatic browser launch was blocked, so a visual touch interaction was not observed. UART motor commands were intentionally not emitted, and the disconnected Uno and motors were not operated. The source-defined raw TCP heartbeat and stop behavior were preserved; the test observed one heartbeat, not an induced Wi-Fi-loss motor stop.
