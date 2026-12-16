# Mad Hatter Robot — Real-Time Voice AI and XiaoZhi Integration

## Objective

Upgrade LivingSchoolOS into a fast, natural, interactive voice assistant by combining XiaoZhi-compatible real-time techniques with the existing HONOR tablet client, Ubuntu services, ROS 2 Lyrical workspace, RoboEyes renderer, authenticated gateway, Whisper, Qwen and Pocket TTS infrastructure.

XiaoZhi is an integration framework, not a replacement for the existing system. Production services remain the rollback path; physical movement remains disabled.

## Requirements checklist

- [ ] 1. Streaming STT: process speech before utterance completion.
- [ ] 2. Streaming LLM: progressively generate responses.
- [ ] 3. Streaming TTS: begin playback before the response is complete.
- [ ] 4. VAD: detect speech start and end automatically.
- [ ] 5. Barge-in: interrupt robot speech naturally.
- [ ] 6. Arabic dialect support, prioritizing natural Saudi colloquial Arabic.
- [ ] 7. AEC to reject robot-speaker echo.
- [ ] 8. Persistent authenticated WebSocket connection.
- [ ] 9. ROS synchronization for speech, expressions, eyes and simulated movement events.
- [ ] 10. Stage-by-stage latency measurement and 1–2 second target investigation.
- [ ] 11. Wired gooseneck and wireless USB-C microphone selection.
- [ ] 12. Kisonli/external speaker routing through the tablet where compatible.
- [ ] 13. Real-time noise suppression.
- [ ] 14. Simultaneous microphone, speaker and charging compatibility verification.
- [ ] 15. Session conversation context and follow-up understanding.
- [ ] 16. Saudi-Arabic STT/LLM/TTS model verification, not MSA-only assumptions.
- [ ] 17. Privacy and safety: mute, visible indicators, explicit listening, minimal retention and independent hardware safety.

## XiaoZhi repositories to evaluate

- https://github.com/78/xiaozhi-esp32
- https://github.com/xinnan-tech/xiaozhi-esp32-server
- https://github.com/TOM88812/xiaozhi-android-client
- https://github.com/hackers365/xiaozhi-esp32-server-golang

For each repository record availability, license, maintenance, protocol, supported features, build requirements and data-transfer/authentication implications. Retrieve source only into an isolated development directory.

## Integration constraints

- Preserve the REVIEW_DEVICE Android application, RoboEyes, anonymous camera gaze/presence, ROS 2 Lyrical, authenticated port-9444 gateway, TLS/authentication, Whisper, Qwen, Pocket TTS, Alba English voice, Arduino/ESP32 firmware, production services and rollback.
- Do not silently substitute voices or claim cross-language identity without generated-sample verification.
- Restrict the ROS MCP bridge to expressions, interaction states, read-only sensors and simulated movement events. No shell, GPIO or motor control.
- Keep all physical movement disabled and require school approval before classroom deployment.
- Identify cloud services, data transfer, cost and authentication before activation.
- Install the integrated signed test APK only after backend and automated checks pass; do not publish a release.

## Execution checklist

- [x] Persisted this specification.
- [x] Audited current Android/ROS/WSS contracts.
- [x] Audited XiaoZhi repositories and licenses.
- [x] Created isolated XiaoZhi development area.
- [x] Implemented XiaoZhi message normalization for the isolated ROS gateway.
- [x] Implemented restricted ROS MCP bridge.
- [x] Implemented isolated XiaoZhi-compatible WebSocket development gateway and Android xiaozhi flavor.
- [ ] Added automated tests and cancellation/recovery tests.
- [ ] Benchmarked latency, CPU, RAM, audio routing and dialect quality.
- [ ] Installed and physically verified signed test APK.
- [ ] Documented blockers, evidence and rollback instructions.

## Initial repository audit (2026-12-14)

All four requested repositories were reachable and shallow-cloned under `vendor/xiaozhi-eval/` at the current main revisions. The ESP32 firmware and Python server advertise MIT licensing; the requested Android client advertises Apache-2.0; the Go server declares MIT. The firmware provides WebSocket and MQTT/UDP transports, offline wake words/VAD, streaming ASR/LLM/TTS, MCP and AEC-capable full-duplex on suitable hardware. The Android client is a separate Flutter multi-platform client, not a drop-in module for this Java application. The existing LivingSchoolOS authenticated WSS contract and ROS gateway remain the integration boundary.

The first safe integration artifact is `ros2/gateway/mad_hatter_mcp_bridge.py`. It exposes only `set_expression`, `set_interaction_state` and read-only `get_sensor_snapshot`; arbitrary shell, GPIO, motor and unrestricted ROS tools are rejected. Its four deterministic safety tests pass. It is not yet attached to the production gateway.

`ros2/gateway/xiaozhi_protocol.js` now normalizes XiaoZhi-style `hello`, `listen`, `abort`, `chat` and state messages, emits `stt`/`llm`/`tts` event shapes, and rejects unsupported languages outside `en`, `es`, `ar`, and `de`. Its protocol tests pass. `ros2/gateway/xiaozhi_ros_gateway.js` is running in isolation on Ubuntu at port `9555`; production port `9444` is unchanged. The signed `xiaozhi` Android flavor connects to `/xiaozhi/v1/`.

The authenticated end-to-end test passed through the ROS bridge: XiaoZhi hello handshake, chat request, ROS AI action, Pocket TTS action, XiaoZhi STT/LLM/TTS event shapes, binary audio delivery and result response. Measured latency was 3702 ms and audio was received. The tablet has the xiaozhi flavor installed and the gateway log records a live `/xiaozhi/v1/` session.

This does not yet verify physical speech, AEC, external microphone/speaker routing, charging compatibility or Saudi-Arabic quality. The Android audio path currently submits completed WAV turns to the ROS adapter; true Opus chunk-level streaming STT/TTS and full XiaoZhi VAD/barge-in remain unfinished.

## Performance profile (2026-12-14)

Twenty authenticated text conversations completed through the isolated XiaoZhi gateway, ROS AI action and Pocket TTS action. Median end-to-end result latency was 2,904 ms, P95 3,168 ms, worst case 3,175 ms; average AI stage was 1,851 ms and average TTS stage 1,012 ms. This confirms the current path is still sequential and does not meet the 1–2 second first-audio target. It is a real runtime benchmark, not a physical microphone test.

Current blockers for full acceptance: physical microphone/speaker/AEC and Saudi-Arabic testing require interactive device participation; true chunk-level streaming and VAD/barge-in still require implementation. No production service, credential, TLS contract, Android release or physical movement path was changed.

## Status policy

Each requirement must be reported as: implemented and verified; implemented but awaiting physical test; blocked by a named technical limitation; or not implemented. Simulated tests never substitute for microphone, speaker, camera or classroom-hardware verification.

## Windows GPU worker assessment (2026-12-14)

The RTX 5060 was detected with 8,151 MiB VRAM and driver 621.01. X: had approximately 114 GB free. `X:\MadHatterAI` was created with model, cache, environment, runtime, script, log, benchmark, config and temp directories. An isolated Python 3.12 environment was created on X: with CUDA PyTorch 2.11.0+cu128, Faster-Whisper, Transformers, Accelerate and bitsandbytes. CUDA validation passed against the RTX 5060.

Faster-Whisper small downloaded/loaded successfully on CUDA in 19.84 seconds. Qwen3-4B weight download completed, but the first 4-bit Transformers load was too slow on Windows (398 tensor load progress was still incomplete after roughly 30 seconds), so it was stopped before generation benchmarking. No GPU model was promoted to production. The presentation startup/shutdown scripts exist, but the worker currently remains a CUDA-validated placeholder until a measured model runtime is selected.

## Performance correction work (2026-12-14)

Root cause: the XiaoZhi development gateway waited for the ROS AI action and then the ROS TTS action to return complete payloads before sending audio. A 20-request runtime benchmark measured median 2,904 ms, P95 3,168 ms and worst case 3,175 ms; average AI was 1,851 ms and TTS 1,012 ms.

The ROS speech action now consumes Pocket's existing sentence-stream endpoint and publishes audio chunks in action feedback, and the isolated gateway relays those chunks as XiaoZhi-style `audio.segment` binary frames. The ROS interface rebuild succeeded. This is sentence-level TTS streaming after complete AI output; token-level LLM streaming and physical first-audio validation remain incomplete.

## Streaming bridge update (2026-12-14)

The isolated XiaoZhi bridge now reads the resident local llama.cpp endpoint with `stream:true`, emits sentence boundaries while tokens arrive, and submits each sentence to the ROS Pocket TTS action. Pocket feedback chunks are relayed immediately as binary XiaoZhi frames. A live authenticated test produced first audio in 1,147 ms and completed in 2,335 ms. Twenty repeated text requests completed with median final-result latency 2,115 ms, P95 3,171 ms and worst case 3,612 ms. These are server-side text tests; Android microphone/AEC/barge-in and Arabic quality remain unverified.

## Windows GGUF GPU worker (2026-12-14)

- Installed the official CUDA-enabled Windows llama.cpp runtime under `X:\MadHatterAI\runtime\llama.cpp` (build `b13267`).
- Downloaded the official `Qwen3-4B-Q4_K_M.gguf` from `Qwen/Qwen3-4B-GGUF` (2,497,280,256 bytes).
- Resident server: `127.0.0.1:9931`, maximum practical GPU offload (`-ngl 99`), Flash Attention auto, context 8192, reasoning disabled.
- RTX 5060 validation: 8,151 MiB total VRAM; resident llama.cpp used about 1,812 MiB at idle after warm-up.
- Warm local streaming benchmark: English TTFT 79 ms / total 1,097 ms; Arabic TTFT 61 ms / total 1,435 ms; Spanish TTFT 265 ms / total 1,745 ms; German TTFT 290 ms / total 2,174 ms. These are LLM-only timings and exclude STT, TTS, network and tablet playback.
- llama.cpp timing logs showed approximately 19.1–19.7 generated tokens/second for the short benchmark responses.
- Added an authenticated private LAN proxy at `192.0.2.210:9940`; it forwards only the OpenAI-compatible chat route to the loopback llama server. Health and authenticated Windows-side requests passed.
- Restarted the isolated Ubuntu XiaoZhi gateway with the private GPU URL and dedicated worker-token file. A gateway smoke request reached the gateway but did not complete through ROS/TTS within the observation window; this remains unverified and is not marked complete.
- No Android APK was rebuilt for this worker change. Physical microphone, speaker, TTS routing, tablet playback, AEC and true end-to-end GPU conversations remain unverified.

### GPU gateway smoke repair (2026-12-14)

The failed smoke request had two concrete integration defects. First, Ubuntu's Python URL client inherited an outbound proxy and stalled before connecting to the private `192.0.2.210` worker. The bridge now uses a proxy-free opener only for the private worker URL. Second, the Windows proxy was reading `private/app.token` while Ubuntu was configured with the dedicated worker credential, producing HTTP 401 responses. The GPU startup script now passes `X:\MadHatterAI\config\worker.token` explicitly.

After both fixes, the authenticated ROS/XiaoZhi smoke test passed through the Windows Qwen3 worker and ROS Pocket TTS:

```text
answer=Hello! I'm LivingSchoolOS, your playful theatrical school robot. How can I assist you today?
latency_ms=3899
first_audio_ms=1478
xiaozhi_ros_gateway_e2e=PASS
```

This is a real server-to-server streaming/audio test. It is not a physical microphone, speaker or Android playback measurement.

## Tablet duplicate-audio repair (2026-12-14)

Source inspection found a real replay hazard: the isolated gateway relayed Pocket feedback chunks as binary audio and retained a legacy aggregate-audio relay in the final result handler. The gateway now marks each request as streamed and suppresses aggregate audio after the first streamed segment. The Android client also tracks streamed playback per request and routes streamed chunks through one queue instead of treating them as independent legacy clips. Presentation subtitles are hidden in the response handlers.

The `xiaozhiDebug` APK compiled successfully with the installed Eclipse Temurin JDK 25 after the system Java 8 default caused the initial Gradle failure. The tablet was visible earlier but disconnected again before installation; APK installation and physical playback verification are therefore still pending.
