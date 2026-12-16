import json,os,subprocess,time,tempfile
import rclpy
from rclpy.node import Node
from rclpy.action import ActionServer,CancelResponse,GoalResponse
from livingschool_interfaces.action import Transcribe
class SttAction(Node):
 def __init__(self):
  super().__init__('livingschool_stt');self.script=os.path.join(os.path.dirname(__file__),'wss_transcribe.js');self.server=ActionServer(self,Transcribe,'/livingschool/stt/transcribe',self.execute,goal_callback=self.goal,cancel_callback=self.cancel)
 def goal(self,g): return GoalResponse.ACCEPT if g.audio else GoalResponse.REJECT
 def cancel(self,g): return CancelResponse.ACCEPT
 def execute(self,goal):
  t=time.monotonic();out=Transcribe.Result();out.accepted=False
  try:
   path=f'/tmp/livingschool-stt-{os.getpid()}-{time.time_ns()}.wav';open(path,'wb').write(bytes(goal.request.audio))
   env={**os.environ,'LIVINGSCHOOL_AUDIO_FILE':path,'LIVINGSCHOOL_LANGUAGE':goal.request.language or 'auto'}
   p=subprocess.run(['node',self.script],env=env,capture_output=True,text=True,timeout=95);os.unlink(path);data=json.loads(p.stdout or '{}')
   if p.returncode or data.get('error'):raise RuntimeError(data.get('error','stt failed'))
   out.accepted=True;out.text=data.get('text','');out.detected_language=data.get('language','auto');out.confidence=float(data.get('confidence',0));out.elapsed_ms=int((time.monotonic()-t)*1000);goal.succeed();return out
  except Exception as e:self.get_logger().error(f'stt request failed: {e}');goal.abort();return out
def main(args=None):
 rclpy.init(args=args);n=SttAction();rclpy.spin(n);n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
