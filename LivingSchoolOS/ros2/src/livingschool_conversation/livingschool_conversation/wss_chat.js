const fs=require('fs'),crypto=require('crypto'),WebSocket=require('/home/emivisian/living-school-ai/node_modules/ws');
const token=fs.readFileSync(process.env.LIVINGSCHOOL_APP_TOKEN||'/home/emivisian/living-school-ai/auth/app.token','utf8').trim();
const ws=new WebSocket(process.env.LIVINGSCHOOL_WSS||'wss://aichat.laskify.com/session',{headers:{Authorization:'Bearer '+token},handshakeTimeout:12000});
const id=crypto.randomUUID(); let done=false;
function finish(x,code=0){if(done)return;done=true;process.stdout.write(JSON.stringify(x));process.exit(code)}
ws.on('error',e=>finish({error:'wss_error:'+e.message},1));
ws.on('message',(raw,binary)=>{
 if(binary)return;
 let m;try{m=JSON.parse(raw.toString())}catch{return}
 if(m.type==='session'){ws.send(JSON.stringify({type:'chat',id,text:process.env.LIVINGSCHOOL_TEXT,audio_stream:false}));return}
 if(m.type==='result'&&m.id===id){finish({answer:m.answer||'',expression:m.expression||'neutral',language:m.language||'en',latency_ms:m.latency_ms||0});ws.close();}
 if(m.type==='error'&&m.id===id)finish({error:m.code||'request_failed'},1);
});
setTimeout(()=>finish({error:'wss_timeout'},1),90000);
