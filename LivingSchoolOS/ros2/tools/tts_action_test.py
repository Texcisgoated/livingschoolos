import sys,time,wave
import rclpy
from rclpy.action import ActionClient
from rclpy.node import Node
from livingschool_interfaces.action import GenerateSpeech

class Test(Node):
    def __init__(self):
        super().__init__('livingschool_tts_test'); self.client=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
    def run(self,text):
        if not self.client.wait_for_server(timeout_sec=8): raise RuntimeError('action server unavailable')
        g=GenerateSpeech.Goal();g.request_id='test-'+str(time.time_ns());g.text=text;g.language='en';g.voice='Alba MacKenna casual'
        started=time.monotonic();future=self.client.send_goal_async(g);rclpy.spin_until_future_complete(self,future);handle=future.result()
        if not handle.accepted: raise RuntimeError('goal rejected')
        result_future=handle.get_result_async();rclpy.spin_until_future_complete(self,result_future);elapsed=time.monotonic()-started
        result=result_future.result().result
        print({'accepted':result.accepted,'engine':result.engine,'first_audio_ms':result.first_audio_ms,'audio_prefix':list(result.audio[:8]),'audio_len':len(result.audio)})
        if not result.accepted or bytes(result.audio[:4])!=b'RIFF': raise RuntimeError('invalid WAV result')
        raw=bytes(result.audio)
        with open('/tmp/ros-pocket-test.wav','wb') as f: f.write(raw)
        with wave.open('/tmp/ros-pocket-test.wav','rb') as f:
            assert f.getnframes()>0 and f.getframerate()>0
        print({'elapsed_s':elapsed,'first_audio_ms':result.first_audio_ms,'bytes':len(result.audio),'wav':'/tmp/ros-pocket-test.wav'})

def main():
    rclpy.init();n=Test()
    try:n.run('Hello from the LivingSchoolOS ROS 2 Pocket adapter.')
    finally:n.destroy_node();rclpy.shutdown()
if __name__=='__main__':main()
