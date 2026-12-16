# LivingSchoolOS multilingual status

Date: 2026-12-12

The Android language selector now exposes only `auto`, English (`en`), Spanish
(`es`), Arabic (`ar`) and German (`de`). Local wake matching was extended for
the four language families while retaining explicit operator enablement and
discarding non-trigger audio.

The authenticated Ubuntu backend was updated and restarted with four-language
normalization and lightweight text language detection. Existing English Pocket
TTS activation, authentication, Cloudflare routing and Piper fallback were
preserved. Backend smoke checks passed after restart: `/health`, `/system/stats`,
`/chat`, `/tts`, `/transcribe`, `/voice`, and the existing vision permission
check.

Voice capability limitation: the production Pocket worker is verified for
English Alba MacKenna casual. The Ubuntu host currently has Arabic Kareem Piper
assets but no Spanish or German voice assets, and no authorized Alba
cross-language clone has been benchmarked. Spanish/German routing is therefore
recognized and preserved through the conversation protocol, but equivalent
voice identity is not claimed. No unrelated voice was silently substituted.

Official Pocket Spanish/German configs were benchmarked in the existing Ubuntu
trial using Pocket's catalog `alba` voice (not the authorized reference clone):
Spanish warm runs produced first audio 151–216 ms, RTF 0.536–0.711 and 2.72–2.88
seconds of audio; German produced first audio 137–153 ms, RTF 0.550–0.552 and
2.00–2.24 seconds of audio. Reference cloning was attempted and failed with
Pocket TTS's explicit `VOICE_CLONING_UNSUPPORTED` error because the gated
multilingual cloning weights were unavailable; the Ubuntu trial environment
reported `hf auth whoami: Not logged in`. These catalog samples are retained in
the trial results but are not promoted to production.

The actual camera-sleep root cause was corrected in Android: empty detections
were updating `lastDetection`, and the 1.5-second stale check reset the absence
timestamp on every cycle. Empty valid detections now advance one monotonic
absence timestamp. Thinking indicators now have a smooth 200–250 ms opacity
fade without phase reset, and sleeping compresses only the existing rounded
rectangles' height with clamped corner radii.

The latest Android debug APK rebuilt and installed on the HONOR tablet; Robot
Mode remained foregrounded. Actual Spanish, Arabic and German speech quality,
voice identity, wake-word recognition, and full microphone/playback tests still
require physical spoken input and are not claimed as passed.
