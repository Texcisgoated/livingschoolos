const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs'),path=require('node:path'),os=require('node:os'),crypto=require('node:crypto');const {EventEmitter}=require('node:events');
class Socket extends EventEmitter{constructor(){super();this.readyState=1;this.frames=[];this.bufferedAmount=0;}send(data){this.frames.push(data);}close(){this.readyState=3;this.emit('close');}ping(){}}
let ws;
class Server{handleUpgrade(req,socket,head,callback){ws=new Socket();callback(ws);}}
const context={require:name=>name==='ws'?{WebSocketServer:Server}:require(name),module:{exports:{}},Buffer,URL,AbortController,process,setInterval:()=>({unref(){}})};vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../gateway.js'),'utf8'),context);
const root=fs.mkdtempSync(path.join(os.tmpdir(),'ls-gateway-test-'));fs.mkdirSync(path.join(root,'auth'));for(const p of ['auth/app.token','auth/camera.token','auth.token'])fs.writeFileSync(path.join(root,p),'a'.repeat(64));
const wav=Buffer.from('RIFF'+'.'.repeat(44));let observedAbort=false;
const gateway=context.module.exports.createGateway(root,{chat:async(text,session,id,stream)=>stream?{answer:text,language:'en',speech:text}:{answer:text,wav},speech:async function*(text,language,{signal}){yield {wav,index:0,final:false,engine:'test'};await new Promise(r=>setImmediate(r));if(signal.aborted){observedAbort=true;return;}yield {wav,index:1,final:true,engine:'test'};},cancel(){}});
function connect(auth='a'.repeat(64)){let denied=false;gateway.upgrade({url:'/session',headers:{authorization:'Bearer '+auth}},{end(){denied=true;}},Buffer.alloc(0));return denied;}
function send(msg){ws.emit('message',Buffer.from(JSON.stringify(msg)),false);}
const tick=()=>new Promise(r=>setImmediate(r));
(async()=>{assert.equal(connect('wrong'),true);assert.equal(connect(),false);
 for(let i=0;i<10;i++){const id=crypto.randomUUID();send({type:'chat',id,text:'Hello',audio_stream:false});await tick();assert(ws.frames.some(x=>typeof x==='string'&&JSON.parse(x).id===id&&JSON.parse(x).type==='result'));}
 const id=crypto.randomUUID();send({type:'chat',id,text:'Hello. Again.',audio_stream:true});await tick();send({type:'cancel',id});await tick();await tick();assert(observedAbort);const segments=ws.frames.filter(x=>typeof x==='string').map(JSON.parse).filter(x=>x.id===id&&x.type==='audio.segment');assert.equal(segments.length,1);assert.equal(segments[0].index,0);
 console.log('PASS: authentication, legacy WAV compatibility, >8 consecutive requests, streaming metadata and in-flight cancellation');
})().catch(e=>{console.error(e);process.exitCode=1;}).finally(()=>fs.rmSync(root,{recursive:true,force:true}));
