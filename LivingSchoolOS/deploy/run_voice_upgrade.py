#!/usr/bin/env python3
"""Reviewed, staged Ubuntu deployment. All inference runs here, never on the client."""
import argparse,concurrent.futures,datetime,hashlib,http.client,io,json,os,re,shutil,socket,statistics,subprocess,sys,tarfile,time,urllib.error,urllib.request,wave,zipfile
from pathlib import Path

BACKEND_FILES=('server.js','gateway.js','speech-broker.js','live-context.js')
def digest(path):return hashlib.sha256(Path(path).read_bytes()).hexdigest()
def valid_id(value):
    if not re.fullmatch(r'[a-z0-9-]{6,70}',value):raise ValueError('Invalid run identifier')
    return value

def verify_payload(folder):
    manifest=json.loads((folder/'deploy/voice-upgrade-manifest.json').read_text(encoding='utf-8-sig'))
    for name,expected in manifest['payload'].items():
        path=(folder/name).resolve()
        if not path.is_relative_to(folder.resolve()) or digest(path)!=expected:raise ValueError('Payload checksum mismatch: '+name)
    return manifest

def verify_live(root,manifest):
    for name,expected in manifest['reviewed_live'].items():
        if digest(root/'backend'/name)!=expected:raise RuntimeError('Live '+name+' changed after the reviewed snapshot. Nothing has been switched.')

def extract(archive,target):
    target.mkdir(parents=True,exist_ok=False)
    with zipfile.ZipFile(archive) as source:
        for item in source.infolist():
            name=item.orig_filename
            if '\\' in name or Path(name).is_absolute() or not (target/name).resolve().is_relative_to(target.resolve()):raise ValueError('Unsafe archive entry')
        source.extractall(target)

class Upgrade:
    def __init__(self,root,release,run_id,budget,port):
        self.root=root;self.release=release;self.run_id=run_id;self.budget=budget;self.backend_port=port
        self.results=release/'results';self.results.mkdir(exist_ok=True);self.backup=release/'rollback';self.backup.mkdir(exist_ok=True)
        self.unit='living-school-commentator-'+run_id+'.service';self.unit_file=Path.home()/'.config/systemd/user'/self.unit
        self.dropin=Path.home()/'.config/systemd/user/living-school-ai.service.d/90-livingschool-commentator.conf'
        self.current=root/'voice-upgrade-current.json';self.log=self.results/'deployment.log'
        self.state={'run_id':run_id,'backend_port':port,'status':'preparing','deployed':False,'measurements':[],'errors':[]}
        self.modified=False;self.canary_started=False
    def save(self):
        (self.results/'deployment.json').write_text(json.dumps(self.state,indent=2))
    def phase(self,value):
        self.state['phase']=value;self.save();print(value,flush=True)
    def run(self,args,env=None,timeout=600,capture=False):
        options={'cwd':self.release,'env':env or os.environ.copy(),'timeout':timeout,'text':True}
        if capture:return subprocess.run([str(x) for x in args],check=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,**options).stdout
        with self.log.open('a') as log:
            log.write('\nRUN: '+' '.join(str(x) for x in args)+'\n');log.flush();subprocess.run([str(x) for x in args],check=True,stdout=log,stderr=subprocess.STDOUT,**options)
    def system(self,*args,check=True):
        return subprocess.run(['systemctl','--user',*args],check=check,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode==0
    def request(self,path,body=None,timeout=30,worker=False,raw=False):
        port=self.worker_port if worker else self.backend_port;headers={}
        if not worker:headers['Authorization']='Bearer '+(self.root/'auth.token').read_text().strip()
        if body is None:data=None
        elif isinstance(body,bytes):data=body;headers['Content-Type']='audio/wav'
        else:data=json.dumps(body).encode();headers['Content-Type']='application/json'
        req=urllib.request.Request(f'http://127.0.0.1:{port}'+path,data=data,headers=headers)
        with urllib.request.urlopen(req,timeout=timeout) as response:result=response.read()
        return result if raw else json.loads(result)
    def health(self,seconds=45):
        until=time.monotonic()+seconds
        while time.monotonic()<until:
            try:
                value=self.request('/health',timeout=3)
                if value.get('ok') and value.get('llama'):return True
            except Exception:pass
            time.sleep(1)
        raise RuntimeError('Existing AI backend health check failed')
    def session(self,url):
        try:self.run(['node',self.release/'deploy/check_voice_session.js',self.root,url],timeout=20);return True
        except Exception:return False
    def preflight(self,manifest):
        self.phase('Checking reviewed snapshot, baseline health and resources')
        verify_live(self.root,manifest)
        if not self.system('is-active','--quiet','living-school-ai.service'):raise RuntimeError('Existing backend is not active')
        self.health()
        self.state['public_session_before']=self.session('wss://aichat.laskify.com/session')
        self.state['private_http_before']=True
        if not self.state['public_session_before']:raise RuntimeError('Authenticated secure session failed before changes')
        if shutil.disk_usage(self.release).free<12*1024**3:raise RuntimeError('At least 12 GiB of free disk space is required for isolated assets and wheels')
        self.worker_port=None
        for port in range(3901,3911):
            with socket.socket() as probe:
                try:probe.bind(('127.0.0.1',port));self.worker_port=port;break
                except OSError:continue
        if self.worker_port is None:raise RuntimeError('No free private worker port in 3901-3910')
        self.save()
    def environment(self):
        self.phase('Creating isolated Python 3.12 CPU environment; live backend stays running')
        bootstrap=self.release/'bootstrap';self.run([sys.executable,'-m','venv',bootstrap])
        base=bootstrap/'bin/python';env=os.environ.copy();env.update(PIP_INDEX_URL='https://pypi.org/simple',UV_PYTHON_INSTALL_DIR=str(self.release/'python'),UV_CACHE_DIR=str(self.release/'uv-cache'),CUDA_VISIBLE_DEVICES='',OMP_NUM_THREADS='2',MKL_NUM_THREADS='2')
        self.run([base,'-m','pip','install','uv'],env=env)
        self.venv=self.release/'venv';self.run([bootstrap/'bin/uv','venv','--python','3.12','--seed',self.venv],env=env)
        self.python=self.venv/'bin/python';self.env=env
        self.run([self.python,'-m','pip','install','--index-url','https://download.pytorch.org/whl/cpu','torch==2.8.0','torchaudio==2.8.0'],env=env,timeout=1200)
        constraints=self.release/'torch-constraints.txt';constraints.write_text('torch==2.8.0\ntorchaudio==2.8.0\n')
        self.run([self.python,'-m','pip','install','-c',constraints,'omnivoice==0.2.1','onnxruntime==1.27.0','soundfile','numpy','psutil','huggingface_hub'],env=env,timeout=1200)
        self.run([self.python,'-c',"import torch; assert torch.version.cuda is None, 'CPU-only build required';print(torch.__version__)"],env=env)
        frozen=self.run([self.python,'-m','pip','freeze'],env=env,capture=True);(self.results/'python-packages.txt').write_text(frozen)
    def assets(self):
        self.phase('Downloading official preset and model assets; recording license evidence and checksums')
        self.run([self.python,self.release/'backend/fetch_commentator_assets.py','--root',self.release,'--include-int8'],env=self.env,timeout=2400)
        self.run([self.python,self.release/'deploy/verify_voice_licenses.py',self.release],env=self.env,timeout=120)
        self.env['HF_HUB_OFFLINE']='1';self.env['TRANSFORMERS_OFFLINE']='1';self.env['CUDA_VISIBLE_DEVICES']=''
    def benchmark(self):
        self.phase('Generating real CPU samples: PyTorch FP32 then ONNX INT8; this can take several minutes')
        import_env=self.env.copy()
        for engine,model in [('pytorch','omnivoice'),('onnx-int8','omnivoice-int8')]:
            self.health()
            import_env['OMNIVOICE_MODEL']=str(self.release/'models'/model)
            output=self.results/(engine+'.json')
            try:self.run([self.python,self.release/'backend/benchmark_commentator.py','--engine',engine,'--threads','2','--steps','8','16','--repeat','2','--case-timeout','180','--output',output],env=import_env,timeout=4500)
            except Exception as exc:self.state['errors'].append({'engine':engine,'error':str(exc)})
            if output.exists():self.state['measurements'].append(json.loads(output.read_text()))
            self.save();self.health()
        if not any(row.get('ok') for data in self.state['measurements'] for row in data['records']):raise RuntimeError('Neither engine generated valid audio. Backend has not been changed.')
    def intelligibility(self):
        self.phase('Checking generated sample intelligibility using the existing Ubuntu transcription endpoint')
        for data in self.state['measurements']:
            for steps in [8,16]:
                row=next((x for x in data['records'] if x.get('ok') and x['length']=='medium' and x['steps']==steps),None)
                if not row:continue
                try:
                    transcript=self.request('/transcribe',(self.results/row['sample']).read_bytes(),timeout=120).get('text','')
                    row['transcript']=transcript;row['word_error_rate']=wer(row['text'],transcript)
                except Exception as exc:row['quality_check_error']=str(exc)
        self.save()
    def choose(self):
        options=[]
        for data in self.state['measurements']:
            for steps in [8,16]:
                rows=[x for x in data['records'] if x.get('ok') and x['steps']==steps]
                if set(x['length'] for x in rows)!={'short','medium','long'}:continue
                if len(rows)!=6:continue
                error=next((x.get('word_error_rate') for x in rows if 'word_error_rate' in x),None)
                options.append({'engine':data['engine'],'steps':steps,'first_audio_s':statistics.median(x['time_to_first_audio_s'] for x in rows),'worst_first_audio_s':max(x['time_to_first_audio_s'] for x in rows),'peak_rss_mib':max(x['peak_rss_mib'] for x in rows),'word_error_rate':error,'eligible':error is not None and error<=.35 and max(x['time_to_first_audio_s'] for x in rows)<=self.budget and max(x['peak_rss_mib'] for x in rows)<4600})
        if not options:raise RuntimeError('No engine completed all short/medium/long benchmarks; no live switch')
        eligible=[x for x in options if x['eligible']]
        if eligible:chosen=min(eligible,key=lambda x:(x['first_audio_s'],x['peak_rss_mib']))
        else:chosen=min(options,key=lambda x:(x['engine']!='pytorch',x['first_audio_s']))
        self.state['candidates']=options;self.state['selected']=chosen;self.state['primary_enabled']=bool(eligible);self.save()
    def install_canary(self):
        self.phase('Starting the selected private worker, with a resident warm model')
        chosen=self.state['selected'];model='omnivoice-int8' if chosen['engine']=='onnx-int8' else 'omnivoice'
        cache=self.release/'runtime-cache';cache.mkdir(exist_ok=True)
        unit=f'''[Unit]
Description=LivingSchoolOS Commentator CPU {self.run_id}
After=network-online.target
[Service]
Type=simple
WorkingDirectory={self.release}
ExecStart={self.python} {self.release}/backend/commentator_worker.py
Environment=CUDA_VISIBLE_DEVICES=
Environment=HF_HUB_OFFLINE=1
Environment=TRANSFORMERS_OFFLINE=1
Environment=OMNIVOICE_ENGINE={chosen['engine']}
Environment=OMNIVOICE_MODEL={self.release}/models/{model}
Environment=OMNIVOICE_THREADS=2
Environment=OMNIVOICE_NUM_STEPS={chosen['steps']}
Environment=OMNIVOICE_PORT={self.worker_port}
Environment=OMNIVOICE_MAX_SECONDS={self.budget}
Environment=OMP_NUM_THREADS=2
Environment=MKL_NUM_THREADS=2
Environment=PYTHONDONTWRITEBYTECODE=1
Environment=XDG_CACHE_HOME={cache}
Environment=NUMBA_CACHE_DIR={cache}/numba
Environment=HF_HOME={cache}/huggingface
Environment=TORCH_HOME={cache}/torch
ReadWritePaths={cache}
Nice=10
Restart=on-failure
RestartSec=5
NoNewPrivileges=yes
PrivateTmp=yes
ProtectSystem=strict
ProtectHome=read-only
CPUQuota=200%
MemoryMax=6G
[Install]
WantedBy=default.target
'''
        self.unit_file.parent.mkdir(parents=True,exist_ok=True);self.unit_file.write_text(unit);self.system('daemon-reload');self.system('start',self.unit);self.canary_started=True
        self.wait_worker()
    def wait_worker(self):
        until=time.monotonic()+240
        while time.monotonic()<until:
            try:
                value=self.request('/health',worker=True,timeout=2)
                if value.get('ready'):return value
            except Exception:pass
            time.sleep(2)
        raise RuntimeError('CPU worker did not become ready; existing backend is unchanged')
    def canary_checks(self):
        self.phase('Testing private worker residency, cancellation and generated audio')
        before=self.wait_worker()
        if self.state['primary_enabled']:
            for index in range(2):
                audio=self.request('/v1/audio/speech',{'input':'Hello.','voice':'The Commentator','language':'English','id':'resident-'+str(index)},worker=True,raw=True,timeout=self.budget+3)
                validate_wav(audio);(self.results/f'worker-warm-{index}.wav').write_bytes(audio)
                after=self.request('/health',worker=True)
                if after['pid']!=before['pid']:raise RuntimeError('Worker reloaded between warm requests')
            self.state['resident_pid_verified']=before['pid']
        job='cancel-check-'+self.run_id
        with concurrent.futures.ThreadPoolExecutor(max_workers=1) as pool:
            future=pool.submit(self.request,'/v1/audio/speech',{'input':'This sentence tests cancellation during local speech generation. '*30,'id':job},self.budget+4,True,True)
            time.sleep(.25);started=time.perf_counter();cancelled=self.request('/v1/audio/cancel',{'id':job},worker=True,timeout=3)
            self.state['worker_cancel_ack_ms']=(time.perf_counter()-started)*1000;self.state['worker_cancelled']=cancelled.get('cancelled',False)
            if not self.state['worker_cancelled']:raise RuntimeError('Worker did not acknowledge active cancellation')
            try:future.result(timeout=self.budget+5)
            except Exception:pass
        self.wait_worker();self.save()
    def switch(self,manifest):
        self.phase('Checking snapshot again and backing up exactly the files to be changed')
        verify_live(self.root,manifest)
        old={}
        for name in BACKEND_FILES:
            target=self.root/'backend'/name;old[name]=target.exists()
            if target.exists():shutil.copy2(target,self.backup/name)
        self.state['previous_files']=old;self.state['dropin_existed']=self.dropin.exists()
        if self.dropin.exists():shutil.copy2(self.dropin,self.backup/'backend-dropin.conf')
        self.state['current_existed']=self.current.exists()
        if self.current.exists():
            shutil.copy2(self.current,self.backup/'previous-current.json')
            previous=json.loads(self.current.read_text());old_unit=previous.get('unit','')
            if re.fullmatch(r'living-school-commentator-[a-z0-9-]+[.]service',old_unit):self.state['previous_worker_unit']=old_unit;self.state['previous_worker_active']=self.system('is-active','--quiet',old_unit,check=False)
        self.save();self.modified=True
        for name in BACKEND_FILES:atomic_copy(self.release/name,self.root/'backend'/name)
        self.dropin.parent.mkdir(parents=True,exist_ok=True)
        self.dropin.write_text('[Service]\nEnvironment=OMNIVOICE_URL=http://127.0.0.1:'+str(self.worker_port)+'\nEnvironment=OMNIVOICE_FIRST_AUDIO_MS='+str(int(self.budget*1000))+'\nEnvironment=OMNIVOICE_ENABLED='+('1' if self.state['primary_enabled'] else '0')+'\n')
        self.system('daemon-reload');self.system('restart','living-school-ai.service');self.health(90)
        until=time.monotonic()+60
        while True:
            try:
                answer=self.request('/chat',{'message':'Reply with only OK.','session':'deployment-'+self.run_id},timeout=15)
                if answer.get('answer'):break
            except Exception:
                if time.monotonic()>=until:raise RuntimeError('Chat backend did not become ready after switch')
            time.sleep(1)
        self.state['private_http_after']=True
        self.state['public_session_after']=self.session('wss://aichat.laskify.com/session')
        if not self.state['public_session_after']:raise RuntimeError('Authenticated secure Cloudflare session regressed after switch')
        self.phase('Generating backend audio and verifying automatic Piper fallback')
        audio=self.request('/tts',{'text':'Hello from your Ubuntu school robot.','language':'en'},timeout=self.budget+35,raw=True)
        validate_wav(audio);(self.results/'backend-sample.wav').write_bytes(audio)
        self.run(['node',self.release/'deploy/check_voice_fallback.js',self.root,self.results/'fallback-sample.wav'],timeout=40)
        self.run(['node',self.release/'deploy/check_voice_stream.js',self.root,'wss://aichat.laskify.com/session'],timeout=90)
        self.system('enable',self.unit)
        linger=self.run(['loginctl','show-user',os.environ.get('USER','emivisian'),'-p','Linger'],capture=True).strip()
        self.state['persistent_user_startup_verified']=linger=='Linger=yes'
        if not self.state['persistent_user_startup_verified']:raise RuntimeError('User lingering is disabled; persistent boot startup was not established')
        self.current.write_text(json.dumps({'run_id':self.run_id,'release':str(self.release),'unit':self.unit,'worker_port':self.worker_port,'primary_enabled':self.state['primary_enabled']},indent=2))
        old_unit=self.state.get('previous_worker_unit')
        if old_unit and old_unit!=self.unit:self.system('disable','--now',old_unit,check=False)
        self.state.update(status='deployed',deployed=True,rollback_command=f'python3 {self.release}/deploy/run_voice_upgrade.py --rollback {self.run_id} --backend-port {self.backend_port}')
        self.save()
    def rollback(self):
        self.phase('Restoring the reviewed backend backup')
        if self.modified:
            for name,existed in self.state.get('previous_files',{}).items():
                target=self.root/'backend'/name
                if existed:atomic_copy(self.backup/name,target)
                elif target.exists():target.unlink()
            if self.state.get('dropin_existed'):atomic_copy(self.backup/'backend-dropin.conf',self.dropin)
            elif self.dropin.exists():self.dropin.unlink()
            if self.state.get('current_existed'):atomic_copy(self.backup/'previous-current.json',self.current)
            elif self.current.exists():self.current.unlink()
        self.system('disable','--now',self.unit,check=False)
        if self.unit_file.exists():self.unit_file.unlink()
        self.system('daemon-reload',check=False)
        if self.modified:
            if self.state.get('previous_worker_active') and self.state.get('previous_worker_unit'):self.system('enable','--now',self.state['previous_worker_unit'],check=False)
            self.system('restart','living-school-ai.service',check=False);self.health(90)
        self.state.update(status='rolled_back',deployed=False);self.save()
    def report(self):
        lines=['# Ubuntu Commentator results',f"Status: {self.state['status']}",f"Host: {socket.gethostname()}",'','All audio and inference measurements below were produced on Ubuntu.','', '| Engine | Steps | Length | Generation s | First audio s | Peak RSS MiB | CPU % (one core=100) | RTF |','| --- | --- | --- | --- | --- | --- | --- | --- |']
        for data in self.state['measurements']:
            for row in data['records']:
                if row.get('ok'):lines.append(f"| {data['engine']} | {row['steps']} | {row['length']} #{row['repeat']} | {row['generation_s']:.3f} | {row['time_to_first_audio_s']:.3f} | {row['peak_rss_mib']:.1f} | {row['cpu_percent_one_core_100']:.1f} | {row['real_time_factor']:.3f} |")
                else:lines.append(f"| {data['engine']} | {row['steps']} | {row['length']} | Failed/timed out | - | - | - | - |")
        lines+=['','Model load and warm-up times, actual transcripts and hardware details are in the JSON files.','Naturalness requires listening to the exported samples; ASR word error rate is only an intelligibility check.','Sentence TTS begins after answer text is available; this is not LLM-token streaming.','',f"Primary Commentator enabled: {self.state.get('primary_enabled','not switched')}",f"Selected: {json.dumps(self.state.get('selected',{}))}",f"Rollback: {self.state.get('rollback_command','no live switch performed')}",'','The inference and benchmark processes use CPU only. No Windows GPU or cloud TTS is used.']
        if not self.state.get('primary_enabled'):lines+=['','Piper remains the default because no fully measured candidate met the first-audio/intelligibility/RAM gate. The Commentator samples remain available for listening.']
        (self.results/'REPORT.md').write_text('\n'.join(lines))

def atomic_copy(source,target):
    target.parent.mkdir(parents=True,exist_ok=True);temp=target.with_name(target.name+'.voice-new');shutil.copy2(source,temp);os.replace(temp,target)
def validate_wav(data):
    with wave.open(io.BytesIO(data)) as audio:
        if audio.getnframes()<=0 or audio.getnchannels()!=1:raise RuntimeError('Invalid generated WAV')
def wer(expected,actual):
    clean=lambda x:re.findall(r"[a-z0-9]+",x.lower())
    a,b=clean(expected),clean(actual);previous=list(range(len(b)+1))
    for i,word in enumerate(a,1):
        row=[i]
        for j,value in enumerate(b,1):row.append(min(row[-1]+1,previous[j]+1,previous[j-1]+(word!=value)))
        previous=row
    return previous[-1]/max(1,len(a))

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--archive');parser.add_argument('--run-id');parser.add_argument('--rollback');parser.add_argument('--budget',type=float,default=5);parser.add_argument('--backend-port',type=int,default=8765);parser.add_argument('--review-only');args=parser.parse_args()
    if args.review_only:
        manifest=verify_payload(Path(args.review_only).resolve());print('Payload verified: '+str(len(manifest['payload']))+' reviewed files');return
    if os.name!='posix':raise SystemExit('Deployment and inference must run on Ubuntu')
    os.umask(0o077);root=Path.home()/'living-school-ai'
    import fcntl,signal
    lock=(root/'.voice-upgrade.lock').open('a')
    try:fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
    except BlockingIOError:raise SystemExit('Another voice deployment or rollback is already running')
    def interrupted(signum,frame):raise KeyboardInterrupt('Deployment interrupted; restoring live backup if needed')
    signal.signal(signal.SIGTERM,interrupted);signal.signal(signal.SIGHUP,interrupted)
    run_id=valid_id(args.rollback or args.run_id or '')
    release=root/'voice-upgrades'/run_id
    if args.rollback:
        current=root/'voice-upgrade-current.json'
        if current.exists() and json.loads(current.read_text()).get('run_id')!=run_id:raise RuntimeError('Refusing to overwrite a newer deployment during rollback')
        upgrade=Upgrade(root,release,run_id,args.budget,args.backend_port);upgrade.state=json.loads((release/'results/deployment.json').read_text());upgrade.modified=upgrade.state.get('deployed',False);upgrade.rollback();upgrade.report();return
    if not 1<=args.budget<=20:raise ValueError('Budget must be between 1 and 20 seconds')
    extract(Path(args.archive),release);manifest=verify_payload(release);upgrade=Upgrade(root,release,run_id,args.budget,args.backend_port)
    try:
        upgrade.preflight(manifest);upgrade.environment();upgrade.assets();upgrade.benchmark();upgrade.intelligibility();upgrade.choose();upgrade.install_canary();upgrade.canary_checks();upgrade.switch(manifest)
    except BaseException as exc:
        upgrade.state['errors'].append({'phase':upgrade.state.get('phase'),'error':str(exc)});upgrade.save()
        if upgrade.modified or upgrade.canary_started:
            try:upgrade.rollback()
            except Exception as error:upgrade.state['rollback_error']=str(error);upgrade.state['status']='rollback_failed';upgrade.save()
        else:upgrade.state['status']='failed_before_switch';upgrade.save()
        print('Deployment did not complete: '+str(exc),flush=True);upgrade.report();raise
    upgrade.report();print('Actual results: '+str(upgrade.results),flush=True)
if __name__=='__main__':main()
