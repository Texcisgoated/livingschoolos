const assert=require('node:assert/strict');
const {liveAnswer}=require('../live-context');
const now=new Date('2026-12-11T17:00:00Z');
const reply=x=>({ok:true,json:async()=>x});
(async()=>{
 const time=await liveAnswer('what is the time in Jeddah Saudi Arabia',{now,fetcher:()=>{throw Error('clock must not fetch');}});assert.equal(time.answer,'8:00 PM.');const military=await liveAnswer('what is the time in Jeddah in 24 hour format',{now});assert.equal(military.answer,'20:00.');const follow=await liveAnswer('say it in 12 hour format',{now,prior:[{role:'user',content:'what is the time in Jeddah in 24 hour format'}]});assert.equal(follow.answer,'8:00 PM.');
 const fresh=await liveAnswer('weather in Jeddah',{now,fetcher:async()=>reply({current:{temperature_2m:28,apparent_temperature:29,time:now.getTime()/1000}})});assert.match(fresh.answer,/28/);assert.equal(fresh.source,'https://open-meteo.com/');
 const stale=await liveAnswer('weather in Jeddah',{now,fetcher:async()=>reply({current:{temperature_2m:28,apparent_temperature:29,time:1}})});assert.equal(stale.source,null);assert.match(stale.answer,/cannot get live/);
 const offline=await liveAnswer('weather in Jeddah',{now,fetcher:async()=>{throw Error('offline');}});assert.equal(offline.source,null);
 assert.equal(await liveAnswer('How are you?',{now}),null);assert.equal(await liveAnswer('what is time dilation?',{now}),null);
 let n=0;const london=await liveAnswer('what time is it in London?',{now,fetcher:async()=>{n++;return reply({results:[{name:'London',timezone:'Europe/London'}]});}});assert.match(london.answer,/5:00 PM/);assert.equal(n,1);
 const search=await liveAnswer('look up robotics',{fetcher:async url=>reply(url.includes('list=search')?{query:{search:[{title:'Robot'}]}}:{extract:'A robot is a machine. It can perform tasks.',content_urls:{desktop:{page:'https://en.wikipedia.org/wiki/Robot'}}})});assert.match(search.answer,/robot/);assert.equal(search.source,'https://en.wikipedia.org/wiki/Robot');
 console.log('PASS: clock, timezone, fresh weather, stale weather rejection, offline handling, intent routing and web lookup');
})().catch(e=>{console.error(e);process.exitCode=1;});
