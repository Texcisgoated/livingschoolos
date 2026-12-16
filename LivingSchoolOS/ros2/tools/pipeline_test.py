import time,rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import Transcribe,GenerateResponse,GenerateSpeech
class P(Node):
 def __init__(self):
  super().__init__('ros_pipeline_test');self.st=ActionClient(self,Transcribe,'/livingschool/stt/transcribe');self.ai=ActionClient(self,GenerateResponse,'/livingschool/conversation/generate');self.tt=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
 def call(self,c,g):
  f=c.send_goal_async(g);rclpy.spin_until_future_complete(self,f);h=f.result();assert h.accepted
  f=h.get_result_async();rclpy.spin_until_future_complete(self,f);return f.result().result
 def run(self):
  for c in (self.st,self.ai,self.tt): assert c.wait_for_server(15)
  audio=list(open('/tmp/stt-input.wav','rb').read());t=time.monotonic();s=Transcribe.Goal();s.request_id='pipe-stt';s.language='en';s.audio=audio;sr=self.call(self.st,s)
  a=GenerateResponse.Goal();a.request_id='pipe-ai';a.session_id='ros-pipeline';a.text=sr.text;a.language=sr.detected_language;ar=self.call(self.ai,a)
  q=GenerateSpeech.Goal();q.request_id='pipe-tts';q.text=ar.answer;q.language=ar.language;q.voice='Alba MacKenna casual';tr=self.call(self.tt,q)
  open('/tmp/ros-pipeline-response.wav','wb').write(bytes(tr.audio));print({'transcript':sr.text,'stt_confidence':sr.confidence,'answer':ar.answer,'expression':ar.expression,'wav_bytes':len(tr.audio),'total_s':time.monotonic()-t,'stt_ms':sr.elapsed_ms,'tts_first_audio_ms':tr.first_audio_ms})
def main():
 rclpy.init();n=P()
 try:n.run()
 finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
