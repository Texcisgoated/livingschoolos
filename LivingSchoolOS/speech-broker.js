'use strict';
const crypto=require('node:crypto');
function splitSentences(text){const pieces=String(text).trim().split(/(?<=[.!?])\s+(?=[A-Z0-9])/);const out=[];for(const piece of pieces){let rest=piece;while(rest.length>220){let n=rest.lastIndexOf(' ',220);if(n<1)n=220;out.push(rest.slice(0,n));rest=rest.slice(n).trim();}if(rest)out.push(rest);}return out;}
function createSpeechBroker({fetcher=fetch,piper,url='http://127.0.0.1:3900',timeoutMs=5500,now=()=>Date.now(),primaryEnabled=true}={}){
 let retryAt=0;
 async function cancel(id){try{await fetcher(url+'/v1/audio/cancel',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({id}),signal:AbortSignal.timeout(1000)});}catch{}}
 async function* stream(text,language='en',{signal,id=crypto.randomUUID()}={}){
  const pieces=splitSentences(text);
  for(let index=0;index<pieces.length;index++){
   if(signal?.aborted)throw Error('cancelled');let wav,engine='piper';
   if(primaryEnabled&&language==='en'&&now()>=retryAt){
    const controller=new AbortController();const onAbort=()=>controller.abort();signal?.addEventListener('abort',onAbort,{once:true});const timer=setTimeout(()=>controller.abort(),timeoutMs);
    try{const r=await fetcher(url+'/v1/audio/speech',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({id,input:pieces[index],language:'English',voice:'The Commentator'}),signal:controller.signal});if(!r.ok)throw Error('OmniVoice unavailable');wav=Buffer.from(await r.arrayBuffer());if(wav.length<44||wav.toString('ascii',0,4)!=='RIFF')throw Error('Invalid audio');engine='omnivoice';}
    catch(error){void cancel(id);if(signal?.aborted)throw Error('cancelled');retryAt=now()+60000;}
    finally{clearTimeout(timer);signal?.removeEventListener('abort',onAbort);}
   }
   if(!wav){if(signal?.aborted)throw Error('cancelled');wav=await piper(pieces[index],language,signal);}
   if(signal?.aborted)throw Error('cancelled');yield {wav,index,final:index===pieces.length-1,engine};
  }
 }
 return {stream,cancel};
}
module.exports={createSpeechBroker,splitSentences};
