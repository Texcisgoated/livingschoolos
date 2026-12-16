# Reviewed Ubuntu voice deployment

Entry point: scripts/deploy-commentator.ps1. Uses SSH/SCP from the normal user terminal. No Windows inference is executed.

## Review guarantees

- The captured server and gateway SHA-256 values must match the live host both before preparation and immediately before switching.
- HTTP endpoint handlers, listener/TLS settings, existing model/transcription defaults and authentication/session code remain byte-identical in the staged source.
- New dependencies and model assets stay in a versioned, isolated directory. Existing credentials, release files and Cloudflare settings are not copied or edited.
- PyTorch CPU and INT8 are benchmarked serially while the current backend remains running. Actual WAV files, hardware metadata and measurements are saved.
- The INT8 adapter is original integration code using the published tensor interface. The community executable runner is not downloaded or executed.
- A provisional default requires complete short/medium/long results, first-audio within the budget, peak RSS below 4,600 MiB, and medium-sample ASR WER no greater than 0.35. Naturalness still needs listening.
- Five seconds is the default per-sentence generation budget. If neither candidate meets the gate, Piper stays the default.
- Persistent user service startup is checked against the existing lingering setting.
- Private HTTP health and authenticated secure Cloudflare WebSocket checks, real backend audio, Piper fallback and cancellation checks run before success is reported.
- A failed live switch restores only the backed-up files/drop-in and checks the original backend health. A rollback command is retained for successful deployments.

## Pending actual results

This package has not run on Ubuntu in this session. No generated sample or performance result is claimed yet. The wrapper copies actual results and WAV files to performance/ubuntu-commentator/<run-id>.

## Reviewed source diff

```diff
--- captured/server.js

+++ staged/server.js

@@ -7,5 +7,6 @@

 const { spawn } = require('node:child_process');
 const { createGateway } = require('./gateway');
-const {liveAnswer,PERSONALITY}=require('./live-context');
+const {liveAnswer,webAnswer,PERSONALITY}=require('./live-context');
+const {createSpeechBroker}=require('./speech-broker');
 const ROOT = path.resolve(__dirname, '..');
 const MODEL = path.join(ROOT, 'models');
@@ -33,12 +34,13 @@

 let lastCpus = os.cpus();
 setInterval(()=>{const now=os.cpus();let idle=0,total=0;for(let i=0;i<now.length;i++){const a=lastCpus[i].times,b=now[i].times;const d=Object.keys(b).reduce((s,k)=>s+b[k]-a[k],0);total+=d;idle+=b.idle-a.idle;}cpuPercent=total?Math.round(100*(1-idle/total)):0;lastCpus=now;},1000).unref();
-function run(cmd, args, input, timeout = 30000) {
+function run(cmd, args, input, timeout = 30000, signal) {
   return new Promise((resolve, reject) => {
     const p = spawn(cmd, args, { stdio: ['pipe','pipe','pipe'] });
     const out = [], err = [];
     const timer = setTimeout(() => p.kill('SIGKILL'), timeout);
+    const abort=()=>p.kill('SIGKILL');if(signal?.aborted)abort();else signal?.addEventListener('abort',abort,{once:true});
     p.stdout.on('data', x => out.push(x)); p.stderr.on('data', x => err.push(x));
     p.on('error', reject);
-    p.on('close', code => { clearTimeout(timer); code === 0 ? resolve(Buffer.concat(out)) : reject(new Error(Buffer.concat(err).toString().slice(-600))); });
+    p.on('close', code => { clearTimeout(timer);signal?.removeEventListener('abort',abort); code === 0 ? resolve(Buffer.concat(out)) : reject(new Error(Buffer.concat(err).toString().slice(-600))); });
     p.stdin.end(input);
   });
@@ -56,5 +58,5 @@

 async function chat(message, session='default', language='auto') {
   const prior = history.get(session) || [];
-  const live=await liveAnswer(message);
+  const live=await liveAnswer(message,{prior});
   if(live){history.set(session,[...prior,{role:'user',content:message},{role:'assistant',content:live.answer}].slice(-6));return {...live,language:languageOf(message),expression:'neutral',expression_duration_ms:1200};}
   const selected=normalizeLanguage(language)==='auto'?languageOf(message):normalizeLanguage(language);
@@ -64,5 +66,6 @@

   const r = await fetch(`http://127.0.0.1:${LLAMA_PORT}/v1/chat/completions`, {method:'POST',headers:{'content-type':'application/json','authorization':`Bearer ${TOKEN}`},body:JSON.stringify({model:'local',messages,max_tokens:80,temperature:0.5})});
   if (!r.ok) throw new Error('llama server: '+r.status);
-  const data=await r.json(); const answer=data.choices?.[0]?.message?.content?.trim() || '';
+  const data=await r.json(); let answer=data.choices?.[0]?.message?.content?.trim() || '';
+  if(/i (do not|don't) know|not sure|cannot (find|answer)|don't have (that|the) information/i.test(answer)){const online=await webAnswer(message,fetch);if(online.source)answer=online.answer;}
   history.set(session,[...prior,{role:'user',content:message},{role:'assistant',content:answer}].slice(-6));
   const expression=expressionFor(message,answer);return {answer,language:selected,usage:data.usage,expression,expression_duration_ms:expression==='neutral'?1200:2500};
@@ -81,10 +84,17 @@

 }
 function transcribeFaster(audio) { return new Promise((resolve,reject)=>{ const id=crypto.randomUUID(); whisperPending.set(id,{resolve,reject}); whisperWorker.stdin.write(JSON.stringify({id,audio:audio.toString('base64')})+'\n'); }); }
-async function tts(text,language) { const selected=normalizeLanguage(language); if(!SUPPORTED_LANGUAGES.has(selected)) throw new Error('unsupported speech language: '+String(language)); if(OMNIVOICE_URL&&selected==='en'){try{const r=await fetch(OMNIVOICE_URL+'/v1/audio/speech',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({model:'omnivoice',input:text,voice:'The Commentator',language:'English'})});if(r.ok)return Buffer.from(await r.arrayBuffer());}catch(e){console.warn('OmniVoice unavailable; using Piper fallback');}} const dir=fs.mkdtempSync(path.join(os.tmpdir(),'lsai-tts-')); try { const wav=path.join(dir,'speech.wav'); const voice=selected==='ar'?'ar_JO-kareem-low.onnx':'en_US-lessac-low.onnx'; await run(path.join(ROOT,'bin/piper/piper'),['--model',path.join(MODEL,voice),'--output_file',wav],Buffer.from(text+'\n'),30000); return fs.readFileSync(wav); } finally { fs.rmSync(dir,{recursive:true,force:true}); } }
+async function piperTTS(text,language,signal){const selected=normalizeLanguage(language);if(!SUPPORTED_LANGUAGES.has(selected))throw Error('unsupported speech language');const dir=fs.mkdtempSync(path.join(os.tmpdir(),'lsai-tts-'));try{const wav=path.join(dir,'speech.wav');const voice=selected==='ar'?'ar_JO-kareem-low.onnx':'en_US-lessac-low.onnx';await run(path.join(ROOT,'bin/piper/piper'),['--model',path.join(MODEL,voice),'--output_file',wav],Buffer.from(text+'\n'),30000,signal);return fs.readFileSync(wav);}finally{fs.rmSync(dir,{recursive:true,force:true});}}
+const speechBroker=createSpeechBroker({piper:piperTTS,url:OMNIVOICE_URL||'http://127.0.0.1:3900',primaryEnabled:process.env.OMNIVOICE_ENABLED!=='0',timeoutMs:Number(process.env.OMNIVOICE_FIRST_AUDIO_MS||5000)});
+async function tts(text,language){
+    // A single WAV remains the compatibility path. Streaming clients opt in explicitly.
+    if(language==='en'&&require('./speech-broker').splitSentences(text).length===1){for await(const segment of speechBroker.stream(text,language))return segment.wav;}
+    return piperTTS(text,language);
+}
+
 function send(res,status,obj,type='application/json') { const b=Buffer.isBuffer(obj)?obj:Buffer.from(JSON.stringify(obj)); res.writeHead(status,{'content-type':type,'content-length':b.length,'cache-control':'no-store'}); res.end(b); }
 async function body(req,limit=5*1024*1024) { let n=0, parts=[]; for await(const x of req) { n+=x.length; if(n>limit) throw new Error('body too large'); parts.push(x); } return Buffer.concat(parts); }
 function stats() { const m=process.memoryUsage(); return {uptime_seconds:process.uptime(),load_average:os.loadavg(),cpu_percent:cpuPercent,free_memory_bytes:os.freemem(),total_memory_bytes:os.totalmem(),ram_percent:Math.round(100*(1-os.freemem()/os.totalmem())),backend_rss_bytes:m.rss,queue_depth:queue.length,busy,camera_enabled:CAMERA_ENABLED,model:LLAMA_MODEL,whisper_model:WHISPER_ENGINE==='faster-whisper'?'faster-whisper-tiny-int8':WHISPER_MODEL,whisper_multilingual:true}; }
 async function detect(jpeg,id) { if(!CAMERA_ENABLED) throw new Error('camera disabled');if(Date.now()-lastVision<5000) throw new Error('throttled');lastVision=Date.now();const found=await schedule(1,async()=>JSON.parse((await run(path.join(ROOT,'.venv/bin/python'),[path.join(ROOT,'backend/detect.py')],jpeg,20000)).toString()),id);latest={time:new Date().toISOString(),objects:found.objects,latency_ms:found.latency_ms,summary:found.objects.length?'Recently seen: '+found.objects.map(x=>x.label).join(', '):'No recognized objects'};return latest;}
-const gateway=createGateway(ROOT,{chat:(message,session,id)=>schedule(5,async()=>{const response=await chat(message,session);return {...response,wav:await tts(response.answer,response.language)};},id),voice:(audio,session,id,language)=>schedule(10,async()=>{const transcript=await transcribe(audio,language);if(!transcript.text.trim())throw new Error('No speech detected');const response=await chat(transcript.text,session,transcript.language);const wav=await tts(response.answer,response.language);return {text:transcript.text,language:transcript.language,confidence:transcript.confidence,answer:response.answer,expression:response.expression,expression_duration_ms:response.expression_duration_ms,source:response.source,wav};},id),transcribe:(audio,id)=>schedule(8,()=>transcribe(audio,'auto'),id),tts:(text,language,id)=>schedule(7,()=>tts(text,language),id),vision:detect,stats,cancel,cameraEnabled:()=>CAMERA_ENABLED,cameraConfig:(x)=>{cameraConfig={enabled:x.enabled!==false,fps:Math.max(1,Math.min(10,Number(x.fps)||5)),resolution:['160x120','320x240','640x480'].includes(x.resolution)?x.resolution:'320x240'};return cameraConfig;}});
+const gateway=createGateway(ROOT,{chat:(message,session,id,streaming)=>schedule(5,async()=>{const response=await chat(message,session);return streaming?{...response,speech:response.answer}:{...response,wav:await tts(response.answer,response.language)};},id),voice:(audio,session,id,language,streaming)=>schedule(10,async()=>{const transcript=await transcribe(audio,language);if(!transcript.text.trim())throw new Error('No speech detected');const response=await chat(transcript.text,session,transcript.language);const wav=streaming?null:await tts(response.answer,response.language);return {...(streaming?{speech:response.answer}:{wav}),text:transcript.text,language:transcript.language,confidence:transcript.confidence,answer:response.answer,expression:response.expression,expression_duration_ms:response.expression_duration_ms,source:response.source};},id),transcribe:(audio,id)=>schedule(8,()=>transcribe(audio,'auto'),id),tts:(text,language,id)=>schedule(7,()=>tts(text,language),id),speech:(text,language,options)=>speechBroker.stream(text,language,options),vision:detect,stats,cancel,cameraEnabled:()=>CAMERA_ENABLED,cameraConfig:(x)=>{cameraConfig={enabled:x.enabled!==false,fps:Math.max(1,Math.min(10,Number(x.fps)||5)),resolution:['160x120','320x240','640x480'].includes(x.resolution)?x.resolution:'320x240'};return cameraConfig;}});
 const server=http.createServer(async(req,res)=>{ try {
   const url=new URL(req.url,'http://localhost');
--- captured/gateway.js

+++ staged/gateway.js

@@ -52,5 +52,5 @@

       ws.on('pong',()=>{client.alive=true});
       ws.on('message',(raw,binary)=>onMessage(client,raw,binary));
-      ws.on('close',()=>{clients.delete(client);sessions.delete(sessionToken);for(const p of client.pending.values())p.cancelled=true;});
+      ws.on('close',()=>{clients.delete(client);sessions.delete(sessionToken);for(const p of client.pending.values()){p.cancelled=true;p.controller?.abort();}});
     });
   }
@@ -71,5 +71,5 @@

     let msg;try{msg=JSON.parse(raw.toString())}catch{return send(ws,{type:'error',code:'bad_json'})}
     if(msg.type==='ping') return send(ws,{type:'pong',at:Date.now()});
-    if(msg.type==='cancel') { const p=pending.get(msg.id);if(p){p.cancelled=true;pending.delete(msg.id)} actions.cancel(msg.id);return send(ws,{type:'cancelled',id:msg.id}); }
+    if(msg.type==='cancel') { const p=pending.get(msg.id);if(p){p.cancelled=true;p.controller?.abort();pending.delete(msg.id)} actions.cancel(msg.id);return send(ws,{type:'cancelled',id:msg.id}); }
     if(msg.type==='voice.start'){if(typeof msg.id!=='string'||!/^[0-9a-f-]{36}$/.test(msg.id))return send(ws,{type:'error',code:'bad_id'});if(pending.size>=8)return send(ws,{type:'error',id:msg.id,code:'queue_full'});pending.set(msg.id,{type:'voice.stream',cancelled:false,started:Date.now(),language:msg.language,chunks:[]});return send(ws,{type:'voice.started',id:msg.id});}
     if(msg.type==='voice.end'){const p=pending.get(msg.id);if(!p||p.type!=='voice.stream')return send(ws,{type:'error',id:msg.id,code:'unknown_stream'});pending.delete(msg.id);return execute(client,msg.id,'voice.stream',p,Buffer.concat(p.chunks));}
@@ -79,15 +79,15 @@

     if(typeof msg.id!=='string'||!/^[0-9a-f-]{36}$/.test(msg.id)) return send(ws,{type:'error',code:'bad_id'});
     if(pending.size>=8) return send(ws,{type:'error',id:msg.id,code:'queue_full'});
-    if(['voice','transcribe','vision'].includes(msg.type)) { pending.set(msg.id,{type:msg.type,cancelled:false,started:Date.now(),language:msg.language});return send(ws,{type:'ready_binary',id:msg.id}); }
+    if(['voice','transcribe','vision'].includes(msg.type)) { pending.set(msg.id,{type:msg.type,cancelled:false,started:Date.now(),language:msg.language,audio_stream:msg.audio_stream===true});return send(ws,{type:'ready_binary',id:msg.id}); }
     if(['chat','tts','stats','status'].includes(msg.type)) return execute(client,msg.id,msg.type,msg,null);
     send(ws,{type:'error',id:msg.id,code:'unknown_type'});
   }
   async function execute(client,id,type,meta,payload) {
-    const p=meta||{cancelled:false};
+    const p=meta||{cancelled:false};p.controller=new AbortController();client.pending.set(id,p);
     const start=Date.now();
     try {
       let result;
-      if(type==='chat') result=await actions.chat(String(meta.text||'').slice(0,1000),client.session.id,id);
-      else if(type==='voice'||type==='voice.stream') result=await actions.voice(type==='voice.stream'?pcm16MonoWav(payload):payload,client.session.id,id,meta.language);
+      if(type==='chat') result=await actions.chat(String(meta.text||'').slice(0,1000),client.session.id,id,meta.audio_stream===true);
+      else if(type==='voice'||type==='voice.stream') result=await actions.voice(type==='voice.stream'?pcm16MonoWav(payload):payload,client.session.id,id,meta.language,meta.audio_stream===true);
       else if(type==='transcribe') result={text:await actions.transcribe(payload,id)};
       else if(type==='tts') result={wav:await actions.tts(String(meta.text||'').slice(0,300),meta.language,id)};
@@ -96,7 +96,14 @@

       else result={connected:true,camera_enabled:actions.cameraEnabled(),model:'Qwen2.5-0.5B-Instruct'};
       if(p.cancelled||client.ws.readyState!==1) return;
-      if(result?.wav) { const {wav,...rest}=result; send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...rest,audio_bytes:wav.length}); client.ws.send(Buffer.concat([Buffer.from(id+'\n'),wav]),{binary:true}); }
+      if(result?.speech&&meta.audio_stream===true&&actions.speech){
+        const {speech,...rest}=result;send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...rest,audio_stream:true});
+        for await(const segment of actions.speech(speech,result.language,{id,signal:p.controller.signal})){
+          if(p.cancelled||client.ws.readyState!==1)break;
+          send(client.ws,{type:'audio.segment',id,index:segment.index,final:segment.final,engine:segment.engine});
+          client.ws.send(Buffer.concat([Buffer.from(id+'\n'),segment.wav]),{binary:true});
+        }
+      }else if(result?.wav) { const {wav,...rest}=result; send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...rest,audio_bytes:wav.length}); client.ws.send(Buffer.concat([Buffer.from(id+'\n'),wav]),{binary:true}); }
       else send(client.ws,{type:'result',id,kind:type,latency_ms:Date.now()-start,...result});
-    } catch(e) { if(!p.cancelled)send(client.ws,{type:'error',id,code:'request_failed'}); }
+    } catch(e) { if(!p.cancelled)send(client.ws,{type:'error',id,code:'request_failed'}); } finally {if(client.pending.get(id)===p)client.pending.delete(id);}
   }
   const timer=setInterval(()=>{for(const c of clients){if(Date.now()>c.session.expires||!equal(c.session.key,key('app'))) {revoke(c.session.token);continue;} if(!c.alive){c.ws.terminate();continue;} c.alive=false;try{c.ws.ping()}catch{}}},20000);
```