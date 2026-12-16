# Runtime corrections — 11 December 2026

Changes implemented in MainActivity, CameraFaceTracker, RobotEyesView, AudioEngine and InteractionPolicy. The manifest adds MODIFY_AUDIO_SETTINGS for the communication audio route. Existing renderer geometry, thinking indicators, speaking envelope, expression priorities and backend personality remain in place. No backend, credentials, release configuration or robot movement code was edited.

| Requirement | Implementation | Verification |
| --- | --- | --- |
| Natural searching | Smoothed lateral glances with randomized dwell and restrained vertical motion during confirmed absence | Source compilation; physical appearance pending |
| Ten-second face absence | Monotonic timer; fresh detector samples required; camera failure and stale samples cancel absence evidence; active voice session ends before sleep; detected face wakes | Six boundary/invalid-evidence checks passed; physical camera pending |
| Ten-second silence | Timeout resets on detected speech rather than every audio chunk; ends capture, playback and request; discarded callbacks cannot reopen the session | Compiles; microphone/privacy-indicator timing pending |
| Landscape calibration | Front sensor/display rotation transform, display mirror, saved camera center and independent saved horizontal/vertical eye offsets | Five coordinate checks passed; physical direction and restart persistence pending |
| Playback interruption | Concurrent capture, VOICE_COMMUNICATION source, AEC created on actual capture session and enabled, noise suppression, communication audio route, sustained speech gate, buffered speech onset, playback generation cancellation | Compiles; actual AEC availability, self-echo rejection and human interruption pending |

Voice detection remains a heuristic using energy, noise floor, zero crossings and sustained duration. It is not a semantic speech recognizer. Playback interruption is deliberately disabled when an enabled AEC is unavailable; there is no software AEC fallback. Physical validation must establish whether the HONOR provides effective AEC, including at multiple speaker volumes. Incremental streaming is currently bypassed for microphone turns so the complete buffered utterance is submitted through the existing voice request endpoint.

## Environment verification

- Workspace read/write probe and PowerShell: passed.
- Direct Codex app communication: list_threads returned a request failure; implemented locally.
- Standard Gradle compiler worker: blocked by localhost socket permission denial.
- Successful debug build: scripts/build-debug-local.ps1 uses the existing SDK/JDK and offline dependencies, compiles all Java sources directly with javac, and runs Gradle debug resource and packaging tasks. No release configuration changes.
- APK: app/build/outputs/apk/debug/app-debug.apk
- SHA-256: F29BD7891A27257BFD06DA091652F90E3CCAD07001FB7A5A05B7A32BF2743D6F
- APK signature verification: passed (standard META-INF coverage warnings).
- Host regression checks: 11 passed, tests/InteractionPolicyTest.java.
- ADB device enumeration and install: failed before reaching device discovery. Foreground ADB reports: failed to create fdevent interrupt socketpair: Invalid argument. No tablet install occurred.
- Original four changed Java files preserved under private/runtime-fixes-baseline.

## Remaining physical acceptance

After ADB connectivity is restored, install the debug APK without uninstalling or clearing user data. A signature mismatch must be resolved without automatically uninstalling the currently installed app.

1. Enable camera gaze and confirm side-to-side and vertical tracking. Center the face using Settings, adjust both alignment sliders, and restart to confirm persistence.
2. Leave the camera view for ten seconds. Confirm searching, then sleep, including during an active voice conversation. Return and confirm wake. Disable or interrupt camera capture and confirm it is not interpreted as face absence.
3. Start a voice session, speak, then remain silent. Confirm the session and Android microphone indicator turn off ten seconds after the last detected human speech. Test during server processing and playback too.
4. Inspect the LivingSchoolOS log for Capture AEC enabled=true. Play AI audio without human speech and confirm it does not interrupt itself. Speak over playback and confirm immediate cancellation and preservation of the beginning of the new utterance. Repeat with quiet/loud playback and near/far speech.
5. Confirm existing smile, laugh, wink, thinking indicators, speaking deformation and personality remain satisfactory.

These physical checks have not passed in this session. No release was built or published.
