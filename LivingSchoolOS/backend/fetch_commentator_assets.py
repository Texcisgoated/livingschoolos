#!/usr/bin/env python3
"""Fetch public model assets on Ubuntu and record immutable upstream revisions."""
import argparse,hashlib,json,os,urllib.request
from pathlib import Path

def validate_sums(folder):
    sums=folder/'SHA256SUMS'
    if not sums.exists():raise RuntimeError('Quantized model has no checksum manifest')
    checked=[]
    for line in sums.read_text().splitlines():
        fields=line.split(maxsplit=1)
        if len(fields)!=2:continue
        digest,name=fields;target=(folder/name.lstrip('*')).resolve()
        if not target.is_relative_to(folder.resolve()):raise RuntimeError('Unsafe checksum path')
        if target.is_file():
            hasher=hashlib.sha256()
            with target.open('rb') as stream:
                for part in iter(lambda:stream.read(1048576),b''):hasher.update(part)
            if hasher.hexdigest()!=digest:raise RuntimeError('Checksum mismatch: '+name)
            checked.append(name)
    if not any('backbone.int8.onnx' in name for name in checked):raise RuntimeError('Backbone checksum not verified')
    return checked

def main():
    if os.name!='posix':raise SystemExit('Fetch model assets on Ubuntu only')
    parser=argparse.ArgumentParser();parser.add_argument('--root',default=str(Path.home()/'living-school-ai'));parser.add_argument('--include-int8',action='store_true');args=parser.parse_args()
    from huggingface_hub import HfApi,snapshot_download
    root=Path(args.root);out=root/'models';out.mkdir(parents=True,exist_ok=True);records={}
    manifest_url='https://raw.githubusercontent.com/VoiceStudio-Labs/voicestudio-gallery/main/manifest.json'
    with urllib.request.urlopen(manifest_url,timeout=30) as response:manifest=json.load(response)
    preset=next(x for x in manifest['items'] if x.get('id')=='feat_17_the_commentator')
    if preset['type']!='preset' or preset['language']!='English':raise RuntimeError('Unexpected official preset format')
    preset['source_manifest']=manifest_url
    destination=root/'backend/voices/the-commentator.json';destination.parent.mkdir(exist_ok=True);destination.write_text(json.dumps(preset,indent=2))
    api=HfApi();revision=api.model_info('k2-fsa/OmniVoice').sha
    snapshot_download('k2-fsa/OmniVoice',revision=revision,local_dir=out/'omnivoice')
    records['pytorch']={'license':'CC-BY-NC (upstream model card; tokenizer has separate Higgs/Meta terms)','repo':'k2-fsa/OmniVoice','revision':revision}
    if args.include_int8:
        repo='gaber/OmniVoice-ONNX-CPU-INT8';revision=api.model_info(repo).sha;folder=out/'omnivoice-int8'
        snapshot_download(repo,revision=revision,local_dir=folder,ignore_patterns=['*.py','scripts/*','eval/*'])
        records['onnx-int8']={'repo':repo,'revision':revision,'verified_files':validate_sums(folder)}
    (out/'commentator-assets.json').write_text(json.dumps(records,indent=2));print('Assets downloaded; exact revisions recorded in models/commentator-assets.json')
if __name__=='__main__':main()
