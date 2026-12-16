/* Isolated XiaoZhi-compatible ROS gateway. Production gateway is unchanged. */
const fs=require('fs'),crypto=require('crypto'),https=require('https'),{WebSocketServer}=require('/home/emivisian/living-school-ai/node_modules/ws'),{spawn}=require('child_process'),readline=require('readline');
const root='/home/emivisian/living-school-ros2';
const bridgeScript='/home/emivisian/living-school-ros2/xiaozhi-dev/gateway/streaming_bridge.py';
const token=fs.readFileSync('/home/emivisian/living-school-ai/auth/app.token','utf8').trim();
const bridge=spawn('bash',['-lc',`source /opt/ros/lyrical/setup.bash; source ${root}/install/setup.bash; exec python3 ${bridgeScript}`],{env:{...process.env}});
console.error('bridge pid='+bridge.pid+' llama='+process.env.LIVINGSCHOOL_LLAMA_URL);
bridge.stderr.on('data',x=>console.error('[xiaozhi-ros]',x.toString().trim()));
bridge.on('error',e=>console.error('[xiaozhi-ros-process-error]',e.message));
bridge.on('exit',(code,signal)=>console.error('[xiaozhi-ros-exit] code='+code+' signal='+signal));
bridge.stdin.on('error',e=>console.error('[xiaozhi-ros-stdin-error]',e.message));
const pending=new Map(), sessions=new Map();
const rl=readline.createInterface({input:bridge.stdout});
function send(ws,x){if(ws.readyState===1)ws.send(JSON.stringify(x));}
function xiaozhiEvents(ws,p,x){
  if(x.text)send(ws,{session_id:p.sessionId,type:'stt',text:x.text,language:x.language});
  if(x.answer)send(ws,{session_id:p.sessionId,type:'llm',text:x.answer,emotion:x.expression||'neutral'});
  send(ws,{session_id:p.sessionId,type:'tts',state:'start'});
  // A streamed response has already delivered every audio chunk. Never replay
  // the aggregate result audio after the stream, which caused double speech.
  const audio=Buffer.from(x.audio,'base64');
  if(audio.length && !p.streamed)ws.send(Buffer.concat([Buffer.from(p.id+'\n'),audio]));
  send(ws,{session_id:p.sessionId,type:'tts',state:'stop'});
}
rl.on('line',line=>{let x;try{x=JSON.parse(line)}catch{return}const p=pending.get(x.id);if(!p)return;
  if(x.segment){p.streamed=true;send(p.ws,{session_id:p.sessionId,type:'tts',state:'sentence_start'});p.ws.send(Buffer.concat([Buffer.from(p.id+'\n'),Buffer.from(x.audio,'base64')]));send(p.ws,{type:'audio.segment',id:p.id,index:x.index,final:x.final,engine:'pocket-tts'});return;}
  pending.delete(x.id);
  if(x.error){send(p.ws,{type:'error',id:p.id,code:'ros_request_failed',detail:x.error});return;}
  if(p.xiaozhi)xiaozhiEvents(p.ws,p,x);
  send(p.ws,{type:'result',id:p.id,kind:p.kind,latency_ms:x.latency_ms,stt_ms:x.stt_ms,ai_ms:x.ai_ms,tts_ms:x.tts_ms,text:x.text,answer:x.answer,language:x.language,expression:x.expression,expression_duration_ms:x.expression_duration_ms,audio_bytes:Buffer.from(x.audio,'base64').length});
});
const server=https.createServer({key:fs.readFileSync('/home/emivisian/living-school-ai/tls/server.key'),cert:fs.readFileSync('/home/emivisian/living-school-ai/tls/server.crt'),minVersion:'TLSv1.2'});
const wss=new WebSocketServer({noServer:true});
server.on('upgrade',(req,socket,head)=>{if(!['/session','/xiaozhi/v1/'].includes(req.url)||req.headers.authorization!=='Bearer '+token)return socket.destroy();
  wss.handleUpgrade(req,socket,head,ws=>{const sessionId=crypto.randomUUID(),st=crypto.randomBytes(32).toString('hex'),xiaozhi=req.url==='/xiaozhi/v1/';sessions.set(st,ws);console.error('xiaozhi session '+sessionId+' path='+req.url);
    send(ws,{type:'session',id:sessionId,token:st,expires_at:new Date(Date.now()+1800000).toISOString(),heartbeat_ms:20000});
    if(xiaozhi)send(ws,{type:'hello',transport:'websocket',version:1,session_id:sessionId,audio_params:{format:'wav',sample_rate:16000,channels:1}});
    ws.on('message',(raw,binary)=>{if(binary){const b=Buffer.from(raw),id=b.subarray(0,36).toString();const p=pending.get(id);if(!p)return;p.data=Buffer.concat([p.data||Buffer.alloc(0),b.subarray(37)]);bridge.stdin.write(JSON.stringify({type:'voice',id,language:p.language,audio:p.data.toString('base64')})+'\n');return;}
      let m;try{m=JSON.parse(raw.toString())}catch{return};console.error('xiaozhi message '+m.type+' '+(m.id||''));if(m.type==='ping')return send(ws,{type:'pong',at:Date.now()});if(m.type==='cancel'){pending.delete(m.id);return send(ws,{type:'cancelled',id:m.id});}
      if(m.type==='listen'||m.type==='abort'||m.type==='state')return; if(!m.id)return;
      if(m.type==='chat'){pending.set(m.id,{ws,id:m.id,kind:'chat',language:m.language||'en',xiaozhi,sessionId});console.error('bridge dispatch chat '+m.id);bridge.stdin.write(JSON.stringify({type:'chat',id:m.id,text:m.text||'',language:m.language||'en'})+'\n',()=>console.error('bridge dispatch flushed '+m.id));}
      else if(m.type==='voice'){pending.set(m.id,{ws,id:m.id,kind:'voice',data:Buffer.alloc(0),language:m.language||'en',xiaozhi,sessionId});send(ws,{type:'ready_binary',id:m.id});}
    });ws.on('close',()=>{for(const [id,p] of pending)if(p.ws===ws)pending.delete(id);sessions.delete(st);});
  });
});
server.listen(9555,'0.0.0.0',()=>console.log('isolated XiaoZhi ROS gateway listening on 9555'));
