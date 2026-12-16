import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('installer', Path(__file__).parents[1] / 'deploy/install_pocket_voice.py')
installer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(installer)


class IntegrationGates(unittest.TestCase):
    def fixture(self, root):
        results = root / 'results'
        results.mkdir()
        (results / 'status.json').write_text(json.dumps({'status': 'completed'}))
        sample = results / 'test.wav'
        sample.write_bytes(b'test-checksum-payload')
        rows = [{'length': length, 'repeat': repeat, 'ok': True,
                 'time_to_first_audio_s': .5, 'real_time_factor': .5, 'peak_rss_mib': 500,
                 'sample': 'test.wav', 'sha256': hashlib.sha256(sample.read_bytes()).hexdigest()}
                for length in ('short', 'medium', 'long') for repeat in range(2)]
        report = {'device': 'cpu', 'records': rows}
        (results / 'benchmark.json').write_text(json.dumps(report))
        (root / 'assets.json').write_text(json.dumps({'files': []}))
        return report

    def test_incomplete_trial_never_activates(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.fixture(root)
            (root / 'results/status.json').write_text('{"status":"running"}')
            with self.assertRaisesRegex(RuntimeError, 'not completed'):
                installer.verify_trial(root)

    def test_latency_gate_preserves_piper(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            report = self.fixture(root)
            report['records'][0]['real_time_factor'] = 4
            (root / 'results/benchmark.json').write_text(json.dumps(report))
            with self.assertRaisesRegex(RuntimeError, 'Piper stays active'):
                installer.verify_trial(root)

    def test_missing_case_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            report = self.fixture(root)
            report['records'].pop()
            (root / 'results/benchmark.json').write_text(json.dumps(report))
            with self.assertRaisesRegex(RuntimeError, 'Missing real'):
                installer.verify_trial(root)

    def test_tampered_audio_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.fixture(root)
            (root / 'results/test.wav').write_bytes(b'changed')
            with self.assertRaisesRegex(RuntimeError, 'checksum mismatch'):
                installer.verify_trial(root)

    def test_asset_outside_trial_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.fixture(root)
            (root / 'assets.json').write_text(json.dumps({'files': [{'path': str(root.parent / 'other'), 'sha256': '0'}]}))
            with self.assertRaisesRegex(RuntimeError, 'outside isolated trial'):
                installer.verify_trial(root)


if __name__ == '__main__':
    unittest.main()
