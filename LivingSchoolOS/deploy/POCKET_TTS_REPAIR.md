# Pocket TTS inference-mode repair

Date: 2026-12-12

Pocket TTS 4.0.1 starts internal generation and decoder threads. `torch.inference_mode()` is thread-local, so an outer caller context did not protect those upstream-created threads while they updated the attention KV cache.

The integration repair:

- keeps model loading, voice preparation, warmup, and generator consumption under inference mode;
- wraps the instance decoder and autoregressive worker entry points in inference mode without editing installed upstream packages;
- recursively clones the prepared voice state into ordinary reusable tensors before generation;
- materializes audio arrays while still inside inference mode;
- applies the same protection to `deploy/run_pocket_trial.py` and `backend/pocket_worker.py`.

The existing trial `pocket-20261212-092917-9a2d9d` was resumed with cached weights and dependencies. It completed all six benchmark cases. Short #0 first audio was 0.064 s, generation 0.582 s, RTF 0.235, peak RSS 714.1 MiB. Medium cases had first audio 0.072–0.082 s and RTF 0.227–0.248. Long cases had first audio 0.076–0.084 s and RTF 0.224–0.225, with peak RSS 819.2–826.8 MiB.

The patched worker passed a loopback `/health` smoke test using the existing trial assets. No credentials, live voice selection, Piper fallback, backend service, or performance gates were changed.

The integration manifest was updated with the repaired worker SHA-256:
`4e9190f68b38fd1305ee1c803b1c1f4fd2d37de19c5d82f0f59781a160204509`.
The other payload hashes remained unchanged and passed both local ReviewOnly
and remote `sha256sum -c payload.sha256` checks. All 12 Pocket trial/integration
unit tests passed.

The existing activation job was found failed because its uploaded integration
payload still contained the old worker. The repaired worker, manifest and
checksum file were uploaded to that same integration directory and the same
activation job was retried. Production activation completed successfully.
Authenticated WSS passed; streaming returned first audio and acknowledged
cancellation with no audio after acknowledgement; automatic fallback produced
real Piper audio. Pocket backend sentence latency was 0.825 s and 1.218 s for
the two canaries. WAV evidence was collected under
`performance/ubuntu-pocket/pocket-20261212-092917-9a2d9d/integration/results/`.
