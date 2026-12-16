# Attention behavior update — 11 December 2026

Robot-stage standby label is now Hey Joker. Confirmed face absence holds the last gaze for one second, then enables searching. Five seconds of both confirmed face absence and no detected speech activity enables sleep eyes. Pending transcription, AI processing and playback defer presence sleep. Camera failure/stale detections do not count as confirmed absence.

Local speech-energy detection wakes and smiles immediately, without waiting for server transcription. Transcription submission also refreshes attention. The single tablet microphone provides no directional localization: voice wakes and centers the eyes, while camera coordinates supply face lock. The existing wake-listening switch and microphone privacy behavior are retained.

Wake-listening endpointing pause is reduced from 700 ms to 400 ms; ordinary conversation captures keep the 700 ms pause. Hey Joker/Hey robot recognition still uses server transcription and is not equivalent to a dedicated on-device wake-word model. Google documents on-device standby activation at https://support.google.com/assistant/answer/11091714 .

Host verification: 17 absence/search/speech-activity/coordinate checks pass. All Android sources compile and debug APK packaging succeeds. Physical timing, wake accuracy and camera lock remain to be checked on the HONOR tablet. No backend update or release publication is required for this change.
