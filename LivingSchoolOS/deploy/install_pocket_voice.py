#!/usr/bin/env python3
"""Guarded activation of a measured Pocket trial; backend source stays untouched."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import socket
import signal
import subprocess
import time
import urllib.error
import urllib.request
import wave


def command(*args):
    subprocess.run(list(map(str, args)), check=True)


def system(*args):
    command('systemctl', '--user', *args)


def wav_valid(data):
    with wave.open(io.BytesIO(data)) as audio:
        if audio.getnframes() < 1 or audio.getnchannels() != 1:
            raise RuntimeError('Invalid real audio sample')


def json_save(path, data):
    temporary = path.with_suffix('.tmp')
    temporary.write_text(json.dumps(data, indent=2))
    temporary.replace(path)


def verify_trial(trial):
    status = json.loads((trial / 'results/status.json').read_text())
    if status['status'] != 'completed':
        raise RuntimeError('Benchmark is not completed. Check trial Status first.')
    report = json.loads((trial / 'results/benchmark.json').read_text())
    rows = report['records']
    expected = {(name, repeat) for name in ('short', 'medium', 'long') for repeat in range(2)}
    passed = {(row['length'], row['repeat']) for row in rows if row.get('ok')}
    if passed != expected or report['device'] != 'cpu':
        raise RuntimeError('Missing real successful CPU benchmark cases')
    if any(row['time_to_first_audio_s'] > 2 or row['real_time_factor'] > 1
           or row['peak_rss_mib'] > 3500 for row in rows if row.get('ok')):
        raise RuntimeError('Pocket trial failed the 2-second first-chunk, realtime or RAM gate. Piper stays active.')
    assets = json.loads((trial / 'assets.json').read_text())
    for entry in assets['files']:
        path = Path(entry['path']).resolve()
        if not path.is_relative_to(trial.resolve()):
            raise RuntimeError('Asset path outside isolated trial')
        if hashlib.sha256(path.read_bytes()).hexdigest() != entry['sha256']:
            raise RuntimeError('Trial asset checksum mismatch')
    for row in rows:
        if row.get('ok'):
            sample = (trial / 'results' / row['sample']).resolve()
            if not sample.is_relative_to((trial / 'results').resolve()):
                raise RuntimeError('Sample outside results')
            if hashlib.sha256(sample.read_bytes()).hexdigest() != row['sha256']:
                raise RuntimeError('Benchmark sample checksum mismatch')
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--trial', required=True)
    parser.add_argument('--rollback', action='store_true')
    args = parser.parse_args()
    if __import__('sys').platform != 'linux':
        raise SystemExit('Run on Ubuntu only')
    import fcntl
    os.umask(0o077)
    root = Path.home() / 'living-school-ai'
    if not re.fullmatch(r'pocket-[a-z0-9-]{6,60}', args.trial):
        raise RuntimeError('Invalid trial identifier')
    trial = (root / 'pocket-trials' / args.trial).resolve()
    if trial.parent != (root / 'pocket-trials').resolve():
        raise RuntimeError('Invalid isolated trial path')
    staging = Path(__file__).resolve().parent
    results = staging / 'results'
    results.mkdir(exist_ok=True)
    if not args.rollback:
        print('Waiting for this isolated Ubuntu trial to finish; Piper stays active.', flush=True)
        until = time.monotonic() + 3600
        while time.monotonic() < until:
            status_path = trial / 'results/status.json'
            status = json.loads(status_path.read_text()) if status_path.exists() else {}
            if status.get('status') == 'completed':
                break
            if status.get('status') in ('failed', 'paused'):
                raise RuntimeError('Trial is ' + status['status'] + '; inspect its output before activation')
            time.sleep(10)
        else:
            raise RuntimeError('Trial not completed within one hour; no live changes made')
    state_path = staging / 'activation.json'
    unit = 'living-school-' + args.trial + '.service'
    dropin = Path.home() / '.config/systemd/user/living-school-ai.service.d/95-livingschool-pocket.conf'
    lock = (root / '.voice-upgrade.lock').open('a')
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    manifest = json.loads((staging / 'pocket-integration-manifest.json').read_text())
    for name, expected in manifest['files'].items():
        if hashlib.sha256((staging / name).read_bytes()).hexdigest() != expected:
            raise RuntimeError('Integration payload checksum mismatch: ' + name)

    def request(path, body=None, port=8765, raw=False):
        headers = {'Content-Type': 'application/json'}
        if port == 8765:
            headers['Authorization'] = 'Bearer ' + (root / 'auth.token').read_text().strip()
        data = json.dumps(body).encode() if body is not None else None
        with urllib.request.urlopen(urllib.request.Request(f'http://127.0.0.1:{port}{path}',
                                     data=data, headers=headers), timeout=8) as response:
            output = response.read()
        return output if raw else json.loads(output)

    def health():
        for _ in range(60):
            try:
                if request('/health').get('ok'):
                    return
            except Exception:
                pass
            time.sleep(1)
        raise RuntimeError('Backend health did not recover')

    def restore():
        if dropin.exists():
            text = dropin.read_text()
            if '# ' + args.trial not in text:
                raise RuntimeError('Refusing to overwrite another Pocket deployment')
            dropin.unlink()
        system('daemon-reload')
        system('restart', 'living-school-ai.service')
        health()
        subprocess.run(['systemctl', '--user', 'disable', '--now', unit], check=False)

    if args.rollback:
        state = json.loads(state_path.read_text())
        restore()
        state['status'] = 'rolled_back'
        json_save(state_path, state)
        print('Previous voice configuration restored and backend health passed.', flush=True)
        return
    if state_path.exists() or dropin.exists():
        raise RuntimeError('Existing Pocket activation found; inspect or roll it back before another activation')
    verify_trial(trial)
    baseline = request('/health')
    if not baseline.get('ok'):
        raise RuntimeError('Existing backend unhealthy; no changes made')
    # Reuse the deployed, verified public-session and fallback checks.
    previous = json.loads((root / 'voice-upgrade-current.json').read_text())
    previous_dir = (root / 'voice-upgrades' / previous['run_id']).resolve()
    if previous_dir.parent != (root / 'voice-upgrades').resolve():
        raise RuntimeError('Invalid previous deployment pointer')
    checks = previous_dir / 'deploy'
    command('node', checks / 'check_voice_session.js', root, 'wss://aichat.laskify.com/session')
    linger = subprocess.check_output(['loginctl', 'show-user', str(os.getuid()), '-p', 'Linger'], text=True).strip()
    if linger != 'Linger=yes':
        raise RuntimeError('User service persistence is not enabled; no changes made')
    for port in range(3911, 3921):
        with socket.socket() as probe:
            try:
                probe.bind(('127.0.0.1', port))
                break
            except OSError:
                continue
    else:
        raise RuntimeError('No free private Pocket worker port')
    unit_path = Path.home() / '.config/systemd/user' / unit
    if unit_path.exists():
        raise RuntimeError('Worker unit already exists')
    state = {'status': 'canary', 'trial': args.trial, 'unit': unit, 'port': port,
             'voice': 'Alba MacKenna casual', 'modified_live': False}
    json_save(state_path, state)
    def interrupted(signum, frame):
        raise KeyboardInterrupt('Activation interrupted; restoring previous voice')
    signal.signal(signal.SIGTERM, interrupted)
    signal.signal(signal.SIGHUP, interrupted)
    unit_path.write_text(f'''[Unit]
Description=LivingSchoolOS warm Pocket TTS English CPU worker
[Service]
WorkingDirectory={staging}
ExecStart={trial}/venv/bin/python {staging}/pocket_worker.py
Environment=POCKET_TRIAL_ROOT={trial}
Environment=POCKET_PORT={port}
Environment=CUDA_VISIBLE_DEVICES=
Environment=HF_HOME={trial}/hf-cache
Environment=HF_HUB_OFFLINE=1
Environment=TRANSFORMERS_OFFLINE=1
UMask=0077
Nice=10
CPUQuota=200%
MemoryMax=4G
Restart=on-failure
RestartSec=5
KillMode=control-group
[Install]
WantedBy=default.target
''')
    try:
        system('daemon-reload')
        system('start', unit)
        for _ in range(180):
            try:
                if request('/health', port=port).get('ready'):
                    break
            except Exception:
                pass
            time.sleep(1)
        else:
            raise RuntimeError('Pocket model did not become warm and ready')
        # The existing gateway plays complete sentence WAVs. Verify that actual
        # path, not only the benchmark's faster native first PCM chunk.
        timings = []
        for index, text in enumerate(("I'm doing great, thanks!", 'The robot listens and answers in a clear voice.')):
            started = time.perf_counter()
            audio = request('/v1/audio/speech', {'input': text, 'id': 'canary-' + str(index)}, port=port, raw=True)
            elapsed = time.perf_counter() - started
            wav_valid(audio)
            (results / ('canary-' + str(index) + '.wav')).write_bytes(audio)
            timings.append(elapsed)
            if elapsed > 5:
                raise RuntimeError('Whole-sentence playback latency exceeds five seconds; Piper stays active')
        state['actual_sentence_latency_s'] = timings
        # Test hard cancellation before exposing this worker through the backend.
        import concurrent.futures
        with concurrent.futures.ThreadPoolExecutor() as pool:
            future = pool.submit(request, '/v1/audio/speech',
                                 {'input': 'This is a long cancellation test. ' * 30, 'id': 'cancel-canary'}, port, True)
            time.sleep(.2)
            if not request('/v1/audio/cancel', {'id': 'cancel-canary'}, port=port).get('cancelled'):
                raise RuntimeError('Worker did not acknowledge active cancellation')
            try:
                future.result(timeout=8)
            except Exception:
                pass
        time.sleep(1)
        for _ in range(180):
            try:
                if request('/health', port=port).get('ready'):
                    break
            except Exception:
                pass
            time.sleep(1)
        else:
            raise RuntimeError('Worker did not reload after cancellation')
        dropin.parent.mkdir(parents=True, exist_ok=True)
        dropin.write_text(f'[Service]\n# {args.trial}\nEnvironment=OMNIVOICE_URL=http://127.0.0.1:{port}\nEnvironment=OMNIVOICE_FIRST_AUDIO_MS=5000\nEnvironment=OMNIVOICE_ENABLED=1\n')
        state['modified_live'] = True
        json_save(state_path, state)
        system('daemon-reload')
        system('restart', 'living-school-ai.service')
        health()
        for _ in range(30):
            try:
                if request('/chat', {'message': 'Reply with only OK.', 'session': args.trial}).get('answer'):
                    break
            except Exception:
                pass
            time.sleep(1)
        else:
            raise RuntimeError('Backend conversation did not become ready')
        command('node', checks / 'check_voice_session.js', root, 'wss://aichat.laskify.com/session')
        command('node', checks / 'check_voice_fallback.js', root, results / 'fallback-sample.wav')
        # Verify the authenticated backend actually returns a genuine audio file.
        audio = request('/tts', {'text': "I'm doing great, thanks!", 'language': 'en'}, raw=True)
        wav_valid(audio)
        (results / 'backend-sample.wav').write_bytes(audio)
        command('node', checks / 'check_voice_stream.js', root, 'wss://aichat.laskify.com/session')
        system('enable', unit)
        state.update(status='deployed', modified_live=True)
        json_save(state_path, state)
        print('Pocket TTS activated; real canary/backend WAVs generated and public authentication, fallback and streaming checks passed.', flush=True)
    except BaseException as exc:
        state['error'] = str(exc)
        try:
            if state['modified_live']:
                restore()
            else:
                subprocess.run(['systemctl', '--user', 'stop', unit], check=False)
            state['status'] = 'failed_restored'
        except Exception as error:
            state.update(status='rollback_failed', rollback_error=str(error))
        json_save(state_path, state)
        raise


if __name__ == '__main__':
    main()
