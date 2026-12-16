#!/usr/bin/env python3
"""Isolated Ubuntu Pocket TTS evaluation. Never edits the live backend or its units."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import signal
import subprocess
import sys
import threading
import time
import types
import urllib.request

LANGUAGE = 'english_18m_2026-10'
MIT_BODY = '''Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal in
the Software without restriction, including without limitation the rights to use,
copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the
Software, and to permit persons to whom the Software is furnished to do so,
subject to the following conditions:
The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.
THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.'''
CASES = {
    'short': "I'm doing great, thanks! How are you?",
    'medium': 'The robot watches for a face and gently follows it. When you speak, it listens and answers in a clear voice.',
    'long': 'Robots can help students explore science through practical experiments. A camera helps this robot notice a person, while its microphone captures questions. The speech model runs locally on the school server. Keeping the model loaded avoids repeated startup delays. Generating audio in small chunks can reduce the wait before playback. If speech generation takes too long, the smaller fallback voice keeps the conversation moving.'
}


def write_json(path, value):
    tmp = path.with_suffix('.tmp')
    tmp.write_text(json.dumps(value, indent=2), encoding='utf-8')
    tmp.replace(path)


def run(argv):
    print('RUN: ' + ' '.join(map(str, argv)), flush=True)
    subprocess.run(list(map(str, argv)), check=True)


def fetch(url):
    request = urllib.request.Request(url, headers={'User-Agent': 'LivingSchoolOS-local-voice-evaluation'})
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def hf_uri(value):
    match = re.fullmatch(r'hf://([\w.-]+/[\w.-]+)/([^@]+)(?:@([\w.-]+))?', value)
    if not match or '..' in match[2].split('/') or match[2].startswith('/'):
        raise ValueError('Invalid Hugging Face asset URI')
    return match[1], match[2], match[3]


def case_done(report, length, repeat):
    return any(x.get('ok') and x['length'] == length and x['repeat'] == repeat
               for x in report['records'])


def bind_pocket_decoder_inference(model, torch):
    """Keep Pocket TTS's internally spawned decoder thread in inference mode.

    torch.inference_mode() is thread-local. Pocket TTS starts its decoder with
    threading.Thread, so an outer caller context cannot protect that worker's
    KV-cache writes. This wraps the instance entry point only; upstream files
    remain unchanged.
    """
    for name in ('_decode_audio_worker', '_autoregressive_generation'):
        original = getattr(model, name)
        def wrapped(*args, _original=original, **kwargs):
            with torch.inference_mode():
                return _original(*args, **kwargs)
        setattr(model, name, types.MethodType(lambda self, *a, _wrapped=wrapped, **kw: _wrapped(*a, **kw), model))
    return model


def clone_state_for_reuse(value, torch):
    """Detach Pocket's nested voice state into ordinary reusable tensors."""
    if isinstance(value, torch.Tensor):
        return value.detach().clone()
    if isinstance(value, dict):
        return {key: clone_state_for_reuse(item, torch) for key, item in value.items()}
    if isinstance(value, list):
        return [clone_state_for_reuse(item, torch) for item in value]
    if isinstance(value, tuple):
        return tuple(clone_state_for_reuse(item, torch) for item in value)
    return value


def verify_mit_text(raw):
    # Upstream LICENSE has no "MIT License" heading and wraps lines differently.
    # Check the full permission/conditions/disclaimer, not an optional title.
    text = ' '.join(raw.decode('utf-8-sig').split())
    expected = ' '.join(MIT_BODY.split())
    start = text.find('Permission is hereby granted,')
    if start < 0 or text[start:] != expected:
        raise RuntimeError('Cannot verify complete pinned package MIT license text')


def package_license():
    from importlib.metadata import distribution
    dist = distribution('pocket-tts')
    if dist.version != '4.0.1':
        raise RuntimeError('Unexpected Pocket TTS package version')
    for entry in dist.files or []:
        if entry.name.lower() in ('license', 'license.txt', 'license.md') and '.dist-info/' in str(entry).replace('\\', '/'):
            raw = Path(dist.locate_file(entry)).read_bytes()
            verify_mit_text(raw)
            return raw, 'installed pocket-tts 4.0.1 distribution: ' + str(entry)
    raw = fetch('https://raw.githubusercontent.com/kyutai-labs/pocket-tts/v4.0.1/LICENSE')
    verify_mit_text(raw)
    return raw, 'https://github.com/kyutai-labs/pocket-tts/blob/v4.0.1/LICENSE'


def setup(root):
    os.environ.update(CUDA_VISIBLE_DEVICES='', OMP_NUM_THREADS='2', MKL_NUM_THREADS='2',
                      HF_HOME=str(root / 'hf-cache'), PIP_INDEX_URL='https://pypi.org/simple',
                      PIP_CACHE_DIR=str(root / 'pip-cache'),
                      UV_CACHE_DIR=str(root / 'uv-cache'), UV_PYTHON_INSTALL_DIR=str(root / 'python'))
    python = root / 'venv/bin/python'
    if not (root / 'environment-ready.json').exists():
        bootstrap = root / 'bootstrap'
        if not (bootstrap / 'bin/python').exists():
            run([sys.executable, '-m', 'venv', bootstrap])
        run([bootstrap / 'bin/python', '-m', 'pip', 'install', 'uv'])
        if not python.exists():
            run([bootstrap / 'bin/uv', 'venv', '--python', '3.12', '--seed', root / 'venv'])
        constraints = root / 'constraints.txt'
        constraints.write_text('torch==2.8.0+cpu\ntorchaudio==2.8.0+cpu\n')
        run([python, '-m', 'pip', 'install', '--index-url', 'https://download.pytorch.org/whl/cpu',
             'torch==2.8.0+cpu', 'torchaudio==2.8.0+cpu'])
        run([python, '-m', 'pip', 'install', '-c', constraints, 'pocket-tts==4.0.1',
             'soundfile', 'psutil', 'pyyaml'])
        run([python, '-c', "import torch; assert torch.version.cuda is None"])
        with (root / 'results/python-packages.txt').open('w') as out:
            subprocess.run([str(python), '-m', 'pip', 'freeze'], check=True, stdout=out)
        write_json(root / 'environment-ready.json', {'pocket_tts': '4.0.1', 'torch': '2.8.0+cpu'})
    return python


def assets(root):
    """Pin each HF asset to a commit and archive license evidence before inference."""
    import importlib.resources
    import yaml
    from huggingface_hub import HfApi, hf_hub_download
    ready = root / 'assets.json'
    if ready.exists():
        evidence = json.loads(ready.read_text())
        for entry in evidence['files']:
            if hashlib.sha256(Path(entry['path']).read_bytes()).hexdigest() != entry['sha256']:
                raise RuntimeError('Cached asset checksum mismatch')
        return evidence
    package = Path(str(importlib.resources.files('pocket_tts')))
    matches = list(package.rglob(LANGUAGE + '.yaml')) + list(package.rglob(LANGUAGE + '.yml'))
    if len(matches) != 1:
        raise RuntimeError('Pinned Pocket TTS package does not expose the reviewed 18M configuration; no substitute selected')
    config = yaml.safe_load(matches[0].read_text())
    evidence = {'language': LANGUAGE, 'repositories': {}, 'files': [], 'code_license': 'MIT',
                'voice_attribution': 'Alba MacKenna, casual voice, Kyutai tts-voices, CC BY 4.0',
                'model_attribution': 'Kyutai Pocket TTS; see archived model cards for asset-specific licenses'}
    license_dir = root / 'results/licenses'
    license_dir.mkdir(exist_ok=True)
    source_license, license_source = package_license()
    evidence['code_license_evidence'] = {'source': license_source, 'sha256': hashlib.sha256(source_license).hexdigest()}
    (license_dir / 'pocket-tts-MIT.txt').write_bytes(source_license)
    api = HfApi()

    def repository(repo, requested_revision=None):
        key = repo + '@' + (requested_revision or 'main')
        if key not in evidence['repositories']:
            info = api.model_info(repo, revision=requested_revision)
            card = info.card_data.to_dict() if info.card_data else {}
            name = repo.replace('/', '--') + '-' + info.sha
            readme = Path(hf_hub_download(repo, 'README.md', revision=info.sha))
            (license_dir / (name + '-README.md')).write_bytes(readme.read_bytes())
            license_name = card.get('license')
            if repo == 'kyutai/tts-voices':
                if not re.search(r'alba-mackenna/.*?CC BY 4\.0', readme.read_text(), re.S | re.I):
                    raise RuntimeError('Alba voice license could not be verified')
                license_name = 'cc-by-4.0 (alba-mackenna directory only)'
            elif license_name not in {'cc-by-4.0', 'mit', 'apache-2.0', 'cc0-1.0'}:
                raise RuntimeError('Unreviewed asset license: ' + repo + ' / ' + str(license_name))
            evidence['repositories'][key] = {'revision': info.sha, 'license': license_name,
                                              'url': 'https://huggingface.co/' + repo}
        return evidence['repositories'][key]['revision']

    def download(repo, filename, requested_revision=None):
        revision = repository(repo, requested_revision)
        path = Path(hf_hub_download(repo, filename, revision=revision)).resolve()
        evidence['files'].append({'repo': repo, 'revision': revision, 'file': filename,
                                  'path': str(path), 'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})
        return str(path)

    def localize(value):
        if isinstance(value, dict):
            return {key: localize(item) for key, item in value.items()}
        if isinstance(value, list):
            return [localize(item) for item in value]
        if isinstance(value, str) and value.startswith('hf://'):
            return download(*hf_uri(value))
        if isinstance(value, str) and value.startswith(('http://', 'https://')):
            raise RuntimeError('Unreviewed remote configuration dependency')
        return value

    local = localize(config)
    local_config = root / 'model.yaml'
    local_config.write_text(yaml.safe_dump(local))
    evidence['config'] = str(local_config)
    evidence['files'].append({'path': str(local_config), 'sha256': hashlib.sha256(local_config.read_bytes()).hexdigest()})
    evidence['voice'] = download('kyutai/tts-voices', 'alba-mackenna/casual.wav')
    write_json(ready, evidence)
    return evidence


def benchmark(root, state):
    import numpy as np
    import psutil
    import soundfile as sf
    import torch
    from pocket_tts import TTSModel
    if torch.version.cuda is not None:
        raise RuntimeError('CPU-only PyTorch required')
    torch.set_num_threads(2)
    torch.set_num_interop_threads(1)
    evidence = assets(root)
    os.environ.update(HF_HUB_OFFLINE='1', TRANSFORMERS_OFFLINE='1')
    results = root / 'results'
    report_path = results / 'benchmark.json'
    report = json.loads(report_path.read_text()) if report_path.exists() else {
        'host': platform.node(), 'device': 'cpu', 'language': LANGUAGE, 'threads': 2,
        'records': [], 'sessions': [], 'asset_evidence': str(root / 'assets.json'),
        'cpu_model': next((x.split(':', 1)[1].strip() for x in Path('/proc/cpuinfo').read_text().splitlines()
                           if x.startswith('model name')), ''),
        'ram_mib': psutil.virtual_memory().total / 1048576}
    def save():
        write_json(report_path, report)
    state['phase'] = 'loading model and preparing voice'
    write_json(results / 'status.json', state)
    started = time.perf_counter()
    # Pocket TTS keeps inference tensors in its KV cache.  Keep model creation,
    # voice-state preparation, warmup, and every generator iteration in the same
    # inference-mode boundary; otherwise a later cache update is rejected by
    # PyTorch as an inference tensor escaping its original context.
    with torch.inference_mode():
        model = TTSModel.load_model(config=evidence['config'])
        model.to('cpu')
        bind_pocket_decoder_inference(model, torch)
        voice_started = time.perf_counter()
        prepared_voice = model.get_state_for_audio_prompt(evidence['voice'])
    voice = clone_state_for_reuse(prepared_voice, torch)
    session = {'model_load_s': voice_started - started, 'voice_preparation_s': time.perf_counter() - voice_started}
    print('Warming model once; subsequent cases share this resident model and voice.', flush=True)
    with torch.inference_mode():
        for _ in model.generate_audio_stream(voice, 'Hello.', copy_state=True):
            pass
    report['sessions'].append(session)
    save()
    process = psutil.Process()
    def budget_expired(signum, frame):
        raise TimeoutError('Case exceeded 120 CPU-seconds')
    signal.signal(signal.SIGPROF, budget_expired)
    for length, text in CASES.items():
        for repeat in range(2):
            if case_done(report, length, repeat):
                continue
            state['phase'] = 'benchmark ' + length + ' #' + str(repeat)
            write_json(results / 'status.json', state)
            print(state['phase'], flush=True)
            peak = [process.memory_info().rss]
            stop_sampler = threading.Event()
            def sample():
                while not stop_sampler.wait(.05):
                    peak[0] = max(peak[0], process.memory_info().rss)
            sampler = threading.Thread(target=sample, daemon=True)
            sampler.start()
            row = {'length': length, 'repeat': repeat, 'text': text, 'warm': True}
            chunks = []
            wall, cpu = time.perf_counter(), time.process_time()
            first = None
            try:
                signal.setitimer(signal.ITIMER_PROF, 120)
                with torch.inference_mode():
                    for chunk in model.generate_audio_stream(voice, text, copy_state=True):
                        values = chunk.detach().cpu().numpy().reshape(-1)
                        if values.size:
                            if first is None:
                                first = time.perf_counter() - wall
                            chunks.append(values.copy())
                elapsed, used = time.perf_counter() - wall, time.process_time() - cpu
                audio = np.concatenate(chunks)
                if audio.size == 0 or not np.isfinite(audio).all():
                    raise RuntimeError('Empty or nonfinite audio')
                target = results / 'samples' / (length + '-' + str(repeat) + '.wav')
                target.parent.mkdir(exist_ok=True)
                sf.write(target, audio, model.sample_rate, subtype='PCM_16')
                duration = len(audio) / model.sample_rate
                row.update(ok=True, generation_s=elapsed, time_to_first_audio_s=first,
                           audio_s=duration, real_time_factor=elapsed / duration,
                           cpu_percent_one_core_100=used / elapsed * 100, cpu_seconds=used,
                           sample=str(target.relative_to(results)),
                           sha256=hashlib.sha256(target.read_bytes()).hexdigest())
            except Exception as exc:
                row.update(ok=False, error=str(exc))
                # A timed-out threaded generator is unsafe to reuse; stop this run.
                raise
            finally:
                signal.setitimer(signal.ITIMER_PROF, 0)
                stop_sampler.set()
                sampler.join()
                row['peak_rss_mib'] = max(peak[0], process.memory_info().rss) / 1048576
                # Interrupted cases are deliberately repeated on resume.
                if 'ok' in row:
                    report['records'].append(row)
                save()
            print(json.dumps(row), flush=True)
    state['phase'] = 'cooperative generator cancellation test'
    write_json(results / 'status.json', state)
    cancel = threading.Event()
    stream = model.generate_audio_stream(voice, CASES['long'] * 4, copy_state=True, stop=cancel)
    next(stream)
    started = time.perf_counter()
    cancel.set()
    remaining = sum(1 for _ in stream)
    report['cancellation'] = {'return_s': time.perf_counter() - started,
                               'buffered_chunks_after_stop': remaining,
                               'scope': 'native generator only; Android playback not changed or tested'}
    save()
    lines = ['# Pocket TTS Ubuntu evaluation', '', 'CPU-only isolated benchmark; Piper and live backend unchanged.', '',
             '| Text | Repeat | First audio s | Generation s | RAM MiB | CPU % | RTF |',
             '|---|---:|---:|---:|---:|---:|---:|']
    for row in report['records']:
        if row.get('ok'):
            lines.append(f"| {row['length']} | {row['repeat']} | {row['time_to_first_audio_s']:.3f} | {row['generation_s']:.3f} | {row['peak_rss_mib']:.1f} | {row['cpu_percent_one_core_100']:.1f} | {row['real_time_factor']:.3f} |")
    lines += ['', 'First audio measures the native PCM chunk, not tablet/network playback.',
              'Voice: Alba MacKenna casual, CC BY 4.0, https://huggingface.co/kyutai/tts-voices',
              'Model and asset licenses/revisions: ../assets.json and licenses/.',
              'Listen to samples before deciding naturalness. No live voice switch has been performed.',
              '', 'Cancellation: ' + json.dumps(report['cancellation'])]
    (results / 'REPORT.md').write_text('\n'.join(lines))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--root', required=True)
    parser.add_argument('--worker', action='store_true')
    args = parser.parse_args()
    if sys.platform != 'linux':
        raise SystemExit('Inference and installation are Ubuntu-only')
    root = Path(args.root).resolve()
    expected = (Path.home() / 'living-school-ai/pocket-trials').resolve()
    if root.parent != expected or not re.fullmatch(r'pocket-[a-z0-9-]+', root.name):
        raise SystemExit('Invalid isolated trial directory')
    os.umask(0o077)
    (root / 'results').mkdir(parents=True, exist_ok=True)
    import fcntl
    lock = (expected / '.trial.lock').open('a')
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    def interrupted(signum, frame):
        raise KeyboardInterrupt('Trial paused/stopped; completed cases are saved')
    signal.signal(signal.SIGTERM, interrupted)
    state = {'status': 'running', 'phase': 'CPU environment setup', 'run_id': root.name}
    write_json(root / 'results/status.json', state)
    try:
        python = setup(root)
        # Release lock before replacing this process; the worker reacquires it.
        if not args.worker:
            lock.close()
            os.execv(str(python), [str(python), '-u', str(Path(__file__).resolve()), '--root', str(root), '--worker'])
        benchmark(root, state)
        state.update(status='completed', phase='samples and report ready')
    except KeyboardInterrupt:
        state.update(status='paused', phase='resume repeats only the interrupted case')
    except Exception as exc:
        state.update(status='failed', error=type(exc).__name__ + ': ' + str(exc))
        print('Trial failed: ' + state['error'], flush=True)
        raise
    finally:
        write_json(root / 'results/status.json', state)


if __name__ == '__main__':
    main()
