import time,uuid
from enum import Enum
import rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from std_msgs.msg import String
from livingschool_interfaces.msg import ConversationState,ConversationResult,PresenceState
from livingschool_interfaces.action import GenerateResponse,GenerateSpeech
class State(Enum): IDLE='IDLE'; THINKING='THINKING'; SPEAKING='SPEAKING'; SEARCHING='SEARCHING'; SLEEPING='SLEEPING'; RECOVERING='RECOVERING'
class Coordinator(Node):
 def __init__(self):
  super().__init__('livingschool_interaction');self.state=State.IDLE;self.absence_started=None;self.active_request=None;self.face_present=False
  self.pub=self.create_publisher(ConversationState,'/livingschool/conversation_state',10);self.result_pub=self.create_publisher(ConversationResult,'/livingschool/conversation_result',10)
  self.ai=ActionClient(self,GenerateResponse,'/livingschool/conversation/generate');self.tts=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
  self.create_subscription(String,'/livingschool/input_text',self.input_text,10);self.create_subscription(PresenceState,'/livingschool/presence',self.presence,10);self.create_timer(.1,self.tick);self.emit()
 def emit(self):
  m=ConversationState();m.state=self.state.value;m.active=self.active_request is not None;m.monotonic_ms=int(time.monotonic()*1000);m.camera_enabled=True;m.valid_observation=self.face_present;m.face_present=self.face_present;m.searching=self.state==State.SEARCHING;m.sleeping=self.state==State.SLEEPING;m.absence_started_ms=int((self.absence_started or 0)*1000);self.pub.publish(m)
 def presence(self,msg):
  if not msg.valid_observation:return
  self.face_present=msg.face_present
  if msg.face_present:
   self.absence_started=None
   if self.state==State.SLEEPING:self.state=State.IDLE;self.emit()
  elif self.active_request is None and self.state in (State.IDLE,State.SEARCHING):
   if self.absence_started is None:self.absence_started=time.monotonic();self.state=State.SEARCHING;self.emit()
 def input_text(self,msg):
  text=msg.data.strip()
  if not text or self.active_request:return
  rid=str(uuid.uuid4());self.active_request=rid;self.state=State.THINKING;self.emit()
  if not self.ai.wait_for_server(timeout_sec=2):return self.recover('ai unavailable')
  g=GenerateResponse.Goal();g.request_id=rid;g.session_id='ros-coordinator';g.text=text;g.language='en';f=self.ai.send_goal_async(g);f.add_done_callback(lambda x:self.ai_goal(x,text,rid))
 def ai_goal(self,f,text,rid):
  if rid!=self.active_request:return
  h=f.result()
  if not h.accepted:return self.recover('ai rejected')
  self.state=State.SPEAKING;self.emit();rf=h.get_result_async();rf.add_done_callback(lambda x:self.ai_result(x,text,rid))
 def ai_result(self,f,text,rid):
  if rid!=self.active_request:return
  a=f.result().result
  if not a.accepted:return self.recover('ai failed')
  if not self.tts.wait_for_server(timeout_sec=2):return self.recover('tts unavailable')
  g=GenerateSpeech.Goal();g.request_id=rid;g.text=a.answer;g.language=a.language;g.voice='Alba MacKenna casual';tf=self.tts.send_goal_async(g);tf.add_done_callback(lambda x:self.tts_goal(x,text,a,rid))
 def tts_goal(self,f,text,a,rid):
  h=f.result()
  if not h.accepted:return self.recover('tts rejected')
  rf=h.get_result_async();rf.add_done_callback(lambda x:self.finish(x,text,a,rid))
 def finish(self,f,text,a,rid):
  if rid!=self.active_request:return
  r=f.result().result;m=ConversationResult();m.request_id=rid;m.transcript=text;m.answer=a.answer;m.language=a.language;m.expression=a.expression;m.accepted=r.accepted;m.monotonic_ms=int(time.monotonic()*1000);self.result_pub.publish(m);self.active_request=None;self.state=State.IDLE;self.emit()
 def recover(self,reason):
  self.get_logger().warning(f'coordinator recovery: {reason}');self.active_request=None;self.state=State.RECOVERING;self.emit();self.state=State.IDLE;self.emit()
 def tick(self):
  if self.state==State.SEARCHING and self.absence_started and time.monotonic()-self.absence_started>=10:self.state=State.SLEEPING;self.emit()
def main(args=None):
 rclpy.init(args=args);n=Coordinator();rclpy.spin(n);n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
