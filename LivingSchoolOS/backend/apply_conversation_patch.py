#!/usr/bin/env python3
"""Patch only conversation behavior in the installed server, preserving live model configuration."""
from pathlib import Path
import datetime, shutil, subprocess
root=Path.home()/'living-school-ai'/'backend'
target=root/'server.js'
source=target.read_text(encoding='utf-8')
original=source
marker="const { createGateway } = require('./gateway');"
if "require('./live-context')" not in source:
    if marker not in source:raise SystemExit('Server layout changed; no live file modified')
    source=source.replace(marker,marker+"\nconst {liveAnswer,PERSONALITY}=require('./live-context');",1)
start=source.find('  const personality=')
if start<0:raise SystemExit('Personality section missing; no live file modified')
end=source.find('\n',start)
source=source[:start]+'  const personality=PERSONALITY;'+source[end:]
marker='  const prior = history.get(session) || [];'
if 'const live=await liveAnswer(message)' not in source:
    if marker not in source:raise SystemExit('Conversation layout changed; no live file modified')
    source=source.replace(marker,marker+"\n  const live=await liveAnswer(message);\n  if(live){history.set(session,[...prior,{role:'user',content:message},{role:'assistant',content:live.answer}].slice(-6));return {...live,language:languageOf(message),expression:'neutral',expression_duration_ms:1200};}",1)
if 'Current date and time (Asia/Riyadh)' not in source:
    marker="' Environmental context: '"
    if marker not in source:raise SystemExit('Context layout changed; no live file modified')
    source=source.replace(marker,"' Current date and time (Asia/Riyadh): '+new Intl.DateTimeFormat('en-GB',{timeZone:'Asia/Riyadh',dateStyle:'full',timeStyle:'short'}).format(new Date())+'. Environmental context: '",1)
source=source.replace('confidence:transcript.confidence,answer:response.answer,wav','confidence:transcript.confidence,answer:response.answer,expression:response.expression,expression_duration_ms:response.expression_duration_ms,source:response.source,wav')
source=source.replace('smile|happy|glad','smile|smirk|happy|glad')
candidate=root/'server.conversation-candidate.js';candidate.write_text(source,encoding='utf-8')
module=root/'live-context.next.js';subprocess.run(['node','--check',str(candidate)],check=True);subprocess.run(['node','--check',str(module)],check=True)
stamp=datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
backup=root/('server.js.before-conversation-'+stamp);shutil.copy2(target,backup)
live=root/'live-context.js';module_backup=root/('live-context.js.before-'+stamp)
if live.exists():shutil.copy2(live,module_backup)
try:
    shutil.copy2(module,live);candidate.replace(target)
    subprocess.run(['systemctl','--user','restart','living-school-ai.service'],check=True)
    subprocess.run(['systemctl','--user','is-active','--quiet','living-school-ai.service'],check=True)
except Exception:
    shutil.copy2(backup,target)
    if module_backup.exists():shutil.copy2(module_backup,live)
    subprocess.run(['systemctl','--user','restart','living-school-ai.service'])
    raise
print('Conversation backend updated; backup: '+str(backup))
