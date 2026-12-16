const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { WebSocketServer } = require('ws');

function pcm16MonoWav(pcm, sampleRate=16000) {
  const out=Buffer.alloc(44+pcm.length);
  out.write('RIFF',0);out.writeUInt32LE(36+pcm.length,4);out.write('WAVE',8);
  out.write('fmt ',12);out.writeUInt32LE(16,16);out.writeUInt16LE(1,20);out.writeUInt16LE(1,22);
  out.writeUInt32LE(sampleRate,24);out.writeUInt32LE(sampleRate*2,28);out.writeUInt16LE(2,32);out.writeUInt16LE(16,34);
  out.write('data',36);out.writeUInt32LE(pcm.length,40);pcm.copy(out,44);return out;
}

function createGateway(root, actions) {
  const keys = {
    app: path.join(root, 'auth/app.token'),
    camera: path.join(root, 'auth/camera.token'),
    legacy: path.join(root, 'auth.token')
  };
  const sessions = new Map();
  const clients = new Set();
  const wss = new WebSocketServer({noServer:true,maxPayload:1024*1024+64,perMessageDeflate:false,clientTracking:false});
  const TTL = Number(process.env.SESSION_TTL_MS || 30*60*1000);
  function equal(a,b) { if(typeof a!=='string'||typeof b!=='string') return false; const x=Buffer.from(a),y=Buffer.from(b); return x.length===y.length && crypto.timingSafeEqual(x,y); }
  function key(kind) { return fs.readFileSync(keys[kind],'utf8').trim(); }
  function notFound(res) { res.writeHead(404,{'content-type':'text/plain; charset=utf-8','cache-control':'no-store','content-length':'9'}); res.end('Not Found'); }
  function scope(req, pathname) {
    const auth=req.headers.authorization || '';
    const peer=req.socket.remoteAddress;
    if ((peer==='127.0.0.1'||peer==='::1') && equal(auth,`Bearer ${key('legacy')}`)) return 'admin';
    if (equal(auth,`Bearer ${key('camera')}`) && (pathname==='/camera/frame'||pathname==='/camera/config'||pathname==='/vision/events')) return 'camera';
    if (auth.startsWith('Session ')) {
      const id=auth.slice(8),session=sessions.get(id);
      if(session && session.expires>Date.now() && equal(session.key,key('app'))) return 'app';
    }
    return null;
  }
  function send(ws,obj) { if(ws.readyState===1) ws.send(JSON.stringify(obj)); }
  function broadcast(obj) { for(const c of clients) if(c.authenticated) send(c.ws,obj); }
  function broadcastFrame(jpeg) { for(const c of clients) if(c.authenticated && c.preview && c.ws.readyState===1 && c.ws.bufferedAmount<512*1024) c.ws.send(Buffer.concat([Buffer.from('CAMERA_FRAME\n'),jpeg]),{binary:true}); }
  function revoke(id) { const s=sessions.get(id); if(s) { sessions.delete(id); try{s.ws.close(4003,'revoked')}catch{} } }
  function upgrade(req,socket,head) {
    const fail=()=>{try{socket.end('HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\nContent-Length: 9\r\nConnection: close\r\n\r\nNot Found')}catch{socket.destroy()}};
    let url; try{url=new URL(req.url,'https://localhost')}catch{return fail()}
    if(url.pathname!=='/session'||!equal(req.headers.authorization,`Bearer ${key('app')}`)) return fail();
    wss.handleUpgrade(req,socket,head,ws=>{
      const id=crypto.randomUUID(),sessionToken=crypto.randomBytes(32).toString('hex');
      const session={id,token:sessionToken,key:key('app'),expires:Date.now()+TTL,ws};
      sessions.set(sessionToken,session);
      const client={ws,authenticated:true,preview:false,pending:new Map(),windowStart:Date.now(),count:0,alive:true,session}; clients.add(client);
      send(ws,{type:'session',id,token:sessionToken,expires_at:new Date(session.expires).toISOString(),heartbeat_ms:20000});
      ws.on('pong',()=>{client.alive=true});
      ws.on('message',(raw,binary)=>onMessage(client,raw,binary));
      ws.on('close',()=>{clients.delete(client);sessions.delete(sessionToken);for(const p of client.pending.values()){p.cancelled=true;p.controller?.abort();}});
    });
  }
  async function onMessage(client,raw,binary) {
    const {ws,session,pending}=client;
    if(Date.now()>session.expires || !equal(session.key,key('app'))) return revoke(session.token);
    if(Date.now()-client.windowStart>10000){client.windowStart=Date.now();client.count=0}
    if(++client.count>40) return ws.close(4008,'rate limit');
    if(binary) {
      if(raw.length>41&&raw[36]===10&&raw.subarray(37,41).toString('ascii')==='PCM\n'){const id=raw.subarray(0,36).toString('ascii'),p=pending.get(id);if(!p||p.type!=='voice.stream')return send(ws,{type:'error',id,code:'unexpected_stream'});p.chunks.push(raw.subarray(41));return;}
      if(raw.length<37||raw[36]!==10) return send(ws,{type:'error',code:'bad_binary'});
      const id=raw.subarray(0,36).toString('ascii'),p=pending.get(id);
      if(!p||!['voice','transcribe','vision'].includes(p.type)) return send(ws,{type:'error',id,code:'unexpected_binary'});
      pending.delete(id);
      if(raw.length>1024*1024+37) return send(ws,{type:'error',id,code:'too_large'});
      return execute(client,id,p.type,p,raw.subarray(37));
    }
    let msg;try{msg=JSON.parse(raw.toString())}catch{return send(ws,{type:'error',code:'bad_json'})}
    if(msg.type==='ping') return send(ws,{type:'pong',at:Date.now()});
    if(msg.type==='cancel') { const p=pending.get(msg.id);if(p){p.cancelled=true;p.controller?.abort();pending.delete(msg.id)} actions.cancel(msg.id);return send(ws,{type:'cancelled',id:msg.id}); }
    if(msg.type==='voice.start'){if(typeof msg.id!=='string'||!/^[0-9a-f-]{36}$/.test(msg.id))return send(ws,{type:'error',code:'bad_id'});if(pending.size>=8)return send(ws,{type:'error',id:msg.id,code:'queue_full'});pending.set(msg.id,{type:'voice.stream',cancelled:false,started:Date.now(),language:msg.language,chunks:[]});return send(ws,{type:'voice.started',id:msg.id});}
    if(msg.type==='voice.end'){const p=pending.get(msg.id);if(!p||p.type!=='voice.stream')return send(ws,{type:'error',id:msg.id,code:'unknown_stream'});pending.delete(msg.id);return execute(client,msg.id,'voice.stream',p,Buffer.concat(p.chunks));}
    if(msg.type==='camera.subscribe'){client.preview=!!msg.enabled;return send(ws,{type:'camera.subscription',enabled:client.preview});}
    if(msg.type==='camera.config'){const config=actions.cameraConfig(msg);return send(ws,{type:'camera.config',...config});}
    if(msg.type==='husky' || msg.type==='telemetry') { if(JSON.stringify(msg).length>4096)return send(ws,{type:'error',code:'too_large'}); broadcast({type:msg.type,data:msg.data||{},at:Date.now()});return; }
    if(typeof msg.id!=='string'||!/^[0-9a-f-]{36}$/.test(msg.id)) return send(ws,{type:'error',code:'bad_id'});
    if(pending.size>=8) return send(ws,{type:'error',id:msg.id,code:'queue_full'});
    if(['voice','transcribe','vision'].includes(msg.type)) { pending.set(msg.id,{type:msg.type,cancelled:false,started:Date.now(),language:msg.language,audio_stream:msg.audio_stream===true});return send(ws,{type:'ready_binary',id:msg.id}); }
    if(['chat','tts','stats','status'].includes(msg.type)) return execute(client,msg.id,msg.type,msg,null);
    send(ws,{type:'error',id:msg.id,code:'unknown_type'});
  }
  async function execute(client,id,type,meta,payload) {
    const p=meta||{cancelled:false};p.controller=new AbortController();client.pending.set(id,p);
    const start=Date.now();
    try {
      let result;
      if(type==='chat') result=await actions.chat(String(meta.text||'').slice(0,1000),client.session.id,id,meta.audio_stream===true);
      else if(type==='voice'||type==='voice.stream') result=await actions.voice(type==='voice.stream'?pcm16MonoWav(payload):payload,client.session.id,id,meta.language,meta.audio_stream===true);
      else if(type==='transcribe') result={text:await actions.transcribe(payload,id)};
      else if(type==='tts') result={wav:await actions.tts(String(meta.text||'').slice(0,300),meta.language,id)};
      else if(type==='vision') result=await actions.vision(payload,id);
      else if(type==='stats') result=actions.stats();
      else result={connected:true,camera_enabled:actions.cameraEnabled(),model:'Qwen2.5-0.5B-Instruct'};
      if(p.cancelled||client.ws.readyState!==1) return;
      if(result?.speech&&meta.audio_stream===true&&actions.speech){
        const {speech,...rest}=result;send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...rest,audio_stream:true});
        for await(const segment of actions.speech(speech,result.language,{id,signal:p.controller.signal})){
          if(p.cancelled||client.ws.readyState!==1)break;
          send(client.ws,{type:'audio.segment',id,index:segment.index,final:segment.final,engine:segment.engine});
          client.ws.send(Buffer.concat([Buffer.from(id+'\n'),segment.wav]),{binary:true});
        }
      }else if(result?.wav) { const {wav,...rest}=result; send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...rest,audio_bytes:wav.length}); client.ws.send(Buffer.concat([Buffer.from(id+'\n'),wav]),{binary:true}); }
      else send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...result});
    } catch(e) { if(!p.cancelled)send(client.ws,{type:'error',id,code:'request_failed'}); } finally {if(client.pending.get(id)===p)client.pending.delete(id);}
  }
  const timer=setInterval(()=>{for(const c of clients){if(Date.now()>c.session.expires||!equal(c.session.key,key('app'))) {revoke(c.session.token);continue;} if(!c.alive){c.ws.terminate();continue;} c.alive=false;try{c.ws.ping()}catch{}}},20000);
  timer.unref();
  return {scope,notFound,upgrade,broadcast,broadcastFrame,revoke,sessions};
}
module.exports={createGateway};
