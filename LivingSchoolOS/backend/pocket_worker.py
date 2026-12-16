#!/usr/bin/env python3
"""Pocket TTS adapter for the existing local sentence-speech transport.

The legacy 'The Commentator' request value is a compatibility field only.
The actual trial voice is Alba MacKenna casual; health reports that explicitly.
"""
import io
import json
import multiprocessing as mp
import os
from pathlib import Path
from http.server import ThreadingHTTPServer
import time
import types

import commentator_worker as transport


def bind_pocket_decoder_inference(model, torch):
    """Apply inference mode inside Pocket TTS's internally spawned decoder."""
    for name in ('_decode_audio_worker', '_autoregressive_generation'):
        original = getattr(model, name)
        def wrapped(*args, _original=original, **kwargs):
            with torch.inference_mode():
                return _original(*args, **kwargs)
        setattr(model, name, types.MethodType(lambda self, *a, _wrapped=wrapped, **kw: _wrapped(*a, **kw), model))


def clone_state_for_reuse(value, torch):
    if isinstance(value, torch.Tensor):
        return value.detach().clone()
    if isinstance(value, dict):
        return {key: clone_state_for_reuse(item, torch) for key, item in value.items()}
    if isinstance(value, list):
        return [clone_state_for_reuse(item, torch) for item in value]
    if isinstance(value, tuple):
        return tuple(clone_state_for_reuse(item, torch) for item in value)
    return value


def model_main(pipe, ready, config, stop_event):
    os.environ.update(CUDA_VISIBLE_DEVICES='', OMP_NUM_THREADS='2', MKL_NUM_THREADS='2',
                      HF_HUB_OFFLINE='1', TRANSFORMERS_OFFLINE='1', HF_HOME=config['hf_home'])
    try:
        import numpy as np
        import soundfile as sf
        import torch
        from pocket_tts import TTSModel
        if torch.version.cuda is not None:
            raise RuntimeError('CPU-only PyTorch required')
        torch.set_num_threads(2)
        torch.set_num_interop_threads(1)
        with torch.inference_mode():
            # Keep Pocket TTS model/cache construction and warmup in the same
            # inference-mode boundary as production generation.  Its KV cache
            # contains inference tensors and cannot be mutated from a later
            # non-inference context.
            model = TTSModel.load_model(config=config['model'])
            model.to('cpu')
            bind_pocket_decoder_inference(model, torch)
            prepared_voice = model.get_state_for_audio_prompt(config['voice'])
        voice = clone_state_for_reuse(prepared_voice, torch)
        with torch.inference_mode():
            model.generate_audio(voice, 'Hello.', copy_state=True)
        ready.set()
        while True:
            job = pipe.recv()
            started, cpu = time.perf_counter(), time.process_time()
            try:
                with torch.inference_mode():
                    chunks=[]
                    for chunk in model.generate_audio_stream(voice, job['text'], copy_state=True, stop=stop_event):
                        if stop_event.is_set(): break
                        chunks.append(chunk.detach().cpu().numpy().reshape(-1))
                    if stop_event.is_set(): pipe.send({'cancelled': True}); continue
                    samples = np.concatenate(chunks) if chunks else np.empty(0,dtype=np.float32)
                if not len(samples) or not np.isfinite(samples).all():
                    raise RuntimeError('Invalid generated audio')
                output = io.BytesIO()
                sf.write(output, samples, model.sample_rate, format='WAV', subtype='PCM_16')
                pipe.send({'wav': output.getvalue(), 'generation_s': time.perf_counter() - started,
                           'cpu_s': time.process_time() - cpu, 'audio_s': len(samples) / model.sample_rate})
            except Exception as exc:
                pipe.send({'error': str(exc)[:200]})
    except (EOFError, BrokenPipeError):
        pass
    except Exception as exc:
        try:
            pipe.send({'error': str(exc)[:200]})
        except Exception:
            pass


class Handler(transport.Handler):
    def do_GET(self):
        if self.path != '/health':
            return self.send_json(404, {'error': 'not found'})
        engine = transport.ENGINE
        engine.start()
        ready = engine.ready.is_set() and engine.process.is_alive()
        self.send_json(200 if ready else 503, {'ready': ready, 'engine': 'pocket-tts', 'device': 'cpu',
                                              'voice': 'Alba MacKenna casual', 'language': 'English',
                                              'pid': engine.process.pid, 'threads': 2})


def main():
    if not __import__('sys').platform.startswith('linux'):
        raise SystemExit('Ubuntu CPU inference only')
    root = Path(os.environ['POCKET_TRIAL_ROOT']).resolve()
    assets = json.loads((root / 'assets.json').read_text())
    config = {'model': assets['config'], 'voice': assets['voice'], 'threads': 2, 'steps': 0,
              'hf_home': str(root / 'hf-cache'), 'timeout': 5}
    # Reuse the already-tested request serialization and hard cancellation process.
    # Replacing this module callback does not edit the original transport source.
    transport.model_main = model_main
    transport.ENGINE = transport.Engine(config)
    transport.ENGINE.start()
    ThreadingHTTPServer(('127.0.0.1', int(os.environ.get('POCKET_PORT', '3911'))), Handler).serve_forever()


if __name__ == '__main__':
    mp.set_start_method('spawn')
    main()
