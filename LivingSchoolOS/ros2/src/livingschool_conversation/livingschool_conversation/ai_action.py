import json, os, time, subprocess
import rclpy
from rclpy.node import Node
from rclpy.action import ActionServer, CancelResponse, GoalResponse
from livingschool_interfaces.action import GenerateResponse

class AiAction(Node):
    def __init__(self):
        super().__init__('livingschool_conversation')
        self.script=os.path.join(os.path.dirname(__file__),'wss_chat.js')
        self.active={};self.server=ActionServer(self,GenerateResponse,'/livingschool/conversation/generate',self.execute,goal_callback=self.goal,cancel_callback=self.cancel)
    def goal(self,g): return GoalResponse.ACCEPT if g.text.strip() else GoalResponse.REJECT
    def cancel(self,g):
        p=self.active.get(bytes(g.goal_id.uuid))
        if p:p.terminate()
        return CancelResponse.ACCEPT
    def execute(self,goal):
        started=time.monotonic(); req=goal.request; out=GenerateResponse.Result(); out.accepted=False
        try:
            env={**os.environ,'LIVINGSCHOOL_TEXT':req.text}
            p=subprocess.Popen(['node',self.script],env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
            self.active[bytes(goal.goal_id.uuid)]=p
            deadline=time.monotonic()+95
            while p.poll() is None:
                if goal.is_cancel_requested:p.terminate();goal.canceled();return out
                if time.monotonic()>deadline:p.kill();raise TimeoutError('WSS request timeout')
                time.sleep(.02)
            data=json.loads((p.stdout.read() if p.stdout else '') or '{}')
            if p.returncode is None:p.kill()
            if p.returncode or data.get('error'): raise RuntimeError(data.get('error','wss request failed'))
            if goal.is_cancel_requested: goal.canceled(); return out
            out.accepted=True; out.answer=str(data.get('answer','')); out.expression=str(data.get('expression','neutral')); out.language=str(data.get('language',req.language or 'en'))
            fb=GenerateResponse.Feedback(); fb.state='READY'; fb.partial_text=str(data.get('answer',data.get('text',''))); fb.elapsed_ms=int((time.monotonic()-started)*1000); goal.publish_feedback(fb)
            goal.succeed(); return out
        except Exception as exc:
            self.get_logger().error(f'ai request failed: {exc}'); goal.abort(); return out
        finally:self.active.pop(bytes(goal.goal_id.uuid),None)
def main(args=None):
    rclpy.init(args=args); n=AiAction(); rclpy.spin(n); n.destroy_node(); rclpy.shutdown()
if __name__=='__main__': main()
