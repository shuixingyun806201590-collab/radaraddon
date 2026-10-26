"""Transactional tests for the one-field VS collision workaround."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile
import vs_collision_config as fix


class ConfigTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.game = Path(self.tmp.name)
        self.path = self.game / fix.RELATIVE
        self.path.parent.mkdir(parents=True)
        self.original = b'{"physics":{"lodDetail":4096,"subSteps":16,"iterations":4},"pt":{"synchronizePhysics":false},"unknown":{"keep":123}}\n'
        self.path.write_bytes(self.original)
        (self.game / 'mods').mkdir()
        self.jar('2.3.0-beta.10')

    def jar(self, version):
        with zipfile.ZipFile(self.game / 'mods/valkyrienskies-test.jar', 'w') as z:
            z.writestr('META-INF/mods.toml', f'[[mods]]\nmodId="valkyrienskies"\nversion="{version}"\n')

    def test_apply_changes_only_detail_and_preserves_backup_exactly(self):
        r = fix.apply(self.game)
        after = json.loads(self.path.read_bytes())
        self.assertEqual(after['physics']['lodDetail'], 65536)
        after['physics']['lodDetail'] = 4096
        self.assertEqual(after, json.loads(self.original))
        self.assertEqual((Path(r['backup']) / 'vs_core_server.before.json').read_bytes(), self.original)
        self.assertFalse(fix.apply(self.game)['changed'])
        fix.restore(self.game, Path(r['backup']))
        self.assertEqual(self.path.read_bytes(), self.original)

    def test_preserves_larger_budget(self):
        self.path.write_bytes(self.original.replace(b'4096', b'131072'))
        self.assertFalse(fix.apply(self.game)['changed'])

    def test_refuses_other_vs_version(self):
        self.jar('2.4.11')
        with self.assertRaises(ValueError): fix.apply(self.game)
        self.assertEqual(self.path.read_bytes(), self.original)

    def test_refuses_ambiguous_json(self):
        for content in [b'{"physics":{"lodDetail":1,"lodDetail":2}}',
                        b'{"physics":{"lodDetail":NaN}}',
                        b'{"physics":{"lodDetail":true}}',
                        b'{"physics":{"lodDetail":-1}}']:
            with self.subTest(content=content):
                self.path.write_bytes(content)
                with self.assertRaises(ValueError): fix.apply(self.game)
                self.assertEqual(self.path.read_bytes(), content)

    def test_restore_refuses_later_edit(self):
        r = fix.apply(self.game)
        edited = self.path.read_bytes().replace(b'123', b'456')
        self.path.write_bytes(edited)
        with self.assertRaises(ValueError): fix.restore(self.game, Path(r['backup']))
        self.assertEqual(self.path.read_bytes(), edited)

    def test_restore_refuses_corrupt_backup(self):
        r = fix.apply(self.game)
        after = self.path.read_bytes()
        (Path(r['backup']) / 'vs_core_server.before.json').write_bytes(b'broken')
        with self.assertRaises(ValueError): fix.restore(self.game, Path(r['backup']))
        self.assertEqual(self.path.read_bytes(), after)

    def test_replace_failure_leaves_original_and_recoverable_backup(self):
        with patch.object(fix.os, 'replace', side_effect=OSError('busy')):
            with self.assertRaises(OSError): fix.apply(self.game)
        self.assertEqual(self.path.read_bytes(), self.original)
        backups = list((self.game / 'radaraddon-backups').glob('*/vs_core_server.before.json'))
        self.assertEqual(len(backups), 1)
        self.assertEqual(backups[0].read_bytes(), self.original)

    def test_stale_stage_refuses_changed_target(self):
        self.path.write_bytes(b'edited')
        with self.assertRaises(ValueError): fix.atomic_checked(self.path, self.original, b'new')
        self.assertEqual(self.path.read_bytes(), b'edited')


if __name__ == '__main__':
    unittest.main()
