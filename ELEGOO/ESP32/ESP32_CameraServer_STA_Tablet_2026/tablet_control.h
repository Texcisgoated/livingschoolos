#pragma once

#include <WiFi.h>
#include <stdlib.h>
#include <stdio.h>
#include "esp_http_server.h"

// Send validated factory joystick frames over UART2 to the Uno.
extern HardwareSerial Serial2;
void tabletUartSend(const char *frame);
extern volatile unsigned long tabletLastCommandMs;
extern volatile bool tabletCommandActive;
extern volatile unsigned long tabletGyroUpdatedMs;
extern volatile unsigned long tabletGyroPollCount;
extern volatile unsigned long tabletUartRxByteCount;
extern volatile int16_t tabletAx, tabletAy, tabletAz, tabletGx, tabletGy, tabletGz;
void tabletHandleUartFrame(const String &frame);
static const unsigned long TABLET_COMMAND_TIMEOUT_MS = 800;
static const char TABLET_PAGE[] PROGMEM = R"HTML(
<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<title>ELEGOO control</title>
<style>
body{font:18px system-ui,sans-serif;background:#101923;color:#f2f7fb;margin:0;padding:16px;text-align:center}
main{max-width:480px;margin:auto}h1{font-size:1.25rem}small{color:#bad0df}
.pad{display:grid;grid-template-columns:repeat(3,1fr);gap:12px;margin:25px auto;max-width:350px}
button{height:82px;border:0;border-radius:18px;background:#2785b5;color:white;font-size:2.3rem;touch-action:none}
button:active,.held{background:#50b4da}#up{grid-column:2}#left{grid-column:1}#right{grid-column:3}#down{grid-column:2}
input{width:95%;accent-color:#50b4da}pre{white-space:pre-wrap;text-align:left;background:#1a2935;padding:14px;border-radius:12px;min-height:72px}
</style></head><body><main><h1>ELEGOO robot control</h1>
<small>Hold an arrow to move. Release to stop.</small>
<div class="pad"><button id="up" data-dir="1" aria-label="Forward">↑</button>
<button id="left" data-dir="3" aria-label="Left">←</button>
<button id="right" data-dir="4" aria-label="Right">→</button>
<button id="down" data-dir="2" aria-label="Backward">↓</button></div>
<label for="speed">Speed: <output id="speedValue">128</output></label>
<input id="speed" type="range" min="0" max="255" value="128">
<p id="link">Connecting...</p><pre id="gyro">Waiting for MPU6050 data...</pre><pre id="result">Release → {"N":100}</pre>
</main><script>
const speed=document.getElementById('speed'), value=document.getElementById('speedValue');
const link=document.getElementById('link'), result=document.getElementById('result');
let held=0, timer=null, seq=0, lastPadSend=0, padActive=false, padLastDir=9, padLastSpeed=0;
speed.oninput=()=>value.value=speed.value;
async function send(dir, speedOverride){
  const mine=++seq;
  try{
    const r=await fetch('/tablet-sim?d='+dir+'&s='+(dir===9?0:(speedOverride===undefined?speed.value:speedOverride))+'&t='+Date.now(),{cache:'no-store'});
    if(!r.ok)throw Error('HTTP '+r.status);
    const j=await r.json();
    if(mine===seq){link.textContent='Connected to ESP32 at '+j.ip;result.textContent='UART command: '+j.frame+'\n'+(j.forwarded?'Sent to motor controller':'Stop requested');}
  }catch(e){if(mine===seq){link.textContent='Connection lost: '+e.message;result.textContent='Local release: {"N":100}';stop();}}
}
function stop(){held=0;if(timer){clearInterval(timer);timer=null;}document.querySelectorAll('button').forEach(b=>b.classList.remove('held'));}
function release(){const had=held;stop();if(had)send(9);}
document.querySelectorAll('button[data-dir]').forEach(b=>{
  b.addEventListener('pointerdown',e=>{e.preventDefault();release();held=+b.dataset.dir;b.classList.add('held');b.setPointerCapture(e.pointerId);send(held);timer=setInterval(()=>{if(held)send(held)},250);});
  b.addEventListener('pointerup',release);
  b.addEventListener('pointercancel',release);
  b.addEventListener('lostpointercapture',release);
});
document.addEventListener('visibilitychange',()=>{if(document.hidden)release()});
window.addEventListener('blur',release);
setInterval(async()=>{if(!held){try{const r=await fetch('/tablet-health',{cache:'no-store'});if(!r.ok)throw Error();const j=await r.json();link.textContent='Connected to ESP32 at '+j.ip;}catch{link.textContent='Connection lost';result.textContent='Local release: {"N":100}';}}},1000);
fetch('/tablet-health',{cache:'no-store'}).then(r=>r.json()).then(j=>link.textContent='Connected to ESP32 at '+j.ip).catch(()=>link.textContent='Connection unavailable');
window.addEventListener('gamepadconnected',()=>{link.textContent='DualSense connected';padActive=false;padLastDir=9;});
window.addEventListener('gamepaddisconnected',()=>{link.textContent='Controller disconnected';});
function padLoop(now){
 const list=navigator.getGamepads?navigator.getGamepads():[]; const pad=Array.from(list).find(x=>x&&x.connected);
 if(pad&&!held){
  const r2=pad.buttons[7]?pad.buttons[7].value:0, l2=pad.buttons[6]?pad.buttons[6].value:0;
  const throttle=r2-l2, axis=pad.axes[0]||0, steer=Math.abs(axis)<0.15?0:axis;let d=0,s=0;
  if(throttle>0.04){d=steer < 0?5:(steer>0?7:1);s=Math.round(Math.min(1,throttle)*255);}
  else if(throttle< -0.04){d=steer < 0?6:(steer>0?8:2);s=Math.round(Math.min(1,-throttle)*255);}
  else if(steer){d=steer<0?3:4;s=Math.round(Math.min(1,Math.abs(steer))*255);}
  if(d){
   const changed=d!==padLastDir||Math.abs(s-padLastSpeed)>=8;
   if(!padActive||(changed&&now-lastPadSend>=60)||now-lastPadSend>=75){send(d,s);lastPadSend=now;padLastDir=d;padLastSpeed=s;padActive=true;}
  }else if(padActive){send(9,0);lastPadSend=now;padActive=false;padLastDir=9;padLastSpeed=0;}
 }else if(!pad&&padActive&&!held){send(9,0);lastPadSend=now;padActive=false;padLastDir=9;padLastSpeed=0;}
 requestAnimationFrame(padLoop);
}
requestAnimationFrame(padLoop);
setInterval(async()=>{try{const r=await fetch('/gyro',{cache:'no-store'});if(!r.ok)throw Error();const g=await r.json();document.getElementById('gyro').textContent=g.valid?('Accel X '+g.ax+' Y '+g.ay+' Z '+g.az+'\nGyro X '+g.gx+' Y '+g.gy+' Z '+g.gz+'\nUpdated '+g.age_ms+' ms ago'):'Waiting for MPU6050 data...';}catch{document.getElementById('gyro').textContent='Gyro data unavailable';}},200);

</script></body></html>
)HTML";

static esp_err_t tablet_page_handler(httpd_req_t *req) {
  httpd_resp_set_type(req, "text/html; charset=utf-8");
  httpd_resp_set_hdr(req, "Cache-Control", "no-store");
  return httpd_resp_send(req, TABLET_PAGE, HTTPD_RESP_USE_STRLEN);
}

static esp_err_t tablet_health_handler(httpd_req_t *req) {
  const String ip = WiFi.localIP().toString();
  char body[96];
  snprintf(body, sizeof(body), "{\"connected\":%s,\"ip\":\"%s\"}",
           WiFi.status() == WL_CONNECTED ? "true" : "false", ip.c_str());
  httpd_resp_set_type(req, "application/json");
  httpd_resp_set_hdr(req, "Cache-Control", "no-store");
  return httpd_resp_sendstr(req, body);
}

static esp_err_t tablet_gyro_handler(httpd_req_t *req) {
  unsigned long updated = tabletGyroUpdatedMs;
  bool valid = updated != 0 && millis() - updated < 1000;
  char body[256];
  snprintf(body, sizeof(body),
    "{\"valid\":%s,\"ax\":%d,\"ay\":%d,\"az\":%d,\"gx\":%d,\"gy\":%d,\"gz\":%d,\"age_ms\":%lu,\"polls\":%lu,\"uart_rx_bytes\":%lu}",
    valid ? "true" : "false", (int)tabletAx, (int)tabletAy, (int)tabletAz,
    (int)tabletGx, (int)tabletGy, (int)tabletGz,
    updated ? (unsigned long)(millis() - updated) : 0UL,
    (unsigned long)tabletGyroPollCount, (unsigned long)tabletUartRxByteCount);
  httpd_resp_set_type(req, "application/json");
  httpd_resp_set_hdr(req, "Cache-Control", "no-store");
  return httpd_resp_sendstr(req, body);
}

static esp_err_t tablet_sim_handler(httpd_req_t *req) {
  char query[64], directionText[8], speedText[8];
  if (httpd_req_get_url_query_str(req, query, sizeof(query)) != ESP_OK ||
      httpd_query_key_value(query, "d", directionText, sizeof(directionText)) != ESP_OK ||
      httpd_query_key_value(query, "s", speedText, sizeof(speedText)) != ESP_OK) {
    httpd_resp_send_err(req, HTTPD_400_BAD_REQUEST, "d and s required");
    return ESP_FAIL;
  }
  char *dEnd, *sEnd;
  long d = strtol(directionText, &dEnd, 10);
  long s = strtol(speedText, &sEnd, 10);
  if (*dEnd || *sEnd || d < 1 || d > 9 || s < 0 || s > 255 ||
      (d == 9 && s != 0)) {
    httpd_resp_send_err(req, HTTPD_400_BAD_REQUEST, "invalid direction or speed");
    return ESP_FAIL;
  }
  char body[192];
  char frame[64];
  const String ip = WiFi.localIP().toString();
  if (d == 9) {
    snprintf(frame, sizeof(frame), "{\"H\":\"000000\",\"N\":100}");
    tabletCommandActive = false;
  } else {
    snprintf(frame, sizeof(frame), "{\"H\":\"000000\",\"N\":102,\"D1\":%ld,\"D2\":%ld}", d, s);
    tabletLastCommandMs = millis();
    tabletCommandActive = true;
  }
  tabletUartSend(frame);
  char escapedFrame[128];
  size_t out = 0;
  for (const char *c = frame; *c && out + 2 < sizeof(escapedFrame); ++c) {
    if (*c == '\"' || *c == '\\') escapedFrame[out++] = '\\';
    escapedFrame[out++] = *c;
  }
  escapedFrame[out] = '\0';
  snprintf(body, sizeof(body), "{\"frame\":\"%s\",\"ip\":\"%s\",\"forwarded\":true}", escapedFrame, ip.c_str());
  httpd_resp_set_type(req, "application/json");
  httpd_resp_set_hdr(req, "Cache-Control", "no-store");
  return httpd_resp_sendstr(req, body);
}
