const assert=require('node:assert/strict');
const {createSpeechBroker,splitSentences}=require('../speech-broker');
const wav=Buffer.alloc(48);wav.write('RIFF');
async function collect(iterator){const out=[];for await(const x of iterator)out.push(x);return out;}
(async()=>{
 assert.deepEqual(splitSentences('Hello. How are you?'),['Hello.','How are you?']);
 let calls=0,fallback=0;const broker=createSpeechBroker({fetcher:async()=>{calls++;return {ok:true,arrayBuffer:async()=>wav};},piper:async()=>{fallback++;return wav;}});
 const audio=await collect(broker.stream('Hello. How are you?'));assert.equal(audio.length,2);assert.equal(audio[0].final,false);assert.equal(audio[1].final,true);assert.equal(fallback,0);assert.equal(calls,2);
 const broken=createSpeechBroker({fetcher:async()=>{throw Error('offline');},piper:async()=>{fallback++;return wav;}});const safe=await collect(broken.stream('One. Two.'));assert.equal(safe[0].engine,'piper');assert.equal(safe.length,2);
 const abort=new AbortController();abort.abort();const before=fallback;await assert.rejects(collect(broken.stream('Never speak.', 'en',{signal:abort.signal})),/cancelled/);assert.equal(fallback,before);
 let first=true;const timeout=createSpeechBroker({timeoutMs:5,fetcher:async(url,{signal})=>{if(url.endsWith('/cancel'))return {};return new Promise((resolve,reject)=>signal.addEventListener('abort',()=>reject(Error('timeout'))));},piper:async()=>wav});assert.equal((await collect(timeout.stream('Fast fallback.')))[0].engine,'piper');
 console.log('PASS: sentence ordering, final markers, success path, fallback, cancellation and deadline fallback');
})().catch(e=>{console.error(e);process.exitCode=1;});
