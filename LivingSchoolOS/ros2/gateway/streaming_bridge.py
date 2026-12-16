#!/usr/bin/env python3
"""Experimental XiaoZhi ROS bridge with local llama.cpp token streaming.

Only the isolated XiaoZhi gateway uses this bridge. Production WSS and the
existing ROS conversation action remain unchanged.
"""
import base64, json, os, sys, time, urllib.request, rclpy
from rclpy.node import Node
from rclpy.action import ActionClient
from livingschool_interfaces.action import GenerateSpeech, Transcribe

SYSTEM = ("You are LivingSchoolOS, a playful theatrical school robot. "
          "Answer accurately, naturally and concisely in the requested language. "
          "Prefer warm Saudi/Gulf colloquial Arabic when Arabic is requested. "
          "Never claim to control physical movement. Keep most answers to one or two sentences.")

class StreamingBridge(Node):
    def __init__(self):
        super().__init__('livingschool_xiaozhi_streaming_bridge')
        self.tts=ActionClient(self,GenerateSpeech,'/livingschool/tts/generate')
        self.stt=ActionClient(self,Transcribe,'/livingschool/stt/transcribe')
        self.history={}
        self.llama_url=os.environ.get('LIVINGSCHOOL_LLAMA_URL','http://127.0.0.1:18765/v1/chat/completions')
        self.llama_token=open(os.environ.get('LIVINGSCHOOL_LLAMA_TOKEN_FILE', os.path.expanduser('~/living-school-ai/auth.token'))).read().strip()
        self.llama_http=urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def action(self, client, goal, feedback=None, timeout=120):
        if not client.wait_for_server(timeout_sec=10): raise RuntimeError('ROS action unavailable')
        f=client.send_goal_async(goal, feedback_callback=feedback) if feedback else client.send_goal_async(goal)
        rclpy.spin_until_future_complete(self,f,timeout_sec=10); handle=f.result()
        if not handle or not handle.accepted: raise RuntimeError('ROS goal rejected')
        f=handle.get_result_async();rclpy.spin_until_future_complete(self,f,timeout_sec=timeout)
        return f.result().result

    def stream_llm(self, session, text, language):
        print(json.dumps({'stage':'llm_start','session':session,'chars':len(text)}),file=sys.stderr,flush=True)
        prior=self.history.get(session,[])[-6:]
        language_name={'en':'English','ar':'Arabic','es':'Spanish','de':'German'}.get(language,'English')
        messages=[{'role':'system','content':SYSTEM+' Respond in '+language_name+'.'},*prior,{'role':'user','content':text}]
        body=json.dumps({'model':'local','messages':messages,'stream':True,'max_tokens':120,'temperature':0.35}).encode()
        req=urllib.request.Request(self.llama_url,data=body,headers={'content-type':'application/json','authorization':'Bearer '+self.llama_token},method='POST')
        answer=''; sentence=''
        with self.llama_http.open(req,timeout=45) as response:
            print(json.dumps({'stage':'llm_connected','status':response.status}),file=sys.stderr,flush=True)
            for raw in response:
                line=raw.decode(errors='ignore').strip()
                if not line.startswith('data:'): continue
                payload=line[5:].strip()
                if payload=='[DONE]': break
                try: item=json.loads(payload)
                except Exception: continue
                delta=((item.get('choices') or [{}])[0].get('delta') or {}).get('content','')
                if not delta: continue
                answer+=delta; sentence+=delta
                if sentence.rstrip().endswith(('.', '!', '?', '。', '！', '؟')):
                    yield sentence.strip(); sentence=''
        if sentence.strip(): yield sentence.strip()
        self.history[session]=(*prior,{'role':'user','content':text},{'role':'assistant','content':answer})[-6:]

    def speak_sentence(self, rid, sentence, language, index):
        goal=GenerateSpeech.Goal();goal.request_id=f'{rid}-tts-{index}';goal.text=sentence;goal.language=language;goal.voice='Alba MacKenna casual'
        started=time.monotonic()
        def feedback(message):
            fb=message.feedback
            if getattr(fb,'audio_chunk',None):
                print(json.dumps({'id':rid,'segment':True,'index':index,'final':bool(fb.final_chunk),'audio':base64.b64encode(bytes(fb.audio_chunk)).decode(),'elapsed_ms':int((time.monotonic()-started)*1000)}),flush=True)
        return self.action(self.tts,goal,feedback=feedback)

    def run(self, x):
        rid=x['id']; started=time.monotonic(); text=x.get('text',''); language=x.get('language','en')
        print(json.dumps({'stage':'run_start','id':rid,'type':x.get('type')}),file=sys.stderr,flush=True)
        if x['type']=='voice':
            goal=Transcribe.Goal();goal.request_id=rid+'-stt';goal.language=language;goal.audio=list(base64.b64decode(x['audio']))
            result=self.action(self.stt,goal);text=result.text;language=result.detected_language or language
        sentences=[]; index=0
        for sentence in self.stream_llm(x.get('session','xiaozhi'),text,language):
            print(json.dumps({'stage':'sentence','id':rid,'chars':len(sentence)}),file=sys.stderr,flush=True)
            sentences.append(sentence); self.speak_sentence(rid,sentence,language,index); index+=1
        answer=' '.join(sentences)
        print(json.dumps({'id':rid,'text':text,'answer':answer,'language':language,'expression':'happy','expression_duration_ms':1200,'audio':'','streaming_llm':True,'latency_ms':int((time.monotonic()-started)*1000)}),flush=True)

def main():
    rclpy.init(); node=StreamingBridge()
    try:
        for line in __import__('sys').stdin:
            try: node.run(json.loads(line))
            except Exception as exc: print(json.dumps({'error':str(exc)[:300]}),flush=True)
    finally: node.destroy_node();rclpy.shutdown()
if __name__=='__main__': main()
