"""Regression checks for summaries: grouping must not hide distinct root causes."""
import gzip
import tempfile
import unittest
from pathlib import Path

from workspace import sequential_packets, summarize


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


if __name__ == '__main__':
    unittest.main()
