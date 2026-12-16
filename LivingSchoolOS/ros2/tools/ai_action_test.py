import time, rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import GenerateResponse
class T(Node):
 def __init__(self): super().__init__('ai_action_test'); self.c=ActionClient(self,GenerateResponse,'/livingschool/conversation/generate')
 def run(self):
  if not self.c.wait_for_server(10): raise RuntimeError('AI action unavailable')
  g=GenerateResponse.Goal();g.request_id='ros-test-'+str(time.time_ns());g.session_id='ros-test';g.text='How are you?';g.language='en'
  t=time.monotonic(); f=self.c.send_goal_async(g);rclpy.spin_until_future_complete(self,f);h=f.result()
  if not h.accepted: raise RuntimeError('goal rejected')
  f=h.get_result_async();rclpy.spin_until_future_complete(self,f);x=f.result().result;print({'elapsed_s':time.monotonic()-t,'accepted':x.accepted,'answer':x.answer,'expression':x.expression,'language':x.language})
def main():
 rclpy.init();n=T()
 try:n.run()
 finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
