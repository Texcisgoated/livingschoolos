# Living School OS — Phase 1.5 and Phase 2 report

Date: 2026-12-07. This report distinguishes tested behavior from hardware-dependent work.

## Completed infrastructure

- Existing Ubuntu Phase 1 AI models and inference services were preserved. `living-school-ai.service` is active.
- Dedicated Cloudflare tunnel `living-school-ai` (ID `92ab3b21-8948-4179-8b57-6cdc87334d0d`) and proxied `aichat.laskify.com` CNAME (ID `831214deeef189187a0e1a4d62b4fb9f`) route to the existing HTTPS backend on 8443. The original Texco tunnel and unrelated services were untouched.
- Origin TLS validates the existing certificate using a CA pool and `originServerName=texco`; `noTLSVerify=false`. HTTPS/WSS terminate at Cloudflare. No router port forwarding was added.
- Dedicated cache bypass ruleset `a0eb2cd91e2044f086d07ea5dd22186d`, rule `fde54623f87d4fc0a5299b9222635a93`. The observed public response was `cf-cache-status: DYNAMIC` and `Cache-Control: no-store`.
- A private 256-bit app credential and a different restricted camera credential are in server `auth/` files with limited permissions. The Android build reads the app credential from a local ignored file. The APK is private and the key is revocable by server token rotation.
- WebSocket sessions provide handshake authentication, a session token, expiry/revocation, heartbeat, reconnect, request IDs/cancellation, bounded queues, rate/payload limits and voice priority. Unauthenticated HTTP and WebSocket requests return a plain generic 404.
- Camera preview relay accepts restricted JPEG uploads, throttles frames and keeps them in memory. Camera analysis is disabled by default. HuskyLens metadata has a separate route. No user media or conversation persistence was added.

## Infrastructure verification

| Test | Observed result |
| --- | --- |
| Public DNS and HTTPS | Host resolves to Cloudflare; unauthorized `/` returned 404 in 0.433 s in a final check. |
| Unauthorized WebSocket | Upgrade returned 404. |
| Authenticated remote chat | `wss://aichat.laskify.com/session` returned a chat result in 493 ms server latency in the final sample. |
| Authenticated remote voice | Whisper transcript, AI answer and 289,068-byte WAV returned; 4,197 ms server latency in the final sample. Earlier Phase 1 voice samples: 3.47–3.88 s. |
| Restricted camera upload | Synthetic JPEG upload returned 200 and 775-byte binary frame reached subscribed WebSocket client. Camera credential `/health` returned 404. |
| Session access and revocation | Session bearer HTTP 200; raw app bearer HTTP 404; revoke returned 200, WebSocket closed 4003, revoked HTTP 404; new handshake succeeded. |
| Session expiry | Temporary short-expiry service test closed the socket 4003; normal expiry restored to 30 minutes. |
| Server and tunnel | Both user services active in final check. Original inference functionality remained available. |
| Linger | `Linger=no` remains. User service restart after server reboot may require user login. Changing this needs privileged approval. |

The final remote voice transcript answered a historical quotation incorrectly. This demonstrates model quality limitations of the 0.5B model; it is not a connectivity or audio failure. The five-second voice target was met in that sample but may vary with prompt length and CPU load.

## Android deliverable and tests

Source: `C:\Users\Student\LivingSchoolOS`. Signed release APK: `app\build\outputs\apk\release\app-release.apk`, 223,411 bytes, SHA-256 `5ED872CC825EE9D39268C459DF7B79B65F7BF2F04CD3ED618C16B5C583C29A7E`. The private signing key and credentials are excluded from source control.

The app is native Java/XML/Canvas with `minSdkVersion 19`. It was built with Android Gradle Plugin 8.13.2, Gradle 8.13, JDK 17 and SDK 35, installed and launched on a visible 1024×600, 1 GiB, API 19 emulator. The final release showed `READY • REMOTE` and live server CPU/RAM values. Earlier tests showed `READY • LOCAL` with verified certificate pinning. Remote text chat, push-to-talk from emulator virtual microphone, transcription, reply and WAV playback worked. Simulation mode showed simulated camera and hardware acknowledgement. Logcat after final launch showed no FATAL EXCEPTION; the activity remained resumed. Final release total PSS was 9,194 KiB in a sampled idle `dumpsys meminfo` reading. This excludes system services and is one sample, not a peak measurement.

The app required a legacy TLS compatibility adjustment: Android API 19 preferred unusable IPv6 in the emulator and did not offer the ECDSA cipher suite needed by the Cloudflare edge by default. The app selects IPv4 addresses and explicitly enables verified TLS 1.2 cipher suites. It bundles current trusted ISRG roots for API 19 and pins the local certificate. Certificate checks were not disabled. The API 19 emulator browser showed a trust warning for the Cloudflare certificate; the app itself established verified remote WSS.

Screenshots are under `screenshots/`: `overview.png`, `face.png`, `conversation.png`, `vision.png`, `hardware.png`, `diagnostics.png`, `settings.png`, plus `release-final-overview.png`, `remote-chat.png`, `voice-tested.png`, and `simulation-tested.png`. The first seven were captured during screen inspection; later release changes were small and the final overview was recaptured.

## Not yet verified on physical hardware

- The physical Samsung tablet is not connected. Wi-Fi APK transfer and install await its LAN address/available install path. No temporary transfer service was started, so there is none to remove. Android 4.4 Wi-Fi ADB may require an initial USB authorization. The signed APK is ready locally.
- Physical microphone, speaker, Wi-Fi TLS, Bluetooth SPP, ESP32 firmware/actuators, HuskyLens, and ESP32-CAM were not available for hardware tests. Their protocols and app paths are implemented, but end-to-end hardware behavior is unverified.
- Peak CPU/RAM over an extended school demonstration, exact animation frame rate, physical battery impact and long-duration stability were not measured. The app has no local AI inference and the release APK is well below 10 MB.
- SmolVLM remains disabled; no acceptable CPU benchmark was demonstrated. MobileNet-SSD is installed from Phase 1, but camera analysis remains off by default.

## Documentation and rollback

See `README.md` for build/install, `SERVER.md` for infrastructure and rollback, `PROTOCOL.md` for WSS, `BLUETOOTH.md` for SPP and `CAMERA.md` for ESP32-CAM. Rollback is confined to the dedicated tunnel/DNS/cache rule, gateway backend changes and user service; it does not touch the original Cloudflare tunnel or unrelated websites.
