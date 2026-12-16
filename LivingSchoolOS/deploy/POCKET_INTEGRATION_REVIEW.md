# Pocket TTS guarded backend integration

Activation waits for the specified trial to complete, then requires six genuine
CPU benchmark cases, first native PCM chunk <=2 seconds, RTF <=1 and peak RSS
<=3500 MiB. Asset and WAV SHA256 checks must pass. It starts a private loopback
worker with the trial's CPU-only environment, local verified model and cached voice.

Warm model/voice state is reused across requests. The existing broker's sentence
queue, cancellation and automatic Piper fallback are retained. Native sub-sentence
PCM streaming is measured in the trial, but production transport sends complete
sentence WAVs. Actual whole-sentence canary requests must each finish within five
seconds. Android playback/eye animations remain on the existing binary WAV path.

The worker reuses the previously tested process-isolated transport. Cancellation
terminates active inference and the model reloads on the next health check; normal
requests do not reload it. The legacy `voice: The Commentator` request field is
accepted for wire compatibility only: actual voice is **Alba MacKenna casual**,
not The Commentator. Its attribution is in trial results; custom voice selection
will require an appropriate reference recording and another quality check.

The backend's server.js, gateway.js, speech-broker.js, existing settings and credentials
are not edited. A uniquely named worker unit is installed and a separate
`95-livingschool-pocket.conf` drop-in overrides only the existing TTS URL, enable flag
and five-second budget. The existing 90-Commentator drop-in stays available for
rollback. No change to Cloudflare, certificates, endpoints, authentication or Android.

Before and after switch: authenticated backend health and public WSS session.
Canary cancellation is checked before switch. Real backend audio, forced Piper
fallback and gateway streaming/cancellation are checked after switch. Failure
restores prior TTS configuration and health before stopping the new worker.
Successful worker unit is enabled for persistent user-service startup; existing
Linger=yes must already be enabled. No account configuration is changed.

Activation itself is a detached Ubuntu systemd job. ReviewOnly verifies local
payload checksums; it does not run inference or claim deployment. A rollback
command removes only its own 95 drop-in, restarts/verifies the existing backend,
and stops/disables its own worker. A different Pocket deployment is never overwritten.
