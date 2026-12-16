# Isolated Pocket TTS trial

This trial does not deploy a voice to LivingSchoolOS. It writes only a new
`~/living-school-ai/pocket-trials/pocket-*` directory and its uniquely named
`~/.config/systemd/user/livingschool-pocket-*.service` unit. The live backend,
Piper, credentials, Cloudflare, Android, and existing Commentator units are untouched.

Ubuntu-only Python 3.12 environment; pinned Pocket TTS 4.0.1 and CPU-only PyTorch
2.8.0. No Windows inference, GPU packages, paid API, or automatic license acceptance.
The 18M English configuration must exist in the pinned package; missing configuration
fails explicitly rather than silently selecting a different model.

Before inference, official HF model cards and code license are archived. Each HF
asset is resolved to a commit and SHA256, and configuration paths are rewritten to
local files. Unknown licenses and gated downloads fail closed. Code MIT; model
licenses checked individually; Alba MacKenna casual reference CC BY 4.0, with
attribution in report. Existing authenticated HF access may be used by upstream
libraries; no token is requested, created, changed or printed by this script.

Six warm cases total: short, medium, long, two repeats each; model and voice state
remain resident within a benchmark session. Native PCM first-chunk latency,
generation time, output duration, real-time factor, process CPU time and peak RSS
are recorded with actual Ubuntu WAVs. Preparation/load timing is separate.
Cancellation checks the native generator, not Android playback or the full backend.
No claim of naturalness is made without listening.

The detached systemd job survives client disconnects. Pause stops only its cgroup
and releases RAM; Resume reloads the model and uses case checkpoints. Completed
cases are retained, interrupted cases repeat. No synthetic SIGSTOP timings are
included. Case budget is 120 CPU seconds, unit limit 2 cores and 4 GiB; installation
network operations can be observed in the log. No global timeout kills a paused job.

Local checks are syntax, checksum, PowerShell parse and benchmark checkpoint/path
tests. Real inference cannot be claimed until Ubuntu produces results and samples.
