"""Check asset identity and pause/resume checkpoints without local inference."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('pocket_trial', Path(__file__).parents[1] / 'deploy/run_pocket_trial.py')
trial = importlib.util.module_from_spec(spec)
spec.loader.exec_module(trial)


class PocketTrialTest(unittest.TestCase):
    def test_official_mit_without_heading_is_valid(self):
        trial.verify_mit_text(trial.MIT_BODY.encode())

    def test_mit_wrapping_and_optional_heading(self):
        trial.verify_mit_text(('MIT License\nCopyright Example\n' + trial.MIT_BODY.replace(' ', '\n')).encode())

    def test_title_or_partial_license_is_not_enough(self):
        for text in ('MIT License', 'Permission is hereby granted, free of charge',
                     trial.MIT_BODY.replace('shall be included', 'may be omitted')):
            with self.assertRaises(RuntimeError):
                trial.verify_mit_text(text.encode())

    def test_pinned_hf_reference_keeps_revision(self):
        self.assertEqual(trial.hf_uri('hf://kyutai/pocket-tts/models/test.safetensors@abc123'),
                         ('kyutai/pocket-tts', 'models/test.safetensors', 'abc123'))

    def test_bad_asset_paths_rejected(self):
        for uri in ('hf://kyutai/model/../secret', 'https://evil/model', 'hf://kyutai/model//root'):
            with self.assertRaises(ValueError):
                trial.hf_uri(uri)

    def test_only_completed_case_skipped_on_resume(self):
        report = {'records': [{'length': 'short', 'repeat': 0, 'ok': True},
                              {'length': 'medium', 'repeat': 0, 'ok': False}]}
        self.assertTrue(trial.case_done(report, 'short', 0))
        self.assertFalse(trial.case_done(report, 'short', 1))
        self.assertFalse(trial.case_done(report, 'medium', 0))

    def test_atomic_checkpoint_retains_previous_records(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'checkpoint.json'
            trial.write_json(path, {'records': [1]})
            trial.write_json(path, {'records': [1, 2]})
            self.assertEqual(json.loads(path.read_text())['records'], [1, 2])
            self.assertFalse(path.with_suffix('.tmp').exists())


if __name__ == '__main__':
    unittest.main()
