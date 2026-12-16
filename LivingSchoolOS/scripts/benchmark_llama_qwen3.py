import json, time, urllib.request

URL = 'http://127.0.0.1:9931/v1/chat/completions'
tests = [
    ('en', 'Explain in two short sentences why robots use sensors.'),
    ('ar', 'أجب بالعربية السعودية باختصار: وش تقدر تسوي؟'),
    ('es', 'Responde en español en dos frases: ¿qué es un robot?'),
    ('de', 'Antworte auf Deutsch in zwei kurzen Sätzen: Was ist ein Roboter?'),
]
for lang, prompt in tests:
    body = json.dumps({'model':'Qwen3-4B-Q4_K_M.gguf','messages':[
        {'role':'system','content':'You are a concise school robot. Do not reveal chain of thought. Reply in the requested language.'},
        {'role':'user','content':prompt}], 'stream':True, 'temperature':0.3,
        'chat_template_kwargs':{'enable_thinking':False}, 'max_tokens':128}).encode()
    req=urllib.request.Request(URL, data=body, headers={'Content-Type':'application/json'})
    t0=time.perf_counter(); first=None; text=''; count=0
    with urllib.request.urlopen(req, timeout=120) as r:
        for raw in r:
            if not raw.startswith(b'data:'): continue
            if b'[DONE]' in raw: continue
            try: d=json.loads(raw[5:]); delta=d['choices'][0].get('delta',{}).get('content') or ''
            except Exception: continue
            if delta and first is None: first=time.perf_counter()
            text += delta; count += 1
    end=time.perf_counter()
    print(json.dumps({'language':lang,'ttft_ms':round((first-t0)*1000,1) if first else None,'total_ms':round((end-t0)*1000,1),'chunks':count,'chars':len(text),'answer':text},ensure_ascii=False))
