# Conversation and controls follow-up

Built 11 December 2026. Debug APK SHA-256: 948DEC3F8A67BB521AB89CB42C5798872785599E2B80F75256CDCD5B2C5B4666.

Implemented:
- Slight leftward camera gaze correction (-0.08 normalized X); existing saved calibration retained.
- Distinct capture-complete and playback-complete callbacks. Listening silence starts after playback; server processing/playback no longer consumes the next-turn timeout.
- Separate pill-shaped Start conversation / End conversation controls; vector microphone/mute icon; haptic feedback when the device has a vibration motor.
- Foreground wake mode for hey, hey robot and hey joker, including a question spoken after the wake phrase. Uses the existing private-server transcription endpoint. Wake mode keeps the microphone on, with a visible status and Settings switch; microphone is stopped when the app leaves the foreground or is muted. This is buffered transcription after a speech pause, not a dedicated low-latency wake-word model.
- Smile/laugh/wink/smirk matching on transcribed commands. Speaking state no longer overrides explicit expression events; smirk is asymmetric.
- Prepared backend personality prompt for natural small talk, without unsolicited robot/emotion disclaimers; direct questions about AI identity still get truthful answers.
- Prepared backend live clock in city timezone, current Open-Meteo weather with three-hour freshness validation, and explicit online reference search through Wikipedia. This is not an unrestricted web search/news engine. Source failures produce an honest unavailable response.

Verification:
- All Android Java sources compile; debug resource and APK packaging succeeded.
- APK signature verification passed (standard META-INF coverage warnings).
- 11 existing interaction/coordinate checks and 12 wake/expression checks passed.
- Mocked backend tests passed for Jeddah clock, London timezone, current weather, stale-data rejection, offline source failure, intent routing and online reference lookup.
- Python deployment patch compiles; PowerShell installer parses; Node syntax checks pass.
- Physical behavior, actual weather source reachability from Ubuntu and live model compliance remain unverified.

Installation/deployment are pending. This session cannot reach ADB or SSH because local/network socket access is restricted. From the user's working PowerShell at the project root, run:

```powershell
.\scripts\install-followup.ps1
```

The script installs and launches the debug APK, uploads only the live-data module and a targeted patch, backs up the existing Ubuntu server, preserves live model/service configuration, and restarts living-school-ai.service. A failed restart restores the previous server file. It does not uninstall the app, modify credentials or publish a release. If backend upload fails, the tablet update can still have succeeded; personality and live data will remain inactive until backend deployment completes.

Physical checks after deployment:
1. Face centered: confirm the small left adjustment.
2. Say hey robot, then ask a question; wait for the reply and ask a second and third question.
3. Say smile, smirk, laugh and wink; verify the requested expression survives the start of speech.
4. Ask how are you, current time in Jeddah and weather in Jeddah. Check the supplied weather update time.
5. Toggle wake mode off and wait ten seconds after a reply: confirm microphone privacy indicator turns off. With wake mode on, confirm the visible wake-listening indicator instead.
6. Confirm interruption still works without the robot interrupting itself.

No release was published.
