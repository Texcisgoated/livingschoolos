#!/usr/bin/env python3
"""Benchmark official Pocket TTS language configs against the authorized Alba reference."""
import json, os, sys, time, hashlib
from pathlib import Path
import numpy as np
import soundfile as sf
import torch
from pocket_tts import TTSModel
import run_pocket_trial as repair

root=Path(sys.argv[1]).resolve(); out=root/'results'/'multilingual'; out.mkdir(parents=True,exist_ok=True)
assets=json.loads((root/'assets.json').read_text()); voice='alba'
for language in ('spanish','german'):
    import importlib.resources
    config=Path(str(importlib.resources.files('pocket_tts')))/'config'/f'{language}.yaml'
    started=time.perf_counter()
    with torch.inference_mode():
        model=TTSModel.load_model(config=str(config)); model.to('cpu'); repair.bind_pocket_decoder_inference(model,torch)
        prepared=model.get_state_for_audio_prompt(voice)
    state=repair.clone_state_for_reuse(prepared,torch)
    prep=time.perf_counter()-started
    text={'spanish':'Hola Joker, ¿cómo estás?','german':'Hallo Joker, wie geht es dir?'}[language]
    for repeat in range(2):
        wall=time.perf_counter(); first=None; chunks=[]
        with torch.inference_mode():
            for chunk in model.generate_audio_stream(state,text,copy_state=True):
                values=chunk.detach().cpu().numpy().reshape(-1)
                if values.size and first is None:first=time.perf_counter()-wall
                if values.size:chunks.append(values.copy())
        audio=np.concatenate(chunks); path=out/f'{language}-{repeat}.wav'; sf.write(path,audio,model.sample_rate,subtype='PCM_16')
        elapsed=time.perf_counter()-wall
        print(json.dumps({'language':language,'voice':'Pocket catalog alba (not reference-cloned)','repeat':repeat,'prepare_s':prep,'first_audio_s':first,'generation_s':elapsed,'audio_s':len(audio)/model.sample_rate,'rtf':elapsed/(len(audio)/model.sample_rate),'peak_rss_mib':None,'sample':str(path)}),flush=True)
