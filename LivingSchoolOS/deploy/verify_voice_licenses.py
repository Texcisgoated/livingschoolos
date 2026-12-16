#!/usr/bin/env python3
"""Verify and archive inspected public license evidence; does not accept gated agreements."""
import hashlib,importlib.metadata,json,sys
from pathlib import Path

def main(root):
    root=Path(root);records={'scope':'private non-commercial school evaluation; no commercial clearance','evidence':[],'software':{}}
    required=[('models/omnivoice/README.md',['CC-BY-NC','Apache']),('models/omnivoice/audio_tokenizer/LICENSE',['BOSON','Meta']),('models/omnivoice-int8/LICENSE-HIGGS-AUDIO-2.txt',['BOSON']),('models/omnivoice-int8/LICENSE-LLAMA3.txt',['Llama'])]
    evidence=root/'results/licenses';evidence.mkdir(parents=True,exist_ok=True)
    for name,markers in required:
        file=root/name
        if not file.exists():raise RuntimeError('Missing required upstream license evidence: '+name)
        text=file.read_text(encoding='utf-8-sig')
        if not all(x.casefold() in text.casefold() for x in markers):raise RuntimeError('License terms differ from reviewed evidence: '+name)
        target=evidence/name.replace('/','__');target.write_bytes(file.read_bytes());records['evidence'].append({'path':name,'sha256':hashlib.sha256(file.read_bytes()).hexdigest()})
    preset=json.loads((root/'backend/voices/the-commentator.json').read_text(encoding='utf-8-sig'))
    if preset.get('id')!='feat_17_the_commentator' or preset.get('license')!='OpenRAIL-M':raise RuntimeError('Preset license metadata differs from review')
    records['preset_license']='OpenRAIL-M (official gallery metadata; full preset-specific text was not supplied by the manifest)'
    records['limitations']=['Model/tokenizer terms remain separate from code licenses.','VoiceStudio AGPL UI/backend is not bundled.','The community Python runner is not downloaded or executed; the local adapter is original integration code.','Naturalness and voice similarity require listening; intelligibility tests do not establish them.']
    for name in ['omnivoice','torch','torchaudio','onnxruntime','numpy','soundfile','psutil','huggingface-hub','transformers']:
        metadata=importlib.metadata.metadata(name);records['software'][name]={'version':importlib.metadata.version(name),'license':metadata.get('License-Expression') or metadata.get('License'),'classifiers':[x for x in metadata.get_all('Classifier',[]) if x.startswith('License')]}
    (root/'results/license-review.json').write_text(json.dumps(records,indent=2));print('Reviewed license markers and exact evidence archived; no gated license acceptance performed.')
if __name__=='__main__':main(sys.argv[1])
