import os
import time
import resource
import torch
from omnivoice.models.omnivoice import OmniVoice
from omnivoice.utils.audio import save_audio

os.environ.setdefault('OMP_NUM_THREADS', '2')
os.environ.setdefault('MKL_NUM_THREADS', '2')
torch.set_num_threads(int(os.environ['OMP_NUM_THREADS']))
model_id = 'k2-fsa/OmniVoice'
instruction = 'male, middle-aged, high pitch, british accent'
load_start = time.perf_counter()
model = OmniVoice.from_pretrained(model_id, device_map='cpu', dtype=torch.float32, allow_tokenizer_fallback=True)
load_s = time.perf_counter() - load_start
print(f'load_s={load_s:.3f} rss_mib={resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024:.1f}', flush=True)
for steps in (8, 16, 32):
    times=[]
    for i in range(2):
        start=time.perf_counter()
        audio=model.generate(text='Hello from LivingSchoolOS.', language='English', instruct=instruction, num_step=steps, guidance_scale=2.0)
        elapsed=time.perf_counter()-start
        times.append(elapsed)
        if i==1: save_audio(f'/home/emivisian/living-school-ai/tmp/omnivoice-commentator-{steps}.wav',audio[0],model.sampling_rate)
    print(f'steps={steps} cold_or_first_s={times[0]:.3f} warm_s={times[1]:.3f} rss_mib={resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024:.1f}', flush=True)
