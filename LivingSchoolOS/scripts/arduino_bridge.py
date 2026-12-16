"""Local-only diagnostic bridge for the two Arduino USB serial devices.

It exposes read-only telemetry and validated LED commands on 127.0.0.1.
Physical motor commands are deliberately rejected.
"""
import json, threading, time
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
try:
    import serial, serial.tools.list_ports
except ImportError:
    serial=None

PORT=8765; ALLOWED={(0x2341,0x0043):'MAIN_SENSOR',(0x1A86,0x7523):'ELEGOO_MOTOR'}; latest={}; ports={}; lock=threading.Lock()
def scan():
    if not serial:return
    for p in serial.tools.list_ports.comports():
        role=ALLOWED.get((p.vid,p.pid))
        if role and role not in ports:
            try: ports[role]=serial.Serial(p.device,115200,timeout=.2); threading.Thread(target=read,args=(role,),daemon=True).start()
            except Exception: pass
def read(role):
    while role in ports:
        try:
            line=ports[role].readline().decode(errors='replace').strip()
            if line:
                with lock: latest[role]={'line':line,'received_at':time.time()}
        except Exception: break
class H(BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def do_GET(self):
        if self.path!='/status':self.send_error(404);return
        scan(); body=json.dumps({'devices':list(latest),'telemetry':latest,'actuators_enabled':False}).encode(); self.send_response(200);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(body)));self.end_headers();self.wfile.write(body)
    def do_POST(self):
        if self.path!='/led':self.send_error(404);return
        n=int(self.headers.get('Content-Length','0')); data=json.loads(self.rfile.read(n)); value=int(data.get('value',0))
        if value<0 or value>255: self.send_error(400);return
        if 'MOTOR' in data.get('target','').upper(): self.send_error(403,'motor output disabled');return
        self.send_response(501);self.end_headers()
if __name__=='__main__':
    scan(); print('Arduino bridge listening on 127.0.0.1:8765; actuators disabled',flush=True);ThreadingHTTPServer(('127.0.0.1',PORT),H).serve_forever()
