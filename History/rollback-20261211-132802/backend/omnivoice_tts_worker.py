#!/usr/bin/env python3
import base64, json, os, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import numpy as np
import soundfile as sf
import torch
from omnivoice.models.omnivoice import OmniVoice

HOST='127.0.0.1'; PORT=int(os.environ.get('OMNIVOICE_PORT','3900'))
STEPS=int(os.environ.get('OMNIVOICE_NUM_STEPS','8'))
VOICE='male, middle-aged, high pitch, british accent'
torch.set_num_threads(int(os.environ.get('OMNIVOICE_THREADS','2')))
MODEL=OmniVoice.from_pretrained('k2-fsa/OmniVoice', device_map='cpu', dtype=torch.float32, allow_tokenizer_fallback=True)
LOCK=threading.Lock()

class Handler(BaseHTTPRequestHandler):
    def _send(self, status, data, content_type='application/json'):
        if isinstance(data, str): data=data.encode()
        self.send_response(status); self.send_header('Content-Type',content_type); self.send_header('Content-Length',str(len(data))); self.end_headers(); self.wfile.write(data)
    def do_GET(self):
        if self.path=='/health': self._send(200,json.dumps({'status':'ok','device':'cpu','engine':'omnivoice','sampling_rate':MODEL.sampling_rate})); return
        self._send(404,b'Not Found','text/plain')
    def do_POST(self):
        if self.path!='/v1/audio/speech': self._send(404,b'Not Found','text/plain'); return
        try:
            n=int(self.headers.get('Content-Length','0')); body=json.loads(self.rfile.read(n))
            text=str(body.get('input','')).strip()
            if not text: raise ValueError('input required')
            language=body.get('language') or 'English'; voice=str(body.get('voice') or 'The Commentator')
            instruct=VOICE if voice.casefold()=='the commentator'.casefold() else VOICE
            with LOCK, torch.inference_mode():
                audio=MODEL.generate(text=text, language=language, instruct=instruct, num_step=STEPS, guidance_scale=2.0)[0]
            samples=audio.detach().cpu().numpy() if hasattr(audio,'detach') else np.asarray(audio)
            import io
            out=io.BytesIO(); sf.write(out,samples,MODEL.sampling_rate,format='WAV'); self._send(200,out.getvalue(),'audio/wav')
        except Exception as exc:
            self._send(500,json.dumps({'error':str(exc)}))
    def log_message(self,*args): pass

ThreadingHTTPServer((HOST,PORT),Handler).serve_forever()
