from pathlib import Path
import hashlib, json, shutil
root=Path('/home/emivisian/living-school-ai').resolve(strict=True)
live=root/'updates'
ready=root/'updates-v3-ready'
stage=root/'release-stage'
backup=root/'release-backups/v1-20261208T120439Z'
for target in (ready,stage,backup):
    if target.is_symlink() or target.parent not in (root,root/'release-backups'):
        raise RuntimeError('unexpected release path')
def check(directory,version):
    manifest=json.loads((directory/'manifest.json').read_text(encoding='utf-8'))
    data=(directory/'app-release.apk').read_bytes()
    if manifest['version_code']!=version or len(data)!=manifest['apk_size'] or hashlib.sha256(data).hexdigest()!=manifest['sha256']:
        raise RuntimeError('release integrity mismatch at '+str(directory))
check(live,3)
check(ready,1)
check(backup,1)
for target in (ready,stage):
    if target.resolve(strict=True)!=root/target.name:
        raise RuntimeError('resolved path mismatch')
    shutil.rmtree(target)
print('release-staging-removed; verified-v1-backup-retained')
