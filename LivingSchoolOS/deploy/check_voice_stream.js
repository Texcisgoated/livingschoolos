const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),{createRequire}=require('node:module');
const root=process.argv[2],sessionUrl=process.argv[3],WebSocket=createRequire(path.join(root,'backend/gateway.js'))('ws'),id=crypto.randomUUID();
const token=fs.readFileSync(path.join(root,'auth/app.token'),'utf8').trim();
const socket=new WebSocket(sessionUrl,{headers:{Authorization:'Bearer '+token}});
let first=false,cancelled=false,done=false,segments=0,streaming=false;
const timer=setTimeout(()=>fail('Streaming/cancellation check timed out'),80000);
function fail(message){if(done)return;done=true;clearTimeout(timer);console.error(message);process.exitCode=1;socket.terminate();}
socket.on('error',e=>fail(e.message));
socket.on('message',(data,binary)=>{
 if(binary){if(data.subarray(0,36).toString()!==id)return;if(cancelled)return fail('Audio arrived after cancellation acknowledgement');if(!first){first=true;socket.send(JSON.stringify({type:'cancel',id}));}return;}
 let m;try{m=JSON.parse(data.toString());}catch{return;}
 if(m.type==='session')socket.send(JSON.stringify({type:'chat',id,text:'Greet the class using exactly two short sentences.',audio_stream:true}));
 if(m.id!==id)return;
 if(m.type==='result'){streaming=m.audio_stream===true;}
 if(m.type==='audio.segment'){segments++;}
 if(m.type==='error')fail('Backend streaming request failed');
 if(m.type==='cancelled'){cancelled=true;setTimeout(()=>{if(done)return;if(!first||!streaming||segments<1)return fail('No sentence audio received');done=true;clearTimeout(timer);console.log(JSON.stringify({streaming:true,first_audio_received:true,cancellation_acknowledged:true,audio_after_ack:false,segments}));socket.close();},700);}
});
