const fs=require('fs'),crypto=require('crypto'),WebSocket=require('/home/emivisian/living-school-ai/node_modules/ws');
const token=fs.readFileSync(process.env.LIVINGSCHOOL_APP_TOKEN||'/home/emivisian/living-school-ai/auth/app.token','utf8').trim();
const audio=fs.readFileSync(process.env.LIVINGSCHOOL_AUDIO_FILE), id=crypto.randomUUID();
const ws=new WebSocket(process.env.LIVINGSCHOOL_WSS||'wss://aichat.laskify.com/session',{headers:{Authorization:'Bearer '+token},handshakeTimeout:12000}); let done=false;
function finish(x,c=0){if(done)return;done=true;process.stdout.write(JSON.stringify(x));process.exit(c)}
ws.on('error',e=>finish({error:'wss_error:'+e.message},1));
ws.on('message',(raw,binary)=>{if(binary)return;let m;try{m=JSON.parse(raw.toString())}catch{return};if(m.type==='session')ws.send(JSON.stringify({type:'transcribe',id,language:process.env.LIVINGSCHOOL_LANGUAGE||'auto'}));else if(m.type==='ready_binary'&&m.id===id){ws.send(Buffer.concat([Buffer.from(id+'\n'),audio]));}else if(m.type==='result'&&m.id===id){const v=(m.text&&typeof m.text==='object')?m.text:m;finish({text:String(v.text||''),language:v.language||m.language||'auto',confidence:Number(v.confidence||m.confidence||0)});}else if(m.type==='error'&&m.id===id)finish({error:m.code||'request_failed'},1)});
setTimeout(()=>finish({error:'wss_timeout'},1),90000);
