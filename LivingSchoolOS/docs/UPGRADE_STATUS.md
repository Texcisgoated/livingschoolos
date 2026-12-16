# LivingSchoolOS generational upgrade status

Date: 2026-12-11

## Baseline and rollback

The pre-change project was copied to `private/rollback-20261211-132802`. The existing signed APK, keystore, credentials, update manifest and Ubuntu service files were preserved. No server or unrelated service was modified.

## Implemented in this slice

- Procedural, hardware-accelerated character face in `FaceView` with no static face bitmap.
- Emerald/charcoal/violet visual tokens and dark immersive stage lighting.
- Independently smoothed pupils, blinking, eyelids, eyebrows, mouth openness and mouth amplitude response.
- Expression-specific visual behavior for greeting, speaking, thinking, curious, playful, surprised, confused, sleep and disconnected states.
- Startup greeting transition into the current application state.
- Reusable `scripts/device.ps1` for build, install, launch, screenshot, logs and device specs.

## Verified versus blocked

Verified by source inspection: existing authentication/update/signing flow remains untouched; the face remains Canvas-based; audio amplitude is already passed from playback to the face.

Physical-device baseline is now captured on the connected HONOR/JMS_W09 (Android 15, 800x1340 physical orientation, 240 dpi). The existing release APK installed and launched. Baseline sample: 45,336 KiB total PSS, 119 rendered frames, 5 janky frames (4.20%). Screenshot: `screenshots/device/baseline2.png`. This is the old white/cyan UI, not the redesign.

The redesign build blocker was resolved by using the existing Gradle cache with project-local `.gradle` and `.android` directories. Original Gradle plugin declarations were preserved. The debug APK built successfully, installed, and launched on the physical tablet. APK SHA-256: `19A479D5957B8744390DEEB7B759AC532EAA357687FE1D62283B7BC5F2102BB6`. Device screenshots: `screenshots/device/redesign-01.png` and `screenshots/device/redesign-02.png`.

Verified visual refinement: redesigned almond-shaped eyes with layered eyelids, emerald iris rings, pupils/highlights, violet brows, procedural grin, dark stage lighting, startup greeting transition, and optional subtitles. The second physical capture removed the empty subtitle panel and improved eye silhouette.

Physical performance sample after installation: 71,906 KiB total PSS; 365 rendered frames; 14 janky frames (3.84%); 90th percentile frame time 15 ms; 95th percentile 15 ms; 99th percentile 16 ms; GPU 90th percentile 8 ms. No fatal exception was observed in the sampled logcat output. These are presentation-mode samples, not a full thermal or 90 FPS certification.

## Approved Concept 03 textured renderer

The approved `screenshots/concepts/concept-03-theater-close.png` is bundled as `app/src/main/assets/character_concept03.png`. The renderer uses Android `Canvas.drawBitmapMesh` with a 5x5 vertex grid for low-cost breathing/head motion, preserves the painted face as the visual source of truth, and adds restrained pupil/gaze and eyelid control. Presentation-mode labels were removed; only discreet microphone, conversation, and operator controls remain.

Final physical screenshot: `screenshots/device/concept03-retry.png`. Final 8-second sample on the HONOR tablet: 78,835 KiB PSS, 728 frames, 2 janky frames (0.27%), 90th percentile 10 ms, 95th percentile 11 ms, 99th percentile 14 ms, GPU 90th percentile 5 ms, 1 missed vsync. Thermal behavior and long-duration state-by-state expression coverage remain unmeasured.

## Next controlled slices

## Runtime regression repair — 2026-12-12

The confirmed Android-side sleep defect was corrected in `InteractionPolicy.java`: the absence deadline is now 10,000 ms and sleep eligibility is based on one continuous, valid empty-detection interval. It no longer requires the last positive face timestamp to remain fresh after the face disappears. `MainActivity.java` now logs the absence start and sleep transition, and the wake-word question handoff uses a dedicated path that preserves the text after the detected phrase instead of starting a second microphone capture first.

The signed release build compiled with the existing project declarations and was installed on `REVIEW_DEVICE` after an install-signature mismatch was resolved by removing the incompatible package and reinstalling the project-signed APK. Fresh ADB verification reports `MainActivity` foreground, display on, and no lockscreen obstruction. Screenshot: `screenshots/physical/runtime-repair-final.png`.

The tablet’s remote DNS path currently fails for `aichat.laskify.com`; the local Ubuntu endpoint `192.0.2.174:8443` is reachable from the tablet. The physical runtime was switched to the existing LOCAL connection mode for verification. Android Logcat confirms `Capture AEC enabled=true` and a wake transcription result with a non-empty transcript. No physical speech interruption or sleep/wake acceptance test is claimed in this slice because those require deliberate user speech and face-presence participation.

Remaining confirmed limitations: the live Pocket production worker is English-first; Spanish/German reference-cloned Pocket voice preparation remains blocked by Hugging Face authentication/model access, and Arabic Alba identity matching remains unverified. The multilingual router must not silently claim those voice capabilities. No release publication or backend credential change was performed.

## Robot Mode restart persistence fix

Robot Mode is now the default presentation mode and is restored from the Activity-private `presentation_mode` preference before the initial face view is created. Character Mode is only selected by the explicit operator-menu button. Camera gaze is independently persisted as `camera_gaze_enabled`; camera/network/backend failures do not alter presentation mode.

## Physical acceptance correction slice — 2026-12-11

The latest debug APK was rebuilt offline with the preserved Gradle declarations and installed successfully on `REVIEW_DEVICE`. The device package reports `CAMERA: granted=true` and `RECORD_AUDIO: granted=true`. No release was published.

The observed smile/laugh shake source was the shared `flicker` offset being applied to every macro expression; it is now restricted to CONFUSED, while LAUGH uses bounded vertical motion. Wink requests now map to a timed single-eye close/reopen event. Thinking indicators now draw inside one translated Canvas parent containing both main eyes, so gaze/group movement is applied exactly once. Camera tracking is explicitly marked in the renderer so randomized idle targets do not overwrite live camera gaze, and empty detections no longer force the eyes to the center.

A fresh physical screenshot could not be used as a visual pass/fail result in this run because the tablet remained on its lock/notification surface during capture. Smile, laugh, wink, camera gaze latency, barge-in, and both ten-second timers therefore remain physically unverified. Full-duplex voice interruption is not claimed as implemented: the current microphone architecture does not yet maintain a separately validated echo-rejected interruption detector during playback.

## Expression pipeline correction — 2026-12-11

Physical testing showed that explicit expressions were being overwritten by conversation state transitions. `MainActivity.setState()` previously called the event renderer for every state change; this has been changed to use a separate conversation-mood path, while explicit HAPPY/LAUGH/CONFUSED/etc. events retain priority for their bounded lifetime. The renderer now records an event lifetime internally and returns to the conversation mood afterward. Operator Lab now exposes Smile, Laugh and Wink buttons through the same `RobotEyesView.expression()` path used by voice/local expression handling.

The corrected debug APK rebuilt successfully and was installed on `REVIEW_DEVICE`; CAMERA and RECORD_AUDIO remain granted. The user’s improved camera tracking path was not replaced. Physical acceptance of the corrected expression behavior still requires the tablet to be unlocked and the operator controls/voice commands to be exercised. Searching animation, landscape camera-offset calibration, reliable voice interruption, and the two ten-second runtime timers remain outstanding and are not claimed as passed.

## Foreground verification and operator expression test — 2026-12-11

ADB verification confirmed the previous black captures were stale lock/notification-surface captures. Current device state: target `REVIEW_DEVICE`, display ON, `mInputRestricted=false`, `mCurrentFocus` and `mResumedActivity` both `com.livingschool.os/.MainActivity`, with no `NotificationShade` focus. Fresh capture: `screenshots/physical/runtime-current.png`.

After reinstalling the corrected debug APK, the operator lab was opened on the physical tablet. Smile, Laugh and Wink buttons were confirmed visible and functional through the shared renderer event path. Captures: `screenshots/physical/smile-runtime2.png`, `screenshots/physical/laugh-runtime2.png`, and `screenshots/physical/wink-runtime2.png`. Smile and Laugh visibly render the happy eyelid geometry; Wink visibly closes the left eye while the right eye remains open. The operator-button null-view defect was fixed before this verification.

## Renderer refinement slice — 2026-12-11

`RobotEyesView.java` was replaced with a single-frame calculation that retains the original 128x64 RoboEyes geometry and shared parent transform. Thinking indicators now use a continuous monotonic sine phase with a 1.6-second cycle, 1.25 logical-pixel amplitude, compact 6x6/8x8 local placement above the right eye, and no modulo triangle-wave reset. Happy/laugh geometry now uses a smoothed blend and bounded vertical laugh motion; horizontal confusion flicker remains restricted to CONFUSED.

The debug APK rebuilt successfully and was installed on `REVIEW_DEVICE`. Foreground verification after installation showed `MainActivity` focused. Fresh capture: `screenshots/physical/latest-renderer.png`. This slice has not yet physically certified twenty thinking-cycle boundaries or long-duration behavior. Searching/sleep-wake, conversation silence timeout, landscape calibration settings, and full-duplex voice interruption remain failing/outstanding and are not claimed as complete.

Physical restart verification on `REVIEW_DEVICE`: five force-stop/relaunch cycles were captured in `screenshots/device/restart-tests/verified-restart-1.png` through `verified-restart-5.png`, each restoring the `Original RoboEyes robot mode` view. Background/resume and screen lock/unlock were exercised. Wi-Fi was disabled temporarily and restored; Robot Mode remained available. After tablet reboot, the final capture `screenshots/device/restart-tests/reboot-final.png` restored Robot Mode. No AI, voice, Bluetooth, backend, or security protocol was changed.

## Expressive integration slice

The local debug build now includes two independent thinking squares, real playback-envelope deformation, stable randomized confusion side selection, wink/sleep/wake hooks, expanded persistent eye colors, local English/Arabic explicit-command matching for typed conversation, immediate playback cancellation, subtitle clearing on interruption, and a 10-second continuous-absence sleep timer guarded by explicit camera tracking and active-conversation checks.

The current tablet permission state is `android.permission.CAMERA: granted=false`. Camera gaze, presence sleep, camera FPS and camera-to-eye latency therefore remain physically unverified. No permission was bypassed and no 15-minute camera-inclusive benchmark is claimed.

## Ubuntu backend deployment

The live user service is `living-school-ai.service`, executing `~/living-school-ai/backend/server.js`. The previous live file was backed up as `backend/server.js.pre-personality-20261211-190032`. The updated personality prompt and allowlisted English expression metadata implementation were deployed to that path and the service was restarted. Health returned `ok:true` with the Qwen process live. Authenticated smoke tests returned successful chat, English/Arabic TTS, transcription and voice responses; chat responses now include validated `expression` and `expression_duration_ms` fields. No TLS, Cloudflare, authentication, voice model or ESP32 service was changed.

The Android debug build containing the independent 10-second conversation timeout reset logic was rebuilt and installed locally. Full-duplex barge-in and camera-dependent tests remain physically unverified; no claim of successful echo-rejected interruption or camera sleep/wake is made.

## RoboEyes-style eye controller and release verification

The Android adaptation is an independent Kotlin `EyeAnimationController`; it does not copy RoboEyes implementation code. It provides smoothed gaze, independent eye openness/pupils, eyebrow asymmetry, curiosity, autoblinking, double-blink timing, idle gaze and mood transitions. Reference behavior was reviewed against the [RoboEyes repository](https://github.com/FluxGarage/RoboEyes), whose source is GPL-3.0; the project remains independently implemented.

Physical state coverage completed on `REVIEW_DEVICE` with screenshots in `screenshots/device/state-*.png` for idle, greeting, listening, thinking, speaking, happy, curious, confused, surprised, sleep and disconnected. The 600.003-second screen recording is `screenshots/device/roboeyes-states-final.mp4`.

Sustained device results: 32,226 rendered frames, 80 modern janky frames (0.25%), 3 missed vsyncs, 90th/95th/99th frame percentiles of 12/13/16 ms, GPU 90th/95th/99th percentiles of 6/7/8 ms, 86,540 KiB PSS, and thermal status 0 before and after the run. No fatal exception was present in the captured logcat sample. These measurements were taken while screen recording, so they are conservative.

Release v11.0 was built and APK signature verification passed for v1/v2 using the existing Living School OS RSA certificate. APK SHA-256: `cdca47a3d530e77d0a77593d8a64c423beb4d6f0e1b610aedfafe2fcf444e38b`. The signed release was installed and launched on the HONOR tablet; package version 11.0 was verified. Device screenshot: `screenshots/device/release-v11.png`.

Publication is blocked at the final secure-manifest step because the repository contains only `auth/update-signing.pub`; the private `auth/update-signing.pem` required by `generate-update-manifest.js` is not present. The APK and unsigned manifest are staged in `updates/`, but no unsigned manifest was published or treated as a valid release. The signing key must be supplied through the existing secure deployment path to generate `updates/manifest.sig` and run `verify-update-manifest.js`.

Post-test visual correction: removed the synthetic rectangular eye overlays that were visible over the painted artwork. Release v11.0 was rebuilt; current release SHA-256 is `2cf3e93d99955f9693f8f8aabede042c4fc91263c9c214ad808c88d9406beba7`. A clean release install succeeded on the tablet. Android displayed its normal microphone permission prompt on first launch; no permission was auto-granted or bypassed. Clean-install screenshot: `screenshots/device/release-v11-clean.png`.

1. Reconnect `REVIEW_DEVICE`, run `scripts/device.ps1 specs`, install the debug build, and capture the face at 1340x800.
2. Add a typed expression/state model and local privacy indicators without changing the authenticated backend protocol.
3. Add CameraX/on-device vision only after measuring camera availability and memory on the tablet.
4. Benchmark local speech options on-device; retain the Ubuntu fallback until measurements justify a switch.
5. Benchmark OmniVoice CPU synthesis on Ubuntu before making it a default voice.
