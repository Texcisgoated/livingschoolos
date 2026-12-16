"""Private authenticated proxy for the resident local llama.cpp server.

The worker exposes only an OpenAI-compatible streaming chat route on the
private LAN interface. It never binds the public gateway and reads the
existing application token without logging it.
"""
import http.client, json, os, pathlib, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LLAMA_HOST = os.getenv('MADHATTER_LLAMA_HOST', '127.0.0.1')
LLAMA_PORT = int(os.getenv('MADHATTER_LLAMA_PORT', '9931'))
BIND = os.getenv('MADHATTER_WORKER_BIND', '192.0.2.210')
PORT = int(os.getenv('MADHATTER_WORKER_PORT', '9940'))
TOKEN_FILE = pathlib.Path(os.getenv('MADHATTER_TOKEN_FILE', r'C:\Users\Student\LivingSchoolOS\private\app.token'))
TOKEN = TOKEN_FILE.read_text(encoding='utf-8').strip()

class Handler(BaseHTTPRequestHandler):
    server_version = 'MadHatterGPU/1.0'
    def log_message(self, fmt, *args):
        print(f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {self.address_string()} {fmt%args}', flush=True)
    def authorized(self):
        return self.headers.get('Authorization','') == 'Bearer ' + TOKEN
    def do_GET(self):
        if self.path == '/health':
            self.send_response(200); self.send_header('Content-Type','application/json'); self.end_headers()
            self.wfile.write(b'{"status":"ready","engine":"llama.cpp","model":"Qwen3-4B-Q4_K_M"}')
        else: self.send_error(404)
    def do_POST(self):
        if not self.authorized(): self.send_error(401); return
        if self.path != '/v1/chat/completions': self.send_error(404); return
        n=int(self.headers.get('Content-Length','0')); body=self.rfile.read(n)
        try:
            payload=json.loads(body); want_stream=bool(payload.get('stream', False)); payload['stream']=want_stream
        except Exception: self.send_error(400); return
        conn=http.client.HTTPConnection(LLAMA_HOST, LLAMA_PORT, timeout=180)
        try:
            conn.request('POST','/v1/chat/completions',json.dumps(payload),{'Content-Type':'application/json'})
            resp=conn.getresponse()
            if resp.status != 200:
                data=resp.read(); self.send_response(resp.status); self.end_headers(); self.wfile.write(data); return
            if not want_stream:
                data=resp.read(); self.send_response(200); self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(data))); self.end_headers(); self.wfile.write(data); return
            self.send_response(200); self.send_header('Content-Type','text/event-stream'); self.send_header('Cache-Control','no-cache'); self.send_header('Connection','keep-alive'); self.end_headers()
            while True:
                chunk=resp.readline()
                if not chunk: break
                self.wfile.write(chunk); self.wfile.flush()
        except Exception as e:
            print(f'proxy_error={type(e).__name__}', flush=True)
        finally: conn.close()

if __name__ == '__main__':
    print(f'worker_ready bind={BIND} port={PORT} llama={LLAMA_HOST}:{LLAMA_PORT}', flush=True)
    ThreadingHTTPServer((BIND,PORT), Handler).serve_forever()
