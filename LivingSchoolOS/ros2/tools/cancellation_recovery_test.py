import time, os, rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import GenerateResponse, Transcribe, GenerateSpeech

class Test(Node):
 def __init__(self):
  super().__init__('cancellation_recovery_test')
  self.ai=ActionClient(self,GenerateResponse,'/livingschool/conversation/generate')
  self.stt=ActionClient(self,Transcribe,'/livingschool/stt/transcribe')
  self.tts=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
  self.audio=list(open('/tmp/stt-input.wav','rb').read())
 def goal(self,client,g,delay=.08):
  f=client.send_goal_async(g);rclpy.spin_until_future_complete(self,f);h=f.result()
  if not h.accepted:return 'rejected'
  time.sleep(delay); cf=h.cancel_goal_async();rclpy.spin_until_future_complete(self,cf)
  rf=h.get_result_async();rclpy.spin_until_future_complete(self,rf)
  return str(rf.result().status)
 def recovery(self,client,g):
  f=client.send_goal_async(g);rclpy.spin_until_future_complete(self,f);h=f.result()
  if not h.accepted: raise RuntimeError('recovery goal rejected')
  rf=h.get_result_async();rclpy.spin_until_future_complete(self,rf);return rf.result().result
 def run(self):
  for c in (self.ai,self.stt,self.tts):
   if not c.wait_for_server(20):raise RuntimeError('action server unavailable')
  cancelled=[]; recovered=0; started=time.monotonic()
  cycles=int(os.environ.get('CANCEL_CYCLES','20'))
  for i in range(cycles):
   a=GenerateResponse.Goal();a.request_id=f'cancel-ai-{i}-{time.time_ns()}';a.session_id='cancel-test';a.text=('Explain this carefully in several sentences. '*20);a.language='en';cancelled.append(self.goal(self.ai,a))
   s=Transcribe.Goal();s.request_id=f'cancel-stt-{i}-{time.time_ns()}';s.language='en';s.audio=self.audio;cancelled.append(self.goal(self.stt,s))
   t=GenerateSpeech.Goal();t.request_id=f'cancel-tts-{i}-{time.time_ns()}';t.text=('This is a cancellation recovery sentence. '*30);t.language='en';t.voice='Alba MacKenna casual';cancelled.append(self.goal(self.tts,t))
   check=GenerateSpeech.Goal();check.request_id=f'recovery-{i}-{time.time_ns()}';check.text='Recovery check.';check.language='en';check.voice='Alba MacKenna casual';r=self.recovery(self.tts,check)
   if not r.accepted:raise RuntimeError(f'recovery failed at {i}')
   recovered+=1
  print({'cycles':cycles,'cancelled_statuses':cancelled[:6],'recovered_tts':recovered,'elapsed_s':round(time.monotonic()-started,2)})
def main():
 rclpy.init();n=Test()
 try:n.run()
 finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
