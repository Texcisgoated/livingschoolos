#!/usr/bin/env python3
import sys,json,base64,time,rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import GenerateResponse,GenerateSpeech,Transcribe
class Bridge(Node):
 def __init__(self):
  super().__init__('livingschool_android_gateway');self.ai=ActionClient(self,GenerateResponse,'/livingschool/conversation/generate');self.stt=ActionClient(self,Transcribe,'/livingschool/stt/transcribe');self.tts=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
 def call(self,c,g,timeout=120,feedback=None):
  if not c.wait_for_server(timeout_sec=10):raise RuntimeError('ROS action unavailable')
  f=c.send_goal_async(g, feedback_callback=feedback) if feedback else c.send_goal_async(g);rclpy.spin_until_future_complete(self,f,timeout_sec=10);h=f.result()
  if not h or not h.accepted:raise RuntimeError('ROS goal rejected')
  f=h.get_result_async()
  rclpy.spin_until_future_complete(self,f,timeout_sec=timeout);return f.result().result
 def run(self,x):
  rid=x['id']; started=time.monotonic(); text=x.get('text',''); lang=x.get('language','en')
  stt_ms=0; ai_ms=0; tts_ms=0
  if x['type']=='voice':
   stage=time.monotonic()
   s=Transcribe.Goal();s.request_id=rid+'-stt';s.language=lang;s.audio=list(base64.b64decode(x['audio']));sr=self.call(self.stt,s);text=sr.text;lang=sr.detected_language
   stt_ms=int((time.monotonic()-stage)*1000)
  stage=time.monotonic();a=GenerateResponse.Goal();a.request_id=rid+'-ai';a.session_id='android-ros';a.text=text;a.language=lang;ar=self.call(self.ai,a);ai_ms=int((time.monotonic()-stage)*1000)
  stage=time.monotonic();t=GenerateSpeech.Goal();t.request_id=rid+'-tts';t.text=ar.answer;t.language=ar.language;t.voice='Alba MacKenna casual'
  def tts_feedback(message):
   fb=message.feedback
   if getattr(fb,'audio_chunk',None):
    print(json.dumps({'id':rid,'segment':True,'index':int(fb.chunk_index),'final':bool(fb.final_chunk),'audio':base64.b64encode(bytes(fb.audio_chunk)).decode(),'elapsed_ms':int(fb.elapsed_ms)}),flush=True)
  tr=self.call(self.tts,t,feedback=tts_feedback);tts_ms=int((time.monotonic()-stage)*1000)
  return {'id':rid,'text':text,'answer':ar.answer,'language':ar.language,'expression':ar.expression,'expression_duration_ms':1200,'audio':base64.b64encode(bytes(tr.audio)).decode(),'stt_ms':stt_ms,'ai_ms':ai_ms,'tts_ms':tts_ms,'latency_ms':int((time.monotonic()-started)*1000)}
def main():
 rclpy.init();n=Bridge()
 try:
  for line in sys.stdin:
   try: print(json.dumps(n.run(json.loads(line))),flush=True)
   except Exception as e: print(json.dumps({'error':str(e)}),flush=True)
 finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
