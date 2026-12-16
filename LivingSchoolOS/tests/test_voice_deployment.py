import importlib.util,io,json,tempfile,unittest,wave,zipfile
from pathlib import Path
MODULE=Path(__file__).parents[1]/'deploy/run_voice_upgrade.py'
spec=importlib.util.spec_from_file_location('deploy_runner',MODULE);runner=importlib.util.module_from_spec(spec);spec.loader.exec_module(runner)
class DeploymentTests(unittest.TestCase):
 def test_run_id_rejects_shell_and_traversal(self):
  for value in ['../other','abc;rm','$(id)','short','a b c d']:
   with self.assertRaises(ValueError):runner.valid_id(value)
  self.assertEqual(runner.valid_id('commentator-20261211-abc123'),'commentator-20261211-abc123')
 def test_changed_live_source_blocks_switch(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);(root/'backend').mkdir();file=root/'backend/server.js';file.write_text('before');manifest={'reviewed_live':{'server.js':runner.digest(file)}};runner.verify_live(root,manifest);file.write_text('after')
   with self.assertRaises(RuntimeError):runner.verify_live(root,manifest)
 def test_payload_hash(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);(root/'deploy').mkdir();file=root/'server.js';file.write_text('reviewed');manifest={'payload':{'server.js':runner.digest(file)}};(root/'deploy/voice-upgrade-manifest.json').write_text(json.dumps(manifest));runner.verify_payload(root);file.write_text('changed')
   with self.assertRaises(ValueError):runner.verify_payload(root)
 def test_archive_traversal(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);archive=root/'bad.zip'
   with zipfile.ZipFile(archive,'w') as z:z.writestr('../unsafe','bad')
   with self.assertRaises(ValueError):runner.extract(archive,root/'out')
   self.assertFalse((root/'unsafe').exists())
 def test_raw_windows_zip_names_rejected_on_every_platform(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);archive=root/'windows.zip'
   item=zipfile.ZipInfo('backend/file.py');item.filename='backend'+chr(92)+'file.py';item.orig_filename=item.filename
   with zipfile.ZipFile(archive,'w') as z:z.writestr(item,'data')
   with self.assertRaises(ValueError):runner.extract(archive,root/'out')
 def test_wav_validation(self):
  buf=io.BytesIO()
  with wave.open(buf,'wb') as audio:audio.setnchannels(1);audio.setsampwidth(2);audio.setframerate(24000);audio.writeframes(b'\0\0'*240)
  runner.validate_wav(buf.getvalue())
  with self.assertRaises(Exception):runner.validate_wav(b'not audio')
 def test_word_error_rate(self):
  self.assertEqual(runner.wer('Hello, world!','hello world'),0);self.assertEqual(runner.wer('Hello world','hello'),.5)
 def test_preflight_checks_secure_session_not_http_port_for_websocket(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);release=root/'voice-upgrades/commentator-test';release.mkdir(parents=True);(root/'backend').mkdir();file=root/'backend/server.js';file.write_text('reviewed')
   upgrade=runner.Upgrade(root,release,'commentator-test',5,8765);upgrade.system=lambda *a,**k:True;upgrade.health=lambda *a:True;urls=[]
   upgrade.session=lambda url:urls.append(url) or True
   from unittest.mock import patch
   class Probe:
    def __enter__(self):return self
    def __exit__(self,*args):pass
    def bind(self,address):pass
   class Disk:free=20*1024**3
   with patch.object(runner.socket,'socket',return_value=Probe()),patch.object(runner.shutil,'disk_usage',return_value=Disk()):upgrade.preflight({'reviewed_live':{'server.js':runner.digest(file)}})
   self.assertEqual(urls,['wss://aichat.laskify.com/session']);self.assertTrue(upgrade.state['private_http_before'])
 def test_restore_only_reviewed_files(self):
  with tempfile.TemporaryDirectory() as temp:
   root=Path(temp);release=root/'voice-upgrades/commentator-test';(release/'results').mkdir(parents=True);(root/'backend').mkdir();backup=release/'rollback';backup.mkdir();(root/'backend/server.js').write_text('new');(backup/'server.js').write_text('old');(root/'backend/untouched.js').write_text('keep')
   upgrade=runner.Upgrade(root,release,'commentator-test',5,8765);upgrade.unit_file=root/'unit';upgrade.dropin=root/'dropin';upgrade.current=root/'current';upgrade.modified=True;upgrade.state['previous_files']={'server.js':True};upgrade.system=lambda *a,**k:True;upgrade.health=lambda *a:True;upgrade.rollback();self.assertEqual((root/'backend/server.js').read_text(),'old');self.assertEqual((root/'backend/untouched.js').read_text(),'keep');self.assertEqual(upgrade.state['status'],'rolled_back')
if __name__=='__main__':unittest.main()
