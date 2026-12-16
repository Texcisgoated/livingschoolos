# ROS 2 migration status

## Assessment

The production Ubuntu host is Ubuntu 26.04.1 LTS (`x86_64`), 4 CPU threads,
11 GiB RAM, 98 GiB root storage with 49 GiB free, and Python 3.14. Active
services include the authenticated Node gateway, Cloudflare tunnel, Pocket TTS,
OmniVoice experiment, commentator worker and llama-server. No ROS 2 or colcon
installation was present.

ROS 2 Lyrical Luth is the correct distribution for this host: its official
release announcement lists Ubuntu 26.04 Resolute amd64 as Tier 1. The host does
not yet have the ROS apt repository configured, and `apt-cache` currently finds
no `ros-lyrical-ros-base` package.

## Parallel workspace

The isolated workspace is deployed at `~/living-school-ros2` on Ubuntu and is
also present under `ros2/` in this project. It contains the documented message,
service and cancellable action definitions in `livingschool_interfaces`, a
deterministic interaction coordinator prototype, and package boundaries for
conversation, STT, TTS, gateway, perception, diagnostics and bringup.

The coordinator uses monotonic time, separate presence/conversation concepts,
explicit states, bounded topic queues and action-oriented interfaces. It is not
connected to production and cannot affect the robot or current Android service.

Lyrical build result: all 9 packages compile and install successfully with
Python 3.14. Generated C/C++/Python/Fast-RTPS interfaces were verified with
`ros2 interface show`. The coordinator runs as `/livingschool_interaction` and
publishes `/livingschool/conversation_state` while subscribing to
`/livingschool/presence`.

## Current status

- Implemented: isolated interfaces and package boundaries.
- Implemented: coordinator prototype and QoS configuration.
- Implemented: Lyrical workspace compilation and node startup smoke test.
- Not implemented: production AI/STT/TTS/gateway adapters and action/service
  servers; current packages are buildable boundaries, not end-to-end services.
- Tests: `colcon test` ran zero tests; Python packages return code 5 for no tests.
- Not physically integrated: Android gateway and tablet remain on production
  protocol.
- Preserved: production backend, Pocket worker, authentication, Cloudflare,
  Android app, Bluetooth/ESP32 services and credentials.

## Rollback

The migration workspace is additive. Rollback is simply removing or ignoring
`~/living-school-ros2`; no production unit, backend source, Android APK or
credential was changed.

## Phase 2 integration slice — 2026-12-12

The workspace was rebuilt under native Lyrical after correcting package metadata
and Python package entry points. A real `livingschool_tts` action server now
exists at `/livingschool/tts/generate`; it targets the resident Pocket worker at
loopback `127.0.0.1:3911`, accepts English requests, supports cancellation,
returns generated WAV bytes and does not load a second TTS model. The action
server is running in parallel and production units were not modified.

The adapter was then exercised with a real `rclpy` action client. The resident
worker initially returned HTTP 400 because the first adapter used `text` and an
unsupported voice label; this was corrected to the worker's production schema
(`input`, `The Commentator`). A subsequent real request succeeded:

* valid RIFF/WAV returned: 142,124 bytes;
* action elapsed time: 1.365 seconds;
* reported first-audio/action completion time: 1,356 ms;
* engine: `pocket-tts`;
* output was written and parsed successfully with Python's WAV reader.

The resident Pocket worker was restarted after an intentional local test
process had terminated its loopback port; its systemd unit is active again and
the ROS adapter remains additive. This is a real TTS request result, not a
simulated response. Cancellation and post-cancellation recovery are still not
accepted as verified.

The REST mismatch was resolved by tracing the existing gateway. The ROS AI
adapter now establishes an authenticated WSS session, sends the existing
`chat` schema and handles the JSON result without embedding credentials. A
real request completed in approximately 2.4 seconds and returned an accepted
English response with expression metadata.

A `Transcribe` action was added using the same authenticated WSS session, the
existing binary framing (`UUID + newline + WAV`) and the resident Whisper
path. A real English WAV completed in 3.33 seconds with transcript
`Hello from the Living School Us Ross 2 pocket adapter.` and confidence 0.738.

The chained ROS test completed STT -> AI -> Pocket TTS using three live action
servers: the transcript above, AI answer `Hello! How can I assist you today?`,
expression `happy`, valid output WAV 119,084 bytes, total elapsed 8.39 seconds
(STT 3.475 s; TTS action 2.563 s). This is a real runtime test, not a mock.

Still incomplete: cancellation/recovery acceptance for STT and AI, full
coordinator wiring, Android gateway integration, wake-word and barge-in
behavior, searching/sleep policies, multilingual routing, automated
integration tests, comparative benchmarks and physical tablet integration.
No production backend migration, credential change or release occurred.

## Phase 2 continuation checklist

- [x] Trace and use the existing authenticated WSS protocol for AI and STT.
- [x] Verify one live STT -> AI -> Pocket TTS chain.
- [ ] Pass 20 cancellation/recovery cycles for AI, STT and TTS.
- [ ] Complete coordinator action clients and lifecycle transitions.
- [ ] Connect the Android gateway to ROS while retaining rollback.
- [ ] Verify wake-word handoff, barge-in, inactivity, searching and sleep.
- [ ] Verify four-language routing with real audio.
- [ ] Add and run integration tests and comparative benchmarks.
- [ ] Install and physically verify the Android test build.

The first cancellation stress run exposed a concrete TTS issue: the action
server accepted cancellation only after a blocking HTTP response, leaving the
resident worker busy and causing HTTP 503 recovery failures. The adapter now
propagates cancellation through the worker's existing `/v1/audio/cancel`
endpoint. The 20-cycle gate must be rerun and passed before coordinator or
tablet integration is considered complete.

## Pocket cancellation investigation — 2026-12-12

The live worker uses a process-per-inference child, a non-reentrant engine
lock, and hard termination for cancellation. The previous cancel path killed
the child but returned its HTTP acknowledgement before the owning speech
handler released the lock and before a replacement child became ready. The
next synthesis therefore legitimately received HTTP 503 (`engine busy` or
`model warming up`), rather than a voice-switch or authentication failure.

The worker was corrected to terminate and join the child, clear its pipe and
readiness state, wait for the owning request lock to release, start the
replacement child, and return cancellation readiness separately. The
generation readiness wait was bounded at 15 seconds. The ROS adapter was
restarted against the corrected worker and `/health` returned `ready: true`.

The new 20-cycle stress run did not complete: it remained active for roughly
150 seconds without producing a result and was stopped to avoid continued
load. Thus the required 20/20 acceptance criterion is still **not passed**.
The worker is healthy after the test, but the remaining hang must be isolated
before any coordinator or tablet deployment.

## Cooperative cancellation investigation — 2026-12-12

The installed Pocket implementation was inspected directly. Its
`generate_audio_stream` API accepts a `threading.Event` named `stop` and checks
that event between latent-generation steps and decoded chunks. This confirms
that cooperative cancellation is supported; hard child termination is no
longer the normal cancellation path.

The Pocket worker was changed to pass a shared multiprocessing stop event into
the resident model process, consume the streaming generator, discard partial
chunks on cancellation, and preserve the model in memory. The existing hard
reset remains only in the bounded generation-timeout path. The integration
manifest was updated with the verified payload hashes and the systemd worker
was restarted once to load the isolated change.

Incremental validation:

* 1 cancellation/recovery cycle: passed; statuses were AI cancelled, STT
  cancelled, TTS cancelled/completed race, followed by a successful WAV
  recovery. Elapsed time: 19.62 s.
* 3-cycle run: did not complete; it produced repeated 503s while the worker
  was rebuilding readiness and was stopped. The worker is currently healthy.
* 5-cycle and 20-cycle acceptance runs: not executed after the 3-cycle failure.

The failure means cooperative cancellation is not yet accepted for production:
the remaining issue is a multi-cycle readiness/serialization race, not lack of
Pocket cooperative-cancellation support. Coordinator and tablet deployment
remain deferred until the 20/20 gate passes.

## Independent tracks — 2026-12-12

Track A: Pocket cooperative cancellation is implemented in isolation and one
cycle passes; the 3-cycle gate still fails with readiness/503 behavior.

Track B: The coordinator now has action clients for the live AI and TTS
servers, a `/livingschool/input_text` test ingress, request-id stale-result
guards, conversation-result publication, independent presence/search/sleep
state handling, and recovery transitions. It compiles with the new
`ConversationResult` message. Runtime end-to-end coordinator topic delivery
still needs debugging and is not marked verified.

Tracks C–E remain pending: authenticated Android gateway, multilingual routing,
physical tablet integration, and final performance/cancellation acceptance.

## ROS Android gateway integration — 2026-12-12

The isolated ROS gateway is now running on Ubuntu at TLS port 9444. It uses the
existing app-token authentication and session handshake, keeps DDS private,
and forwards `chat`, `transcribe`/voice binary framing, cancellation, stats and
heartbeat messages to ROS action clients. The bridge process inherits the
official Lyrical environment and workspace setup. The previous silent failure
was caused by forcing `ROS_DOMAIN_ID=42` while the live action nodes were on the
default domain; removing that override restored discovery.

An authenticated WSS test completed through ROS and returned:

* AI answer: `Hello! How can I assist you today?`
* expression: `happy`
* gateway latency: 3,102 ms
* playable binary audio: 115,281 bytes

Android was given an isolated `ros` product flavor. It preserves the existing
production build and forces ROS mode only for that flavor; production remains
`AUTO`. The signed ROS APK was built and installed over the existing package on
the HONOR tablet without uninstalling it. Device screenshot:
`screenshots/ros-enabled-device.png`.

The tablet established an authenticated ROS gateway session and emitted live
`stats`, `camera.subscribe`, `transcribe`, `cancel` and `ping` events in the
gateway log. The app is installed and ready for physical speech testing. No
physical movement path is connected.
