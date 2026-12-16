const fs=require('fs'),path=require('path'),crypto=require('crypto'),https=require('https');
const root='/home/emivisian/living-school-ai';
const WebSocket=require(path.join(root,'node_modules/ws'));
function get(route,token){return new Promise((resolve,reject)=>{
  const req=https.get('https://aichat.laskify.com'+route,{headers:{Authorization:'Session '+token},timeout:12000},res=>{
    const chunks=[];let size=0;
    res.on('data',chunk=>{size+=chunk.length;if(size>50000000){req.destroy(Error('response too large'));return;}chunks.push(chunk)});
    res.on('end',()=>resolve({status:res.statusCode,body:Buffer.concat(chunks)}));
  });req.on('error',reject);req.on('timeout',()=>req.destroy(Error('request timed out')));
})}
async function main(){
  const key=fs.readFileSync(path.join(root,'auth/app.token'),'utf8').trim();
  const ws=new WebSocket('wss://aichat.laskify.com/session',{headers:{Authorization:'Bearer '+key},handshakeTimeout:12000});
  const session=await new Promise((resolve,reject)=>{ws.once('message',raw=>resolve(JSON.parse(raw.toString())));ws.once('error',reject)});
  try{
    if(session.type!=='session'||!session.token)throw Error('authenticated session failed');
    const response=await get('/updates/manifest',session.token);
    if(response.status!==200)throw Error('manifest HTTP '+response.status);
    const envelope=JSON.parse(response.body.toString('utf8'));
    const bytes=Buffer.from(JSON.stringify(envelope.manifest));
    if(!crypto.verify(null,bytes,fs.readFileSync(path.join(root,'auth/update-signing.pub')),Buffer.from(envelope.signature,'base64')))throw Error('manifest signature invalid');
    const apk=await get(envelope.manifest.download_path,session.token);
    if(apk.status!==200)throw Error('APK HTTP '+apk.status);
    const hash=crypto.createHash('sha256').update(apk.body).digest('hex');
    if(apk.body.length!==envelope.manifest.apk_size||hash!==envelope.manifest.sha256)throw Error('APK integrity invalid');
    console.log('production authenticated session OK; manifest signature OK; APK checksum/size OK; version '+envelope.manifest.version_code+'; APK bytes '+apk.body.length);
  }finally{ws.close();}
}
main().catch(e=>{console.error('probe failed: '+e.message);process.exitCode=1});
