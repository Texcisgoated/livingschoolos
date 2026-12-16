// XiaoZhi-compatible message normalization for the isolated ROS gateway.
// This module is transport-agnostic and does not expose ROS or hardware tools.
const SUPPORTED_LANGUAGES = new Set(['en','es','ar','de']);
const STATES = new Set(['idle','listening','thinking','speaking','interrupted','searching','sleeping']);

function hello(sessionId) {
  return { type: 'hello', transport: 'websocket', version: 1, session_id: sessionId,
    audio_params: { format: 'opus', sample_rate: 16000, channels: 1 } };
}

function normalizeInbound(message, sessionId) {
  if (!message || typeof message !== 'object') throw new Error('message must be an object');
  if (message.session_id && message.session_id !== sessionId) throw new Error('session mismatch');
  const type = message.type;
  if (type === 'hello') return { kind: 'hello' };
  if (type === 'listen') {
    const state = message.state || 'start';
    if (!['start','stop'].includes(state)) throw new Error('invalid listen state');
    return { kind: 'listen', state };
  }
  if (type === 'abort') return { kind: 'cancel' };
  if (type === 'chat') {
    if (typeof message.text !== 'string' || !message.text.trim()) throw new Error('empty chat');
    if (message.language && !SUPPORTED_LANGUAGES.has(message.language)) throw new Error('unsupported language');
    const language = message.language || 'en';
    return { kind: 'chat', text: message.text.trim(), language };
  }
  if (type === 'state') {
    if (!STATES.has(message.state)) throw new Error('unsupported state');
    return { kind: 'state', state: message.state };
  }
  throw new Error('unsupported message type');
}

function stt(sessionId, text, language) { return { session_id: sessionId, type: 'stt', text, language }; }
function llm(sessionId, text, emotion='neutral') { return { session_id: sessionId, type: 'llm', text, emotion }; }
function ttsState(sessionId, state, text) {
  const out = { session_id: sessionId, type: 'tts', state };
  if (text) out.text = text;
  return out;
}

module.exports = { SUPPORTED_LANGUAGES, hello, normalizeInbound, stt, llm, ttsState };
