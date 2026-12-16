const fs=require('fs'),WebSocket=require('/home/emivisian/living-school-ai/node_modules/ws'),crypto=require('crypto');
const key=fs.readFileSync('/home/emivisian/living-school-ai/auth/app.token','utf8').trim();
const ws=new WebSocket('wss://127.0.0.1:9555/xiaozhi/v1/',{rejectUnauthorized:false,headers:{Authorization:'Bearer '+key}});
const id=crypto.randomUUID();let gotHello=false,gotAudio=false,gotResult=false,started=Date.now(),firstAudioMs=0;
ws.on('message',(x,b)=>{if(b){gotAudio=true;if(!firstAudioMs)firstAudioMs=Date.now()-started;return;}const m=JSON.parse(x.toString());
 if(m.type==='hello'&&m.transport==='websocket'){gotHello=true;ws.send(JSON.stringify({type:'chat',id,session_id:m.session_id,text:'Say hello through the XiaoZhi ROS bridge.',language:'en'}));}
 if(m.type==='result'&&m.id===id){gotResult=true;console.log(JSON.stringify({answer:m.answer,expression:m.expression,latency_ms:m.latency_ms,stt_ms:m.stt_ms,ai_ms:m.ai_ms,tts_ms:m.tts_ms}));}
 if(m.type==='error'){console.error(JSON.stringify(m));process.exit(1);}
 if(gotHello&&gotResult&&gotAudio){console.log('first_audio_ms='+firstAudioMs);console.log('xiaozhi_ros_gateway_e2e=PASS');process.exit(0);}});
ws.on('error',e=>{console.error(e.message);process.exit(1)});
setTimeout(()=>{console.error('timeout',JSON.stringify({gotHello,gotResult,gotAudio}));process.exit(2)},120000);
