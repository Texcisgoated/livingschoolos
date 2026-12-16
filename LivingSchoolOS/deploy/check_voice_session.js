// Run only on Ubuntu against the existing backend; credentials stay in process memory.
const fs=require('node:fs'),path=require('node:path'),{createRequire}=require('node:module');
const root=process.argv[2],url=process.argv[3];
const WebSocket=createRequire(path.join(root,'backend/gateway.js'))('ws');
const token=fs.readFileSync(path.join(root,'auth/app.token'),'utf8').trim();
const socket=new WebSocket(url,{headers:{Authorization:'Bearer '+token},handshakeTimeout:10000});
const timer=setTimeout(()=>{socket.terminate();console.error('session handshake timed out');process.exitCode=1;},15000);
socket.on('message',data=>{try{const message=JSON.parse(data.toString());if(message.type==='session'){clearTimeout(timer);console.log(JSON.stringify({ok:true,url,authenticated:true}));socket.close();}}catch{}});
socket.on('error',error=>{clearTimeout(timer);console.error(error.message);process.exitCode=1;});
