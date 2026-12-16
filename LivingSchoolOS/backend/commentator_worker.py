#!/usr/bin/env python3
"""Persistent CPU-only OmniVoice worker. No inference is performed at import time."""
import base64, io, json, multiprocessing as mp, os, re, threading, time, uuid
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PRESET=Path(__file__).parent/'voices/the-commentator.json'
def sentences(text):
    # Keep decimal points and abbreviations within a sentence; bound long input.
    text=' '.join(str(text).split())
    parts=re.split(r'(?<=[!?])\s+|(?<=[.])\s+(?=[A-Z])',text)
    out=[]
    for part in parts:
        while len(part)>220:
            cut=part.rfind(' ',0,220)
            if cut<1:cut=220
            out.append(part[:cut]);part=part[cut:].strip()
        if part:out.append(part)
    return out

def load_model(config):
    import torch
    if config.get('engine','pytorch')=='onnx-int8':
        from onnx_commentator import load
        return load(Path(config['model']),config['threads'])
    from omnivoice import OmniVoice
    return OmniVoice.from_pretrained(config['model'],device_map='cpu',dtype=torch.float32)

def model_main(pipe, ready, config, stop_event=None):
    os.environ['CUDA_VISIBLE_DEVICES']=''
    os.environ['OMP_NUM_THREADS']=str(config['threads'])
    os.environ['MKL_NUM_THREADS']=str(config['threads'])
    try:
        import numpy as np
        import soundfile as sf
        import torch
        from omnivoice import OmniVoice
        torch.set_num_threads(config['threads']);torch.set_num_interop_threads(1)
        model=load_model(config)
        preset=json.loads(PRESET.read_text(encoding='utf-8-sig'))
        with torch.inference_mode():model.generate(text='Hello.',language='English',instruct=preset['instruct'],num_step=config['steps'],guidance_scale=2.0)
        ready.set()
        while True:
            job=pipe.recv()
            wall=time.perf_counter();cpu=time.process_time()
            try:
                with torch.inference_mode():
                    audio=model.generate(text=job['text'],language='English',instruct=preset['instruct'],num_step=config['steps'],guidance_scale=2.0)[0]
                samples=audio.detach().cpu().numpy() if hasattr(audio,'detach') else np.asarray(audio)
                wav=io.BytesIO();sf.write(wav,samples,int(model.sampling_rate),format='WAV',subtype='PCM_16')
                duration=len(samples)/model.sampling_rate
                pipe.send({'wav':wav.getvalue(),'generation_s':time.perf_counter()-wall,'cpu_s':time.process_time()-cpu,'audio_s':duration})
            except Exception as exc:pipe.send({'error':str(exc)[:300]})
    except (EOFError,BrokenPipeError):pass
    except Exception as exc:
        try:pipe.send({'error':str(exc)[:300]})
        except Exception:pass

class Engine:
    def __init__(self,config):
        self.config=config;self.lock=threading.Lock();self.guard=threading.Lock();self.process=None;self.pipe=None;self.ready=None;self.stop_event=None;self.cancelled=set();self.active=None
    def start(self):
        with self.guard:
            if self.process and self.process.is_alive():return
            if self.process:self.process.join(timeout=.1)
            if self.pipe:self.pipe.close()
            self.pipe,child=mp.Pipe();self.ready=mp.Event();self.stop_event=mp.Event();self.process=mp.Process(target=model_main,args=(child,self.ready,self.config,self.stop_event),daemon=True);self.process.start()
    def reset(self):
        with self.guard:
            if self.process:
                self.process.terminate();self.process.join(timeout=2)
                if self.process.is_alive():self.process.kill();self.process.join(timeout=2)
            if self.pipe:self.pipe.close()
            self.process=None;self.pipe=None
    def cancel(self,job):
        with self.guard:
            if self.active!=job:return False
            self.cancelled.add(job)
            if self.stop_event:self.stop_event.set()
            return True
    def generate(self,text,job):
        self.start()
        if not self.ready.wait(timeout=15):raise RuntimeError('model not ready before recovery deadline')
        with self.guard:
            if job in self.cancelled:raise RuntimeError('cancelled')
            self.active=job;pipe=self.pipe
        pipe.send({'text':text})
        deadline=time.monotonic()+self.config['timeout']
        while time.monotonic()<deadline:
            if pipe.poll(.05):
                result=pipe.recv()
                if result.get('cancelled'):raise RuntimeError('cancelled')
                if 'error' in result:raise RuntimeError(result['error'])
                return result
        self.reset();raise TimeoutError('OmniVoice latency budget exceeded')

ENGINE=None
class Handler(BaseHTTPRequestHandler):
    def send_json(self,status,obj):
        raw=json.dumps(obj).encode();self.send_response(status);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)
    def do_GET(self):
        if self.path!='/health':return self.send_json(404,{'error':'not found'})
        ENGINE.start();ready=ENGINE.ready.is_set() and ENGINE.process.is_alive()
        self.send_json(200 if ready else 503,{'ready':ready,'device':'cpu','engine':'omnivoice','preset':'The Commentator','pid':ENGINE.process.pid,'steps':ENGINE.config['steps'],'threads':ENGINE.config['threads']})
    def do_POST(self):
        try:
            n=int(self.headers.get('Content-Length','0'))
            if not 0<n<=16384:return self.send_json(413,{'error':'request too large'})
            body=json.loads(self.rfile.read(n))
        except Exception:return self.send_json(400,{'error':'invalid request'})
        if self.path=='/v1/audio/cancel':
            cancelled=ENGINE.cancel(str(body.get('id','')))
            # Cancellation acknowledgement is not readiness. Wait for the
            # owning speech request to release the engine lock, then warm a
            # replacement child before reporting ready to callers.
            deadline=time.monotonic()+20
            while ENGINE.lock.locked() and time.monotonic()<deadline: time.sleep(.02)
            ENGINE.start(); ready=ENGINE.ready.wait(timeout=max(0,deadline-time.monotonic())) and ENGINE.process.is_alive()
            return self.send_json(200 if ready else 503,{'cancelled':cancelled,'ready':ready})
        if self.path not in ('/v1/audio/speech','/v1/audio/speech/stream'):return self.send_json(404,{'error':'not found'})
        text=str(body.get('input','')).strip();job=str(body.get('id') or uuid.uuid4())
        if not text or len(text)>3000:return self.send_json(400,{'error':'input must contain 1-3000 characters'})
        if body.get('language','English').lower() not in ('english','en'):return self.send_json(400,{'error':'English only'})
        if body.get('voice','The Commentator')!='The Commentator':return self.send_json(400,{'error':'unknown preset'})
        if not ENGINE.lock.acquire(blocking=False):return self.send_json(503,{'error':'engine busy'})
        streaming=self.path.endswith('/stream');headers=False
        try:
            pieces=sentences(text) if streaming else [text]
            for index,sentence in enumerate(pieces):
                result=ENGINE.generate(sentence,job)
                if streaming:
                    if not headers:self.send_response(200);self.send_header('Content-Type','application/x-ndjson');self.end_headers();headers=True
                    record={'id':job,'index':index,'final':index==len(pieces)-1,'wav':base64.b64encode(result.pop('wav')).decode(),**result}
                    self.wfile.write((json.dumps(record)+'\n').encode());self.wfile.flush()
                else:
                    raw=result['wav'];self.send_response(200);self.send_header('Content-Type','audio/wav');self.send_header('Content-Length',str(len(raw)));self.end_headers();headers=True;self.wfile.write(raw)
        except (BrokenPipeError,ConnectionResetError):ENGINE.cancel(job)
        except Exception as exc:
            if not headers:self.send_json(503,{'error':str(exc)[:200]})
            elif streaming:
                try:self.wfile.write((json.dumps({'error':str(exc)[:200],'id':job})+'\n').encode());self.wfile.flush()
                except Exception:pass
        finally:
            ENGINE.active=None;ENGINE.cancelled.discard(job);ENGINE.lock.release()
    def log_message(self,*args):pass

def main():
    global ENGINE
    if os.name!='posix':raise SystemExit('Run inference on the Ubuntu CPU server only')
    config={'engine':os.environ.get('OMNIVOICE_ENGINE','pytorch'),'threads':int(os.environ.get('OMNIVOICE_THREADS','2')),'steps':int(os.environ.get('OMNIVOICE_NUM_STEPS','8')),'timeout':float(os.environ.get('OMNIVOICE_MAX_SECONDS','5')),'model':os.environ.get('OMNIVOICE_MODEL',str(Path.home()/'living-school-ai/models/omnivoice'))}
    ENGINE=Engine(config);ENGINE.start()
    ThreadingHTTPServer(('127.0.0.1',int(os.environ.get('OMNIVOICE_PORT','3900'))),Handler).serve_forever()
if __name__=='__main__':mp.set_start_method('spawn');main()
