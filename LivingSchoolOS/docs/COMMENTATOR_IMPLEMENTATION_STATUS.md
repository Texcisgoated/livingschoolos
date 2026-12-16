## Latest update: live snapshot reviewed

The captured live backend has now been inspected. Its endpoint handlers, TLS/listener settings, model/transcription configuration and authentication/session logic were compared against the staged source. A checksum-guarded deployment package is prepared at `scripts/deploy-commentator.ps1`; see `deploy/VOICE_DEPLOYMENT_REVIEW.md` for the review and exact source diff.

The snapshot confirms the i7-4600U, two physical cores, Python 3.14.4, an active AI backend, inactive experimental OmniVoice service and Linger=yes. The runner uses an isolated compatible Python 3.12 CPU environment. The INT8 loader is now original integration code; the community executable runner is not downloaded or executed.

Seven deployment/rollback validation tests, six worker protocol tests and mocked broker/gateway/live-data tests pass. Ubuntu SSH is still blocked from this executor. Model installation, actual CPU benchmarks and playable Ubuntu samples remain pending execution of the reviewed script from the user's normal PowerShell. No successful Ubuntu deployment is claimed.
# VoiceStudio Commentator implementation status — 11 December 2026

## Verified provenance and licenses

The official gallery identifies `feat_17_the_commentator` as an English instruction preset: male, middle-aged, high pitch, British accent. There is no separate voice-specific model or reference recording in this preset entry. `backend/voices/the-commentator.json` records the retrieved metadata. The previous worker's instruction string matches it; earlier commentary suggesting that descriptor alone proved it was the wrong preset was incorrect.

- Preset manifest declares OpenRAIL-M. The manifest does not include a complete preset-specific license text; that part of the license verification remains incomplete.
- VoiceStudio application code: AGPL-3.0-only. The underlying OmniVoice package is separately Apache-2.0. The implementation here uses the upstream inference package and gallery preset rather than copying the VoiceStudio UI/backend.
- OmniVoice pretrained weights: the model card declares CC-BY-NC. Do not infer commercial permission from the Python package license.
- The audio tokenizer also carries Boson Higgs Audio 2 and incorporated Meta Llama 3 community terms, with separate notices and distribution/use conditions. Exact downloaded revisions and their license files still need to be archived on Ubuntu. No complete legal clearance is asserted here.

Primary evidence:
- https://github.com/VoiceStudio-Labs/voicestudio-gallery/blob/main/manifest.json
- https://github.com/debpalash/VoiceStudio/blob/main/LICENSE-NOTICE.md
- https://huggingface.co/k2-fsa/OmniVoice/raw/main/README.md
- https://huggingface.co/k2-fsa/OmniVoice/blob/main/audio_tokenizer/LICENSE

## Implemented and tested locally

- `backend/commentator_worker.py`: CPU-only persistent model subprocess, two-thread configuration, English preset validation, bounded inference deadline, cancellation, single active generation, WAV and sentence NDJSON endpoints. Model stays resident between successful requests. A cancellation/deadline can terminate it to stop CPU work; the next use reloads it.
- `speech-broker.js`: sentence delivery, bounded five-second-class primary-engine budget, automatic Piper fallback, cooldown after failure, and cancellation without falling back into unwanted speech.
- Server/gateway source integration: clients opt into sentence audio; legacy clients keep single-WAV behavior. In-flight requests stay registered for cancellation and are cleaned up afterward. Authentication and Cloudflare configuration are unchanged in the staged source.
- Android source: queued sentence playback keeps the existing envelope-driven eye animation and interruption path. Cancellation drops queued speech. Only a debug APK has been built; no release was published.
- Camera/UI source: Joker label; prior 400 ms wake endpointing change reverted; raw speech no longer triggers smiling. A detected face entering the frame triggers smiling. Preview heartbeats preserve a confirmed absence while the camera is still delivering frames, preventing the absence timer from constantly resetting. Camera failure is still distinct from absence.
- Clock handler: time-only answers by default, explicit 12/24-hour format handling, and context-aware format corrections. Unknown-answer fallback can use the existing Wikipedia reference lookup. This is online reference retrieval, not an unrestricted general web/news search service.

Local tests pass:
- 17 interaction/search/sleep/coordinate checks.
- 12 wake/expression command checks.
- Six worker protocol/validation tests using a fake inference engine (not real synthesized speech).
- Mocked broker tests: sentence order, success, fallback, timeout and cancellation.
- Mocked gateway tests: authentication, legacy audio, over eight sequential requests, segment metadata and active cancellation.
- Clock/weather/online-reference mocked tests, including a follow-up change from 24-hour to 12-hour time.
- Node/Python syntax checks and Android debug compilation/packaging.

Sentence streaming currently starts after answer text is available, then delivers one synthesized sentence before remaining sentences finish synthesis. It does not stream LLM tokens or claim native sub-sentence OmniVoice streaming.

## CPU optimization candidates

| Candidate | Implementation status | Hardware evidence |
| --- | --- | --- |
| PyTorch FP32, 1/2 threads, 8/16 steps | Prepared persistent worker and benchmark runner | Not run on the user's i7-4600U |
| ONNX Runtime INT8 backbone with FP32 codec | Prepared adapter to the model author's `load(model_dir, threads)` API and checksum-verifying asset downloader | Not installed or benchmarked here |
| OpenVINO W8A8 | Investigated upstream experiments; not integrated | Published results use an i7-14700, not this server |

Candidate sources:
- https://huggingface.co/gaber/OmniVoice-ONNX-CPU-INT8
- https://huggingface.co/gaber/OmniVoice-ONNX-CPU-INT8/blob/main/use_onnx.py
- https://github.com/k2-fsa/OmniVoice/issues/152

The community ONNX adapter's separate code-license provenance still needs confirmation before treating it as an approved deployment dependency. Quantization is not selected as the default without audible and measured validation.

## Actual Ubuntu benchmark report

| Response | Generation latency | First audio | Peak RAM | CPU | RTF |
| --- | --- | --- | --- | --- | --- |
| Short | Not measured | Not measured | Not measured | Not measured | Not measured |
| Medium | Not measured | Not measured | Not measured | Not measured | Not measured |
| Long | Not measured | Not measured | Not measured | Not measured | Not measured |

`backend/benchmark_commentator.py` implements these measurements and records hardware, engine, steps, threads, cold model load and warm repeated runs. RTF is generation seconds divided by output audio seconds. CPU percentage uses one core as 100%; two fully used cores can read 200%. It refuses inference on Windows. No borrowed model-card results are presented as this server's performance.

## Outstanding blocker and next concrete action

SSH from this execution session fails with permission denied before authentication, and outbound host downloads also fail. The user confirms SSH works from their own PowerShell. Therefore Ubuntu installation, model downloads, service enablement, actual audio quality and CPU measurements have not happened in this task.

Run the read-only `scripts/capture-ubuntu-voice.ps1` from the working terminal. It copies live server.js/gateway.js and basic hardware/service state to `private/live-voice-snapshot`, excluding tokens, service environment secrets and credentials. Those current files are required to prepare a safe deployment patch that preserves live configuration.

`deploy/prepare-commentator.sh` and the user systemd unit are staged but not executed/installed. The unit alone does not establish boot-before-login behavior; user-manager lingering status must be checked. No persistent service startup is claimed as configured yet.
