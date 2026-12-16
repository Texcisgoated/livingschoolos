import time,rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import Transcribe
class T(Node):
 def __init__(self):super().__init__('stt_action_test');self.c=ActionClient(self,Transcribe,'/livingschool/stt/transcribe')
 def run(self):
  raw=open('/tmp/ros-pocket-test.wav','rb').read(); assert self.c.wait_for_server(10)
  g=Transcribe.Goal();g.request_id='stt-'+str(time.time_ns());g.language='en';g.audio=list(raw);t=time.monotonic();f=self.c.send_goal_async(g);rclpy.spin_until_future_complete(self,f);h=f.result();assert h.accepted
  f=h.get_result_async();rclpy.spin_until_future_complete(self,f);x=f.result().result;print({'elapsed_s':time.monotonic()-t,'accepted':x.accepted,'text':x.text,'language':x.detected_language,'confidence':x.confidence})
def main():
 rclpy.init();n=T()
 try:n.run()
 finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
