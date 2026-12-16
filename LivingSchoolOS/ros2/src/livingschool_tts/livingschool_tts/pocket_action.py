import os, time, urllib.request, urllib.error, json
import rclpy
from rclpy.node import Node
from rclpy.action import ActionServer, CancelResponse, GoalResponse
from livingschool_interfaces.action import GenerateSpeech

class PocketAction(Node):
    def __init__(self):
        super().__init__('livingschool_tts')
        self.url=os.environ.get('LIVINGSCHOOL_POCKET_URL','http://127.0.0.1:3911/v1/audio/speech')
        self.stream_url=self.url+'/stream'
        self.cancel_url=self.url.rsplit('/',1)[0]+'/cancel'; self.active={}
        self.server=ActionServer(self,GenerateSpeech,'/livingschool/tts/generate',self.execute,goal_callback=self.goal,handle_accepted_callback=self.accept,cancel_callback=self.cancel)
    def goal(self,goal):
        if not goal.text.strip(): return GoalResponse.REJECT
        if goal.language.lower() not in ('en','english'): return GoalResponse.REJECT
        return GoalResponse.ACCEPT
    def cancel(self,goal):
        request_id=self.active.get(bytes(goal.goal_id.uuid))
        if request_id:
            try:
                body=json.dumps({'id':request_id}).encode(); req=urllib.request.Request(self.cancel_url,data=body,headers={'content-type':'application/json'},method='POST')
                urllib.request.urlopen(req,timeout=1).read()
            except Exception: pass
        return CancelResponse.ACCEPT
    def accept(self,goal): goal.execute()
    def execute(self,goal):
        started=time.monotonic(); req=goal.request
        key=bytes(goal.goal_id.uuid); request_id=req.request_id or ('ros-'+str(time.time_ns())); self.active[key]=request_id
        result=GenerateSpeech.Result(); result.accepted=False; result.engine='pocket-tts'
        feedback=GenerateSpeech.Feedback(); feedback.state='GENERATING'; feedback.progress=0.0
        goal.publish_feedback(feedback)
        # The resident worker uses the production OpenAI-compatible schema.
        # Keep the ROS-facing Alba label, but map it to the installed preset.
        body=json.dumps({'input':req.text,'language':'English','voice':'The Commentator',
                         'id':request_id}).encode()
        try:
            r=urllib.request.Request(self.stream_url,data=body,headers={'content-type':'application/json'},method='POST')
            with urllib.request.urlopen(r,timeout=30) as response:
                chunks=[]; index=0
                for line in response:
                    if goal.is_cancel_requested: goal.canceled(); return result
                    item=json.loads(line.decode())
                    if item.get('error'): raise RuntimeError(item['error'])
                    chunk=__import__('base64').b64decode(item['wav'])
                    chunks.append(chunk)
                    feedback.state='AUDIO'; feedback.progress=0.0 if not item.get('final') else 1.0; feedback.elapsed_ms=int((time.monotonic()-started)*1000); feedback.audio_chunk=list(chunk); feedback.chunk_index=int(item.get('index',index)); feedback.final_chunk=bool(item.get('final')); goal.publish_feedback(feedback); index+=1
                audio=b''.join(chunks)
            if goal.is_cancel_requested:
                goal.canceled(); return result
            result.accepted=True; result.first_audio_ms=int((time.monotonic()-started)*1000); result.engine='pocket-tts'
            result.audio=list(audio)
            feedback.state='READY'; feedback.progress=1.0; feedback.elapsed_ms=result.first_audio_ms; goal.publish_feedback(feedback)
            goal.succeed(); return result
        except Exception as exc:
            self.get_logger().error(f'tts request failed: {exc}')
            result.engine='pocket-tts:error'; goal.abort(); return result
        finally:self.active.pop(key,None)

def main(args=None):
    rclpy.init(args=args); node=PocketAction(); rclpy.spin(node); node.destroy_node(); rclpy.shutdown()

if __name__=='__main__': main()
