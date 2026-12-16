import ctypes, errno, hashlib, json, os, pathlib, sys
root=pathlib.Path('/home/emivisian/living-school-ai').resolve(strict=True)
live=root/'updates'
ready=root/'updates-v4-ready'
if live.is_symlink() or ready.is_symlink() or not live.is_dir() or not ready.is_dir():
    raise RuntimeError('unexpected update directories')
mode=sys.argv[1] if len(sys.argv)==2 else ''
if mode not in ('publish','rollback'):
    raise RuntimeError('expected publish or rollback')
expected_live,expected_ready=(3,4) if mode=='publish' else (4,3)
def verify(directory,version):
    manifest=json.loads((directory/'manifest.json').read_text(encoding='utf-8'))
    apk=directory/'app-release.apk'
    if manifest['version_code']!=version or apk.stat().st_size!=manifest['apk_size']:
        raise RuntimeError('unexpected version or APK size at '+str(directory))
    if hashlib.sha256(apk.read_bytes()).hexdigest()!=manifest['sha256']:
        raise RuntimeError('APK checksum mismatch at '+str(directory))
verify(live,expected_live)
verify(ready,expected_ready)
libc=ctypes.CDLL(None,use_errno=True)
rename=libc.renameat2
rename.argtypes=[ctypes.c_int,ctypes.c_char_p,ctypes.c_int,ctypes.c_char_p,ctypes.c_uint]
rename.restype=ctypes.c_int
def swap():
    if rename(-100,os.fsencode(live),-100,os.fsencode(ready),2)!=0:
        error=ctypes.get_errno()
        raise OSError(error,os.strerror(error))
swap()
try:
    verify(live,expected_ready)
    verify(ready,expected_live)
except Exception:
    swap()
    raise
print(mode+'-atomic-directory-swap-complete live-version='+str(expected_ready))
