'use strict';
const DEFAULT_CITY={name:'Jeddah',latitude:21.4858,longitude:39.1925,timezone:'Asia/Riyadh'};
async function json(url,fetcher){const controller=new AbortController();const timer=setTimeout(()=>controller.abort(),5000);try{const r=await fetcher(url,{signal:controller.signal,headers:{'user-agent':'LivingSchoolOS/11 (school robot)'}});if(!r.ok)throw Error('Source unavailable');return await r.json();}finally{clearTimeout(timer);}}
function cityQuery(text){const match=text.match(/(?:weather|time|temperature).*?\b(?:in|for|at)\s+(.+?)[?.!]*$/i);return match?match[1].replace(/\b(my|city|saudi arabia)\b/ig,'').trim():'';}
async function liveAnswer(message,{fetcher=fetch,now=new Date(),prior=[]}={}){
 let text=String(message).trim();const formatChange=/\b(12|24)[ -]?(hour|hr)\b|\b(am|pm)\s*(format|instead)/i.test(text);const previous=[...prior].reverse().find(x=>x.role==='user'&&/\btime\b/i.test(x.content));if(formatChange&&previous&&!/\btime\b/i.test(text))text=previous.content+' '+text;const ar=/[\u0600-\u06ff]/.test(text),weather=/\b(weather|temperature)\b|الطقس|الجو|الحرارة/i.test(text),time=/\b(time|date|day today)\b|الساعة|الوقت|التاريخ/i.test(text);
 if(!weather&&!time){if(/\b(search|look up|search online|search the internet)\b/i.test(text))return webAnswer(text,fetcher);return null;}
 // Only treat clock queries as live time requests, rather than phrases like 'time travel'.
 if(!weather&&/time travel|time dilation|time complexity|date palm|dating/i.test(text))return null;
 if(!weather&&!/what|tell|current|now|today|كم|ما|الساعة|الوقت|التاريخ/i.test(text))return null;
 let city=DEFAULT_CITY;const query=cityQuery(text).replace(/[,;]?\s*(?:please|but|and|in|using|say|tell|12[ -]?hour|24[ -]?hour|format)\b.*$/i,'').trim();
 try{
  if(query&&!/jeddah|jedda|جدة/i.test(query)){const geo=await json('https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name='+encodeURIComponent(query),fetcher);if(!geo.results?.length)return {answer:'I could not identify that city. Which city do you mean?',source:null};city=geo.results[0];}
  if(weather){const url='https://api.open-meteo.com/v1/forecast?latitude='+city.latitude+'&longitude='+city.longitude+'&current=temperature_2m,apparent_temperature,weather_code&timezone='+encodeURIComponent(city.timezone||'auto')+'&timeformat=unixtime';const data=await json(url,fetcher);const c=data.current;if(!Number.isFinite(c?.temperature_2m)||!Number.isFinite(c?.apparent_temperature)||!Number.isFinite(c?.time)||Math.abs(now.getTime()-c.time*1000)>3*3600000)throw Error('No fresh current data');const update=new Intl.DateTimeFormat('en-GB',{timeZone:city.timezone||'Asia/Riyadh',timeStyle:'short'}).format(new Date(c.time*1000));return {answer:ar?`الحرارة في ${city.name} حالياً ${c.temperature_2m} درجة مئوية، والمحسوسة ${c.apparent_temperature} درجة. حسب أحدث بيانات Open-Meteo (${update}).`:`It is ${c.temperature_2m}°C in ${city.name}, feeling like ${c.apparent_temperature}°C. Latest Open-Meteo model update: ${update}.`,source:'https://open-meteo.com/',observed_at:new Date(c.time*1000).toISOString()};}
  const formats=[...text.matchAll(/\b(12|24)[ -]?(?:hour|hr)\b/ig)];const hour12=formats.length?formats[formats.length-1][1]==='12':!/military/i.test(text);
  const wantsDate=/\bdate\b|day today/i.test(text);
  const formatted=new Intl.DateTimeFormat(ar?'ar-SA':'en-US',{timeZone:city.timezone||'Asia/Riyadh',...(wantsDate?{dateStyle:'full'}:{hour:'numeric',minute:'2-digit',hour12})}).format(now);
  return {answer:formatted+'.',source:'System clock / '+(city.timezone||'Asia/Riyadh')};

 }catch{return {answer:ar?'تعذر جلب البيانات المباشرة الآن. جرّب مرة ثانية بعد قليل.':'I cannot get live data right now. Please try again shortly.',source:null};}
}
async function webAnswer(text,fetcher){
 try{const query=text.replace(/^(please\s+)?(search( the internet| online| the web)?( for)?|look up)\s*/i,'').slice(0,250);if(!query)return {answer:'What would you like me to look up?',source:null};
 const search=await json('https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srsearch='+encodeURIComponent(query),fetcher);const title=search.query?.search?.[0]?.title;if(!title)return {answer:'I could not find a useful online reference for that.',source:null};
 const page=await json('https://en.wikipedia.org/api/rest_v1/page/summary/'+encodeURIComponent(title),fetcher);if(!page.extract)throw Error('No extract');
 return {answer:page.extract.split(/(?<=[.!?])\s+/).slice(0,2).join(' ').slice(0,450),source:page.content_urls?.desktop?.page||'https://en.wikipedia.org/wiki/'+encodeURIComponent(title)};
 }catch{return {answer:'Online lookup is unavailable right now. Please try again later.',source:null};}
}
const PERSONALITY='You are Joker, the LivingSchoolOS school robot: playful, friendly, expressive and conversational. Treat everyday greetings as normal social conversation. When asked how you are, say something like "Doing great, thanks! How about you?" Do not turn ordinary small talk into a lecture about being a robot or lacking emotions. If directly asked whether you are AI or really experience emotions, be truthful. Answer only what the user asks. For a time question give only the requested time and format; do not add a speech or repeat a previous response when the user corrects it. Follow requested changes to format. Keep replies warm, varied and concise, without claiming human identity or exclusive friendship. Perform smile, smirk, laugh and wink requests without refusing; visual animation is supported. Never claim to have searched the internet without supplied live source data. Never invent current weather, time, news or prices. Never control physical movement.';
module.exports={liveAnswer,webAnswer,PERSONALITY,cityQuery};
