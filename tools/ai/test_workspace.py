"""Regression checks for summaries: grouping must not hide distinct root causes."""
import gzip
import io
import re
import sys
import tempfile
import unittest
import zipfile
from argparse import Namespace
from pathlib import Path

from workspace import (
    artifact_jar_name,
    deploy_log,
    dual_identity_jars,
    sequential_packets,
    summarize,
)


class SummaryTests(unittest.TestCase):
    def sample(self, content, gz=False, **kwargs):
        with tempfile.TemporaryDirectory() as folder:
            p = Path(folder) / ('sample.log.gz' if gz else 'sample.log')
            if gz:
                with gzip.open(p, 'wt', encoding='utf-8') as f:
                    f.write(content)
            else:
                p.write_text(content, encoding='utf-8')
            return summarize(p, **kwargs)

    def test_group_repeated_stacks_across_threads_preserve_rare_cause(self):
        content = ''.join(
            f'[10:00:0{i}] [Thread-{i}/ERROR] [the_vmod/]: Failed to load block entity\n'
            "java.lang.AssertionError: Shouldn't be called\n"
            '\tat net.spaceeye.FakeLevel.getChunkSource(FakeLevel.java:243)\n'
            for i in range(3)
        )
        content += ('[10:01:00] [Thread-9/ERROR] [the_vmod/]: Failed to load block entity\n'
                    'java.lang.RuntimeException: No net handler found\n')
        r = self.sample(content)
        self.assertEqual((r['events'], r['unique']), (4, 2))
        self.assertEqual(r['groups'][0]['count'], 3)
        rare = self.sample(content, match='No net handler')
        self.assertEqual(rare['matched'], 1)
        self.assertEqual(rare['groups'][0]['count'], 1)

    def test_nested_root_causes_remain_distinct(self):
        content = ''
        for cause in ('java.lang.IllegalStateException: closed', 'java.lang.NullPointerException: missing'):
            content += ('[10:00:00] [Server thread/ERROR] [app/]: Task failed\n'
                        'java.lang.RuntimeException: wrapper\n'
                        '\tat com.yourname.radaraddon.Work.run(Work.java:1)\n'
                        f'Caused by: {cause}\n')
        r = self.sample(content)
        self.assertEqual(r['unique'], 2)
        self.assertTrue(all(g['project_frames'] for g in r['groups']))

    def test_gzip_unicode_and_no_info_credentials(self):
        content = ('[10:00:00] [main/INFO] Start --accessToken private-secret\n'
                   '[10:00:01] [main/ERROR] [模组/]: 加载失败\njava.lang.AssertionError: 状态\n')
        r = self.sample(content, gz=True)
        self.assertEqual(r['events'], 1)
        self.assertIn('加载失败', r['groups'][0]['message'])
        self.assertNotIn('private-secret', str(r))

    def test_crash_report_without_log_prefix(self):
        r = self.sample('---- Crash Report ----\nDescription: Ticking\n\n'
                        'java.lang.NoClassDefFoundError: mod/Worker\n'
                        '\tat mod.Main.tick(Main.java:12)\n'
                        'Caused by: java.lang.ClassNotFoundException: mod.Worker\n')
        self.assertEqual(r['events'], 1)
        self.assertIn('ClassNotFoundException', r['groups'][0]['causes'][-1])

    def test_packet_count_includes_fully_qualified_names_and_ignores_comments(self):
        source = ('INSTANCE.registerMessage(id++, First.class, a,b,c);\n'
                  'INSTANCE.registerMessage(\n id++, com.mod.FullyQualified.class, a,b,c);\n'
                  '// INSTANCE.registerMessage(id++, Disabled.class, a,b,c);\n'
                  '/* INSTANCE.registerMessage(id++, Other.class, a,b,c); */\n'
                  'String url="https://example.test";\n'
                  'String example="INSTANCE.registerMessage(id++, Fake.class, a,b,c);";\n'
                  'INSTANCE.registerMessage(id++, Last.class, a,b,c);')
        self.assertEqual(sequential_packets(source), ['First', 'com.mod.FullyQualified', 'Last'])


def _write_jar(path: Path, commit: str, dirty: str, extra: str | None = None, *, sealed: bool = True, works: tuple[str, ...] = (), dats: tuple[str, ...] | None = None) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    props = f'version=1.0.0\ncommit={commit}\ndirty={dirty}\nbuilt=2026-10-15T00:00:00Z\n'
    props += 'seal=aes-gcm\nsealKey=abcd1234\n' if extra is None else extra
    if dats is None:
        dats = ('assets/radaraddon/seal/f.dat', 'assets/radaraddon/seal/r.dat', 'assets/radaraddon/seal/p.dat') if sealed else ()
    with zipfile.ZipFile(path, 'w') as zipped:
        zipped.writestr('radaraddon/build.properties', props)
        for name in dats:
            zipped.writestr(name, b'')
        for name in works:
            zipped.writestr(name, b'class')


class DeployLogTests(unittest.TestCase):
    def setUp(self):
        self._err, self._out = io.StringIO(), io.StringIO()
        self._old_err, self._old_out = sys.stderr, sys.stdout
        sys.stderr, sys.stdout = self._err, self._out

    def tearDown(self):
        sys.stderr, sys.stdout = self._old_err, self._old_out

    def _run(self, commit, versions, packs, log_path, note=''):
        return deploy_log(Namespace(commit=commit, note=note), versions=versions, packs=packs, log_path=log_path)

    def test_rejects_missing_commit(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            failed = self._run('', root, ['pack'], root / 'log.md')
            self.assertTrue(failed)
            self.assertIn('--commit', self._err.getvalue())

    def test_rejects_dirty_jar(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            jar = root / 'p' / 'mods' / artifact_jar_name()
            _write_jar(jar, 'abc123def456', 'true')
            failed = self._run('abc123def456', root, ['p'], root / 'log.md')
            self.assertTrue(failed)
            self.assertIn('dirty', self._err.getvalue())
            self.assertFalse((root / 'log.md').exists())

    def test_rejects_commit_mismatch(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            jar = root / 'p' / 'mods' / artifact_jar_name()
            _write_jar(jar, 'abc123def456', 'false')
            failed = self._run('deadbee', root, ['p'], root / 'log.md')
            self.assertTrue(failed)
            self.assertIn('does not match', self._err.getvalue())
            self.assertFalse((root / 'log.md').exists())

    def test_writes_row_with_eo_protocol(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            log = root / 'log.md'
            jar = root / 'p' / 'mods' / artifact_jar_name()
            _write_jar(jar, 'abc123def456', 'false')
            failed = self._run('abc123def45699', root, ['p'], log)
            self.assertFalse(failed)
            text = log.read_text(encoding='utf-8')
            java = Path(__file__).resolve().parents[2] / 'src/main/java/com/yourname/radaraddon'
            for channel, path, field in (
                ('eo', 'eo/net/EoNetwork.java', 'VERSION'),
                ('main', 'network/RadarAddonNetwork.java', 'PROTOCOL_VERSION'),
                ('bread', 'bread/MianbaosModernwarfareMod.java', 'PROTOCOL_VERSION'),
            ):
                source = (java / path).read_text(encoding='utf-8')
                match = re.search(r'\b' + field + r'\s*=\s*"([^"]+)"', source)
                self.assertIsNotNone(match, f'{channel} protocol declaration missing')
                self.assertIn(f'{channel}={match.group(1)}', text)
            self.assertIn('abc123def45699', text)

    def test_rejects_seal_none(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            jar = root / 'p' / 'mods' / artifact_jar_name()
            _write_jar(jar, 'abc123def456', 'false', extra='seal=none\nsealKey=abcd1234\n')
            failed = self._run('abc123def456', root, ['p'], root / 'log.md')
            self.assertTrue(failed)
            self.assertIn('seal=none', self._err.getvalue())
            self.assertFalse((root / 'log.md').exists())

    def test_rejects_missing_seal_key(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            jar = root / 'p' / 'mods' / artifact_jar_name()
            _write_jar(jar, 'abc123def456', 'false', extra='seal=aes-gcm\n')
            failed = self._run('abc123def456', root, ['p'], root / 'log.md')
            self.assertTrue(failed)
            self.assertIn('sealKey', self._err.getvalue())
            self.assertFalse((root / 'log.md').exists())

    def test_rejects_unsealed_jar(self):
        work = 'com/yourname/radaraddon/flight/FlightKernelWork.class'
        two = ('assets/radaraddon/seal/r.dat', 'assets/radaraddon/seal/p.dat')
        cases = (
            dict(sealed=False, works=()),
            dict(sealed=False, works=(work,)),
            dict(sealed=True, works=(work,)),
            dict(dats=two, works=()),
        )
        for case in cases:
            with self.subTest(**case):
                self._err.truncate(0)
                self._err.seek(0)
                with tempfile.TemporaryDirectory() as folder:
                    root = Path(folder)
                    jar = root / 'p' / 'mods' / artifact_jar_name()
                    _write_jar(jar, 'abc123def456', 'false', **case)
                    failed = self._run('abc123def456', root, ['p'], root / 'log.md')
                    self.assertTrue(failed)
                    self.assertIn('unsealed jar', self._err.getvalue())
                    self.assertEqual(self._err.getvalue().count('unsealed jar'), 1)
                    self.assertFalse((root / 'log.md').exists())

    def test_rejects_dual_identity_jars(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            mods = root / 'p' / 'mods'
            _write_jar(mods / artifact_jar_name(), 'abc123def456', 'false')
            (mods / 'radar-standalone-1.5.5.jar').write_bytes(b'old')
            self.assertTrue(dual_identity_jars(mods))
            failed = self._run('abc123def456', root, ['p'], root / 'log.md')
            self.assertTrue(failed)
            err = self._err.getvalue()
            self.assertIn('radar-standalone', err)
            self.assertIn('early-warning', err)
            self.assertFalse((root / 'log.md').exists())


if __name__ == '__main__':
    unittest.main()

