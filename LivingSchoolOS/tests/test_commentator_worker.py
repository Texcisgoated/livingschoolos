import importlib.util,io,json,sys,unittest
from pathlib import Path
spec=importlib.util.spec_from_file_location('worker',Path(__file__).parents[1]/'backend/commentator_worker.py');worker=importlib.util.module_from_spec(spec);spec.loader.exec_module(worker)
class Lock:
 def __init__(self,available=True):self.available=available;self.released=False
 def acquire(self,blocking=False):return self.available
 def release(self):self.released=True
class FakeEngine:
 def __init__(self):self.lock=Lock();self.active=None;self.cancelled=set();self.calls=[]
 def generate(self,text,job):self.calls.append(text);return {'wav':b'RIFF'+b'.'*44,'generation_s':.1,'audio_s':1,'cpu_s':.1}
class WorkerTests(unittest.TestCase):
 def request(self,path,body,engine):
  worker.ENGINE=engine;handler=object.__new__(worker.Handler);handler.path=path;raw=json.dumps(body).encode();handler.headers={'Content-Length':str(len(raw))};handler.rfile=io.BytesIO(raw);handler.wfile=io.BytesIO();status=[];handler.send_response=lambda value:status.append(value);handler.send_header=lambda *a:None;handler.end_headers=lambda:None;handler.do_POST();return status[0],handler.wfile.getvalue()
 def test_sentence_stream(self):
  engine=FakeEngine();status,raw=self.request('/v1/audio/speech/stream',{'input':'Hello. Welcome!'},engine);rows=[json.loads(x) for x in raw.splitlines()];self.assertEqual(status,200);self.assertEqual([r['index'] for r in rows],[0,1]);self.assertEqual([r['final'] for r in rows],[False,True]);self.assertTrue(engine.lock.released)
 def test_english_only(self):
  engine=FakeEngine();status,_=self.request('/v1/audio/speech',{'input':'Bonjour','language':'French'},engine);self.assertEqual(status,400);self.assertFalse(engine.calls)
 def test_unknown_voice(self):
  engine=FakeEngine();status,_=self.request('/v1/audio/speech',{'input':'Hello','voice':'unknown'},engine);self.assertEqual(status,400)
 def test_busy_no_queue(self):
  engine=FakeEngine();engine.lock=Lock(False);status,_=self.request('/v1/audio/speech',{'input':'Hello'},engine);self.assertEqual(status,503);self.assertFalse(engine.calls)
 def test_bound_long_sentences(self):self.assertTrue(all(len(x)<=220 for x in worker.sentences('word '*300)))
 def test_unknown_route(self):
  status,_=self.request('/invalid',{'input':'Hello'},FakeEngine());self.assertEqual(status,404)
if __name__=='__main__':unittest.main()
