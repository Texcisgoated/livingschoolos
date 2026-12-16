#!/usr/bin/env python3
"""Ubuntu-only warm CPU benchmarks, with genuine WAV samples and no synthetic metrics."""
import argparse,hashlib,io,json,os,platform,signal,threading,time
from pathlib import Path
CASES={
 'short':'Hello! How can I help you today?',
 'medium':'The robot watches for a face and gently follows it. When you speak, it listens, considers your question, and answers in a clear voice.',
 'long':'Robots can help students explore science through practical experiments. A camera helps this robot notice a person, while its microphone captures questions. The speech model runs locally on the school server. Keeping the model loaded avoids repeated startup delays, and generating one sentence at a time can reduce the wait before playback. If speech generation takes too long, the smaller fallback voice keeps the conversation moving.'}
def deadline(signum,frame):raise TimeoutError('benchmark case exceeded its generation budget')
def main():
 if os.name!='posix':raise SystemExit('Run inference on Ubuntu only')
 parser=argparse.ArgumentParser();parser.add_argument('--engine',choices=['pytorch','onnx-int8'],default='pytorch');parser.add_argument('--steps',type=int,nargs='+',default=[8,16]);parser.add_argument('--threads',type=int,default=2);parser.add_argument('--repeat',type=int,default=2);parser.add_argument('--case-timeout',type=int,default=180);parser.add_argument('--output',required=True);args=parser.parse_args()
 os.environ['CUDA_VISIBLE_DEVICES']='';os.environ['OMP_NUM_THREADS']=str(args.threads);os.environ['MKL_NUM_THREADS']=str(args.threads)
 import numpy as np,psutil,soundfile as sf,torch
 from commentator_worker import sentences,load_model
 if torch.version.cuda is not None:raise RuntimeError('Install the CPU-only PyTorch build')
 torch.set_num_interop_threads(1);torch.set_num_threads(args.threads)
 model_path=os.environ['OMNIVOICE_MODEL'];preset=json.loads((Path(__file__).parent/'voices/the-commentator.json').read_text(encoding='utf-8-sig'))
 output=Path(args.output);output.parent.mkdir(parents=True,exist_ok=True);samples=output.parent/'samples';samples.mkdir(exist_ok=True)
 proc=psutil.Process();started=time.perf_counter();model=load_model({'engine':args.engine,'model':model_path,'threads':args.threads});load=time.perf_counter()-started
 result={'host':platform.node(),'platform':platform.platform(),'cpu_model':next((x.split(':',1)[1].strip() for x in Path('/proc/cpuinfo').read_text().splitlines() if x.startswith('model name')),platform.processor()),'logical_cpus':psutil.cpu_count(),'physical_cpus':psutil.cpu_count(logical=False),'ram_mib':psutil.virtual_memory().total/1048576,'model':model_path,'engine':args.engine,'device':'cpu','preset':preset['id'],'load_s':load,'records':[],'warmups':[]}
 def save():output.write_text(json.dumps(result,indent=2))
 signal.signal(signal.SIGALRM,deadline)
 save()
 for steps in args.steps:
  warm=time.perf_counter()
  try:
   signal.setitimer(signal.ITIMER_REAL,args.case_timeout)
   with torch.inference_mode():model.generate(text='Hello.',language='English',instruct=preset['instruct'],num_step=steps,guidance_scale=2.0)
   result['warmups'].append({'steps':steps,'seconds':time.perf_counter()-warm})
  except Exception as exc:result['warmups'].append({'steps':steps,'error':str(exc)})
  finally:signal.setitimer(signal.ITIMER_REAL,0);save()
  for name,text in CASES.items():
   for repeat in range(args.repeat):
    stop=threading.Event();peak=[proc.memory_info().rss]
    def sample():
     while not stop.wait(.02):peak[0]=max(peak[0],proc.memory_info().rss)
    sampler=threading.Thread(target=sample,daemon=True);sampler.start();cpu=time.process_time();wall=time.perf_counter();first=None;duration=0;arrays=[]
    row={'length':name,'text':text,'repeat':repeat,'threads':args.threads,'steps':steps,'warm':True,'engine':args.engine}
    try:
     signal.setitimer(signal.ITIMER_REAL,args.case_timeout)
     with torch.inference_mode():
      for sentence in sentences(text):
       torch.manual_seed(42)
       audio=model.generate(text=sentence,language='English',instruct=preset['instruct'],num_step=steps,guidance_scale=2.0)[0]
       values=audio.detach().cpu().numpy() if hasattr(audio,'detach') else np.asarray(audio)
       encoded=io.BytesIO();sf.write(encoded,values,int(model.sampling_rate),format='WAV',subtype='PCM_16')
       if first is None:first=time.perf_counter()-wall
       duration+=len(values)/model.sampling_rate;arrays.append(values)
     elapsed=time.perf_counter()-wall;used=time.process_time()-cpu
     if duration<=0:raise RuntimeError('empty generated audio')
     row.update(generation_s=elapsed,time_to_first_audio_s=first,audio_s=duration,real_time_factor=elapsed/duration,cpu_seconds=used,cpu_percent_one_core_100=used/elapsed*100,peak_rss_mib=max(peak[0],proc.memory_info().rss)/1048576)
     target=samples/f'{args.engine}-{steps}-{name}-{repeat}.wav';sf.write(target,np.concatenate(arrays),int(model.sampling_rate),format='WAV',subtype='PCM_16');row['sample']=str(target.relative_to(output.parent));row['sha256']=hashlib.sha256(target.read_bytes()).hexdigest();row['ok']=True
    except Exception as exc:row.update(ok=False,error=str(exc),elapsed_s=time.perf_counter()-wall,time_to_first_audio_s=first,peak_rss_mib=peak[0]/1048576)
    finally:signal.setitimer(signal.ITIMER_REAL,0);stop.set();sampler.join()
    result['records'].append(row);print(json.dumps(row),flush=True);save()
if __name__=='__main__':main()
