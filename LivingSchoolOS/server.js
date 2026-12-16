const http = require('node:http');
const https = require('node:https');
const fs = require('node:fs');
const crypto = require('node:crypto');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { createGateway } = require('./gateway');
const {liveAnswer,webAnswer,PERSONALITY}=require('./live-context');
const {createSpeechBroker}=require('./speech-broker');
const ROOT = path.resolve(__dirname, '..');
const MODEL = path.join(ROOT, 'models');
const BIN = path.join(ROOT, 'src');
const TOKEN = fs.readFileSync(path.join(ROOT, 'auth.token'), 'utf8').trim();
const PORT = Number(process.env.PORT || 8765);
const LAN_BIND = process.env.LAN_BIND;
const CAMERA_ENABLED = process.env.CAMERA_ENABLED === '1';
const LLAMA_PORT = 18765;
const WHISPER_MODEL = process.env.WHISPER_MODEL || 'ggml-base.bin';
const LLAMA_MODEL = process.env.LLAMA_MODEL || 'qwen2.5-1.5b-instruct-q4_k_m.gguf';
const WHISPER_ENGINE = process.env.WHISPER_ENGINE || 'whisper.cpp';
const OMNIVOICE_URL = process.env.OMNIVOICE_URL || '';
const GPU_LLM_RAW = (process.env.GPU_LLM_URL || '').trim();
const GPU_LLM_URL = GPU_LLM_RAW ? (GPU_LLM_RAW.endsWith('/v1/chat/completions') ? GPU_LLM_RAW : GPU_LLM_RAW.replace(/\/+$/, '') + '/v1/chat/completions') : '';
const GPU_LLM_TOKEN_FILE = (process.env.GPU_LLM_TOKEN_FILE || '').trim();
const GPU_LLM_TOKEN = (process.env.GPU_LLM_TOKEN || (GPU_LLM_TOKEN_FILE && fs.existsSync(GPU_LLM_TOKEN_FILE) ? fs.readFileSync(GPU_LLM_TOKEN_FILE, 'utf8').trim() : TOKEN)).trim();
const GPU_LLM_MODEL = process.env.GPU_LLM_MODEL || 'Qwen3-4B-Q4_K_M.gguf';
const GPU_LLM_TIMEOUT_MS = Number(process.env.GPU_LLM_TIMEOUT_MS || 12000);
let gpuCooldownUntil = 0;
let lastLlmBackend = 'ubuntu-cpu';
let llama, whisperWorker;
const whisperPending = new Map();
let stopping = false;
let latest = null;
let lastVision = 0;
let lastFrameAt = 0;
let cameraConfig = {enabled:true,fps:5,resolution:'320x240'};
const history = new Map();
const queue = [];
let busy = false;
let cpuPercent = 0;
let lastCpus = os.cpus();
setInterval(()=>{const now=os.cpus();let idle=0,total=0;for(let i=0;i<now.length;i++){const a=lastCpus[i].times,b=now[i].times;const d=Object.keys(b).reduce((s,k)=>s+b[k]-a[k],0);total+=d;idle+=b.idle-a.idle;}cpuPercent=total?Math.round(100*(1-idle/total)):0;lastCpus=now;},1000).unref();
function run(cmd, args, input, timeout = 30000, signal) {
  return new Promise((resolve, reject) => {
    const p = spawn(cmd, args, { stdio: ['pipe','pipe','pipe'] });
    const out = [], err = [];
    const timer = setTimeout(() => p.kill('SIGKILL'), timeout);
    const abort=()=>p.kill('SIGKILL');if(signal?.aborted)abort();else signal?.addEventListener('abort',abort,{once:true});
    p.stdout.on('data', x => out.push(x)); p.stderr.on('data', x => err.push(x));
    p.on('error', reject);
    p.on('close', code => { clearTimeout(timer);signal?.removeEventListener('abort',abort); code === 0 ? resolve(Buffer.concat(out)) : reject(new Error(Buffer.concat(err).toString().slice(-600))); });
    p.stdin.end(input);
  });
}
function schedule(priority, job, id) {
  return new Promise((resolve,reject) => { if(queue.length>=16) return reject(new Error('queue full')); queue.push({priority,job,resolve,reject,id}); queue.sort((a,b) => b.priority-a.priority); drain(); });
}
function cancel(id) { const index=queue.findIndex(x=>x.id===id);if(index>=0){const [x]=queue.splice(index,1);x.reject(new Error('cancelled'));} }
async function drain() { if (busy || !queue.length) return; busy=true; const x=queue.shift(); try { x.resolve(await x.job()); } catch(e) { x.reject(e); } busy=false; setImmediate(drain); }
const SUPPORTED_LANGUAGES = new Set(['en','es','ar','de']);
function normalizeLanguage(language) { const value=String(language||'auto').toLowerCase().split(/[-_]/)[0]; return value==='auto'||SUPPORTED_LANGUAGES.has(value)?value:'auto'; }
function languageOf(text) {
  if(/[\u0600-\u06ff]/.test(text)) return 'ar';
  if(/[äöüß]/i.test(text)||/\b(der|die|das|und|nicht|bitte|sprich|deutsch)\b/i.test(text)) return 'de';
  if(/[¿¡]/.test(text)||/\b(el|la|los|las|que|hola|habla|español|gracias)\b/i.test(text)) return 'es';
  return 'en';
}
const EXPRESSIONS=new Set(['neutral','happy','smile','laugh','confused','surprised','curious','tired','angry','wink','blink','thinking']);
function expressionFor(message,answer){const s=(String(message||'')+' '+String(answer||'')).toLowerCase();let e='neutral';if(/\b(laugh|laughed|funny|joke|hilarious)\b/.test(s))e='laugh';else if(/\b(confus|unclear|puzzl|doesn.t make sense)\b/.test(s))e='confused';else if(/\b(surpris|amazing|exciting|wow)\b/.test(s))e='surprised';else if(/\b(smile|smirk|happy|glad|welcome|hello|greeting)\b/.test(s))e='happy';else if(/\b(wink)\b/.test(s))e='wink';else if(/\b(curious|interesting|wonder)\b/.test(s))e='curious';else if(/\b(difficult|hard question|think)\b/.test(s))e='thinking';return EXPRESSIONS.has(e)?e:'neutral';}
function postJsonDirect(urlStr, headers, payload, timeoutMs) {
  return new Promise((resolve, reject) => {
    const u = new URL(urlStr);
    const mod = u.protocol === 'https:' ? https : http;
    const raw = Buffer.from(JSON.stringify(payload), 'utf8');
    const req = mod.request({
      hostname: u.hostname,
      port: u.port || (u.protocol === 'https:' ? 443 : 80),
      path: u.pathname + u.search,
      method: 'POST',
      headers: { ...headers, 'content-type': 'application/json', 'content-length': raw.length },
      timeout: timeoutMs
    }, res => {
      const chunks = [];
      res.on('data', c => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        if (res.statusCode < 200 || res.statusCode >= 300) return reject(new Error('HTTP ' + res.statusCode + ': ' + text.slice(0, 160)));
        try { resolve(JSON.parse(text)); } catch (err) { reject(err); }
      });
    });
    req.on('timeout', () => { req.destroy(new Error('timeout after ' + timeoutMs + 'ms')); });
    req.on('error', reject);
    req.end(raw);
  });
}
async function requestCompletion(messages) {
  if (GPU_LLM_URL && Date.now() >= gpuCooldownUntil) {
    try {
      const data = await postJsonDirect(
        GPU_LLM_URL,
        GPU_LLM_TOKEN ? { authorization: `Bearer ${GPU_LLM_TOKEN}` } : {},
        { model: GPU_LLM_MODEL, messages, max_tokens: 96, temperature: 0.5, stream: false, chat_template_kwargs: { enable_thinking: false } },
        GPU_LLM_TIMEOUT_MS
      );
      lastLlmBackend = 'gpu-rtx5060';
      return data;
    } catch (err) {
      gpuCooldownUntil = Date.now() + 15000;
      console.warn('GPU LLM unavailable (' + err.message + '); falling back to local CPU llama-server for 15s');
    }
  }
  const r = await fetch(`http://127.0.0.1:${LLAMA_PORT}/v1/chat/completions`, {method:'POST',headers:{'content-type':'application/json','authorization':`Bearer ${TOKEN}`},body:JSON.stringify({model:'local',messages,max_tokens:80,temperature:0.5})});
  if (!r.ok) throw new Error('llama server: '+r.status);
  lastLlmBackend = 'ubuntu-cpu';
  return await r.json();
}
async function chat(message, session='default', language='auto') {
  const prior = history.get(session) || [];
  const live=await liveAnswer(message,{prior});
  if(live){history.set(session,[...prior,{role:'user',content:message},{role:'assistant',content:live.answer}].slice(-6));return {...live,language:languageOf(message),expression:'neutral',expression_duration_ms:1200};}
  const selected=normalizeLanguage(language)==='auto'?languageOf(message):normalizeLanguage(language);
  const instruction=selected==='ar'?'Reply in natural conversational Arabic, favoring a warm Saudi/Gulf colloquial style when appropriate; preserve Arabic script and do not translate to English.':'Reply in natural conversational English.';
  const personality=PERSONALITY;
  const messages = [{role:'system',content:personality+' Reply in one or two short sentences. Do not invent facts. '+instruction+' Current date and time (Asia/Riyadh): '+new Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Riyadh',dateStyle:'full',timeStyle:'short'}).format(new Date())+'. Environmental context: '+(latest?.summary || 'none')}, ...prior, {role:'user',content:message}];
  const data = await requestCompletion(messages);
  let answer = (data.choices?.[0]?.message?.content || '').replace(/<think>[\s\S]*?<\/think>/gi, '').trim();
  if(/i (do not|don't) know|not sure|cannot (find|answer)|don't have (that|the) information/i.test(answer)){const online=await webAnswer(message,fetch);if(online.source)answer=online.answer;}
  history.set(session,[...prior,{role:'user',content:message},{role:'assistant',content:answer}].slice(-6));
  const expression=expressionFor(message,answer);return {answer,language:selected,usage:data.usage,backend:lastLlmBackend,expression,expression_duration_ms:expression==='neutral'?1200:2500};
}
async function transcribe(audio, requestedLanguage='auto') {
  if(WHISPER_ENGINE==='faster-whisper') return transcribeFaster(audio);
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'lsai-'));
  try { const wav=path.join(dir,'audio.wav'); const input=path.join(dir,'input'); fs.writeFileSync(input,audio);
    await run('ffmpeg',['-loglevel','error','-y','-i',input,'-ar','16000','-ac','1','-c:a','pcm_s16le',wav],null,20000);
    const out=await run(path.join(BIN,'whisper.cpp/build/bin/whisper-cli'),['-m',path.join(MODEL,WHISPER_MODEL),'-f',wav,'-t','2','-nt','-np','-oj','-ojf','-of',path.join(dir,'result'),'-l',normalizeLanguage(requestedLanguage)],null,60000);
    const result=JSON.parse(fs.readFileSync(path.join(dir,'result.json'),'utf8'));
    const tokens=(result.transcription||[]).flatMap(x=>x.tokens||[]).filter(x=>!String(x.text||'').includes('[_'));
    const confidence=tokens.length?tokens.reduce((sum,x)=>sum+Number(x.p||0),0)/tokens.length:0;
    return {text:(result.transcription||[]).map(x=>x.text||'').join('').replace(/\s+/g,' ').trim(),language:result.result?.language||normalizeLanguage(requestedLanguage),confidence:Number(confidence.toFixed(3))};
  } finally { fs.rmSync(dir,{recursive:true,force:true}); }
}
function transcribeFaster(audio) { return new Promise((resolve,reject)=>{ const id=crypto.randomUUID(); whisperPending.set(id,{resolve,reject}); whisperWorker.stdin.write(JSON.stringify({id,audio:audio.toString('base64')})+'\n'); }); }
async function piperTTS(text,language,signal){const selected=normalizeLanguage(language);if(!SUPPORTED_LANGUAGES.has(selected))throw Error('unsupported speech language');const dir=fs.mkdtempSync(path.join(os.tmpdir(),'lsai-tts-'));try{const wav=path.join(dir,'speech.wav');const voice=selected==='ar'?'ar_JO-kareem-low.onnx':'en_US-lessac-low.onnx';await run(path.join(ROOT,'bin/piper/piper'),['--model',path.join(MODEL,voice),'--output_file',wav],Buffer.from(text+'\n'),30000,signal);return fs.readFileSync(wav);}finally{fs.rmSync(dir,{recursive:true,force:true});}}
const speechBroker=createSpeechBroker({piper:piperTTS,url:OMNIVOICE_URL||'http://127.0.0.1:3900',primaryEnabled:process.env.OMNIVOICE_ENABLED!=='0',timeoutMs:Number(process.env.OMNIVOICE_FIRST_AUDIO_MS||2500)});
async function tts(text,language){
    // A single WAV remains the compatibility path. Streaming clients opt in explicitly.
    if(language==='en'&&require('./speech-broker').splitSentences(text).length===1){for await(const segment of speechBroker.stream(text,language))return segment.wav;}
    return piperTTS(text,language);
}

function send(res,status,obj,type='application/json') { const b=Buffer.isBuffer(obj)?obj:Buffer.from(JSON.stringify(obj)); res.writeHead(status,{'content-type':type,'content-length':b.length,'cache-control':'no-store'}); res.end(b); }
async function body(req,limit=5*1024*1024) { let n=0, parts=[]; for await(const x of req) { n+=x.length; if(n>limit) throw new Error('body too large'); parts.push(x); } return Buffer.concat(parts); }
function stats() { const m=process.memoryUsage(); return {uptime_seconds:process.uptime(),load_average:os.loadavg(),cpu_percent:cpuPercent,free_memory_bytes:os.freemem(),total_memory_bytes:os.totalmem(),ram_percent:Math.round(100*(1-os.freemem()/os.totalmem())),backend_rss_bytes:m.rss,queue_depth:queue.length,busy,camera_enabled:CAMERA_ENABLED,model:lastLlmBackend==='gpu-rtx5060'?GPU_LLM_MODEL:LLAMA_MODEL,llm_backend:lastLlmBackend,gpu_llm_configured:Boolean(GPU_LLM_URL),whisper_model:WHISPER_ENGINE==='faster-whisper'?'faster-whisper-tiny-int8':WHISPER_MODEL,whisper_multilingual:true}; }
async function detect(jpeg,id) { if(!CAMERA_ENABLED) throw new Error('camera disabled');if(Date.now()-lastVision<5000) throw new Error('throttled');lastVision=Date.now();const found=await schedule(1,async()=>JSON.parse((await run(path.join(ROOT,'.venv/bin/python'),[path.join(ROOT,'backend/detect.py')],jpeg,20000)).toString()),id);latest={time:new Date().toISOString(),objects:found.objects,latency_ms:found.latency_ms,summary:found.objects.length?'Recently seen: '+found.objects.map(x=>x.label).join(', '):'No recognized objects'};return latest;}
const gateway=createGateway(ROOT,{chat:(message,session,id,streaming)=>schedule(5,async()=>{const response=await chat(message,session);return streaming?{...response,speech:response.answer}:{...response,wav:await tts(response.answer,response.language)};},id),voice:(audio,session,id,language,streaming)=>schedule(10,async()=>{const transcript=await transcribe(audio,language);if(!transcript.text.trim())throw new Error('No speech detected');const response=await chat(transcript.text,session,transcript.language);const wav=streaming?null:await tts(response.answer,response.language);return {...(streaming?{speech:response.answer}:{wav}),text:transcript.text,language:transcript.language,confidence:transcript.confidence,answer:response.answer,expression:response.expression,expression_duration_ms:response.expression_duration_ms,source:response.source};},id),transcribe:(audio,id)=>schedule(8,()=>transcribe(audio,'auto'),id),tts:(text,language,id)=>schedule(7,()=>tts(text,language),id),speech:(text,language,options)=>speechBroker.stream(text,language,options),vision:detect,stats,cancel,cameraEnabled:()=>CAMERA_ENABLED,cameraConfig:(x)=>{cameraConfig={enabled:x.enabled!==false,fps:Math.max(1,Math.min(10,Number(x.fps)||5)),resolution:['160x120','320x240','640x480'].includes(x.resolution)?x.resolution:'320x240'};return cameraConfig;}});
const server=http.createServer(async(req,res)=>{ try {
  const url=new URL(req.url,'http://localhost');
  const scope=gateway.scope(req,url.pathname);
  if(!scope) return gateway.notFound(res);
  if(req.method==='POST' && url.pathname==='/session/revoke' && scope==='admin') { const x=JSON.parse((await body(req,1024)).toString());gateway.revoke(String(x.token||''));return send(res,200,{ok:true}); }
  if(req.method==='GET' && url.pathname==='/camera/config' && scope==='camera') return send(res,200,cameraConfig);
  if(scope==='app' && req.method==='GET' && url.pathname==='/updates/manifest') {
    const manifest=JSON.parse(fs.readFileSync(path.join(ROOT,'updates/manifest.json'),'utf8'));
    const sig=fs.readFileSync(path.join(ROOT,'updates/manifest.sig'),'utf8').trim();
    return send(res,200,{manifest,signature:sig});
  }
  if(scope==='app' && req.method==='GET' && url.pathname==='/updates/app-release.apk') {
    const file=path.join(ROOT,'updates/app-release.apk');
    const manifest=JSON.parse(fs.readFileSync(path.join(ROOT,'updates/manifest.json'),'utf8'));
    const st=fs.statSync(file);
    if(st.size!==manifest.apk_size) return gateway.notFound(res);
    const hash=crypto.createHash('sha256');
    const stream=fs.createReadStream(file);
    stream.on('data',chunk=>hash.update(chunk));
    stream.on('error',()=>{if(!res.headersSent)gateway.notFound(res);else res.destroy();});
    stream.on('end',()=>{if(hash.digest('hex')!==manifest.sha256){if(!res.headersSent)gateway.notFound(res);else res.destroy();}});
    res.writeHead(200,{'content-type':'application/vnd.android.package-archive','content-length':st.size,'cache-control':'no-store','x-content-type-options':'nosniff'});
    return stream.pipe(res);
  }
  if(req.method==='POST' && url.pathname==='/camera/frame' && scope==='camera') { if(!cameraConfig.enabled)return send(res,403,{error:'camera disabled'});if(Date.now()-lastFrameAt<1000/cameraConfig.fps-10)return send(res,429,{error:'frame rate limit'});const jpeg=await body(req,1024*1024);if(req.headers['content-type']!=='image/jpeg'||jpeg[0]!==0xff||jpeg[1]!==0xd8)return send(res,415,{error:'JPEG required'});lastFrameAt=Date.now();gateway.broadcastFrame(jpeg);return send(res,200,{ok:true}); }
  if(req.method==='GET' && url.pathname==='/health') return send(res,200,{ok:true,llama:!!llama && llama.exitCode===null,gpu_llm_configured:Boolean(GPU_LLM_URL),llm_backend:lastLlmBackend});
  if(req.method==='GET' && url.pathname==='/system/stats') return send(res,200,stats());
  if(req.method==='GET' && url.pathname==='/vision/latest') return send(res,200,latest || {});
  if(req.method==='POST' && url.pathname==='/chat') { const x=JSON.parse((await body(req)).toString()); if(typeof x.message!=='string'||!x.message.trim()) throw new Error('message required'); return send(res,200,await schedule(5,()=>chat(x.message.slice(0,1000),String(x.session||'default').slice(0,80)))); }
  if(req.method==='POST' && url.pathname==='/transcribe') { const audio=await body(req); return send(res,200,await schedule(8,()=>transcribe(audio,'auto'))); }
  if(req.method==='POST' && url.pathname==='/tts') { const x=JSON.parse((await body(req,10000)).toString()); const wav=await schedule(7,()=>tts(String(x.text||'').slice(0,300),x.language)); return send(res,200,wav,'audio/wav'); }
  if(req.method==='POST' && url.pathname==='/voice') { const audio=await body(req); const result=await schedule(10,async()=>{const transcript=await transcribe(audio,'auto'); if(!transcript.text.trim()) throw new Error('No speech detected'); const response=await chat(transcript.text,'default',transcript.language); const wav=await tts(response.answer,response.language); return {transcript,response:response.answer,wav};}); res.setHeader('x-transcript',encodeURIComponent(result.transcript.text).slice(0,1000)); res.setHeader('x-language',result.transcript.language); res.setHeader('x-confidence',String(result.transcript.confidence)); res.setHeader('x-response',encodeURIComponent(result.response).slice(0,1000)); return send(res,200,result.wav,'audio/wav'); }
  if(req.method==='POST' && (url.pathname==='/vision/analyze'||url.pathname==='/vision/events')) { if(!CAMERA_ENABLED) return send(res,403,{error:'camera analysis disabled'}); const jpeg=await body(req,1024*1024); if(!['image/jpeg','image/jpg'].includes(req.headers['content-type'])) return send(res,415,{error:'JPEG required'}); try{return send(res,200,await detect(jpeg));}catch(e){if(e.message==='throttled')return send(res,429,{error:'throttled'});throw e;} }
  return send(res,404,{error:'not found'});
} catch(e) { send(res,400,{error:e.message}); } });
if(WHISPER_ENGINE==='faster-whisper'){
  whisperWorker=spawn(path.join(ROOT,'.venv-v8/bin/python'),[path.join(ROOT,'backend/faster_whisper_worker.py')],{env:{...process.env,WHISPER_THREADS:process.env.WHISPER_THREADS||'2'},stdio:['pipe','pipe',fs.openSync(path.join(ROOT,'logs/whisper-faster.log'),'a')]});
  whisperWorker.stdout.on('data',chunk=>{for(const line of chunk.toString().split('\n').filter(Boolean)){try{const r=JSON.parse(line),p=whisperPending.get(r.id);if(!p)continue;whisperPending.delete(r.id);r.error?p.reject(new Error(r.error)):p.resolve(r);}catch{}}});
  whisperWorker.on('exit',()=>{for(const p of whisperPending.values())p.reject(new Error('faster-whisper worker stopped'));whisperPending.clear();if(!stopping)process.exit(1);});
}
llama=spawn(path.join(BIN,'llama.cpp/build/bin/llama-server'),['-m',path.join(MODEL,LLAMA_MODEL),'-c','2048','-t','2','-tb','2','-np','1','--host','127.0.0.1','--port',String(LLAMA_PORT),'-ngl','0','--api-key-file',path.join(ROOT,'auth.token')],{stdio:['ignore','ignore',fs.openSync(path.join(ROOT,'logs/llama.log'),'a')]});
llama.on('exit',()=>{if(!stopping) process.exit(1);});
server.listen(PORT,'127.0.0.1');
let secureServer;
if (LAN_BIND) { secureServer=https.createServer({key:fs.readFileSync(path.join(ROOT,'tls/server.key')),cert:fs.readFileSync(path.join(ROOT,'tls/server.crt')),minVersion:'TLSv1.2'},server.listeners('request')[0]).listen(8443,LAN_BIND);secureServer.on('upgrade',gateway.upgrade); }
process.on('SIGTERM',()=>{stopping=true;server.close();secureServer?.close();llama.kill('SIGTERM');if(whisperWorker)whisperWorker.kill('SIGTERM');setTimeout(()=>process.exit(0),1000).unref();});
