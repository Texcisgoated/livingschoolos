const assert = require('assert');
const p = require('./xiaozhi_protocol');

const sid = 'session-test';
assert.equal(p.hello(sid).transport, 'websocket');
assert.deepEqual(p.normalizeInbound({type:'chat', session_id:sid, text:'hello', language:'ar'}, sid),
  {kind:'chat', text:'hello', language:'ar'});
assert.throws(() => p.normalizeInbound({type:'chat', session_id:sid, text:'x', language:'fr'}, sid));
assert.throws(() => p.normalizeInbound({type:'state', session_id:sid, state:'move_motor'}, sid));
assert.deepEqual(p.ttsState(sid,'sentence_start','Hi'),
  {session_id:sid,type:'tts',state:'sentence_start',text:'Hi'});
console.log('xiaozhi protocol tests passed');
