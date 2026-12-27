import csv
import tempfile
import unittest
from pathlib import Path

if __package__:
    from . import compare
else:
    import compare


class CompareTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)

    def write(self, name, rows):
        path = self.root / name
        with path.open('w', encoding='utf-8-sig', newline='') as f:
            writer = csv.writer(f)
            writer.writerow(compare.REQUIRED)
            for ms, flags, hulls in rows:
                writer.writerow([ms, 2_500_000, 4.5, 1_250_000, 500_000, flags, hulls, 52.5])
        return path

    def test_nearest_rank_and_rounding(self):
        ordered = list(range(1, 251))
        self.assertEqual(compare.percentile(ordered, 95), 238)
        self.assertEqual(compare.percentile(ordered, 99), 248)
        self.assertAlmostEqual(compare.low_fps(ordered, 10), 1000 / 249)
        self.assertEqual(compare.low_fps(ordered, 1), 4)
        self.assertEqual(compare.low_fps([25], 1), 40)

    def test_strict_thresholds_and_filters(self):
        data = compare.read_frames(self.write('input.csv', [(100, 0, 2), (101, 8, 3), (1000, 0, 0)]))
        all_rows, coverage, _, clean, hulls, both = compare.sections(data).values()
        self.assertEqual(all_rows['>100 ms 帧数'], 2)
        self.assertEqual(all_rows['≥1000 ms 帧数'], 1)
        self.assertEqual(all_rows['render_alloc_bytes 均值 (MB)'], 2.5)
        self.assertEqual(all_rows['track_render_ns P99 (ms)'], 1.25)
        self.assertEqual(all_rows['quad_stream_ns 均值 (ms)'], 0.5)
        self.assertEqual(coverage['速度 ≥50 m/s 帧数'], 3)
        self.assertEqual(clean['whole_ms 最大 (ms)'], 1000)
        self.assertEqual(hulls['whole_ms 最大 (ms)'], 101)
        self.assertEqual(both['采样帧数'], 1)

    def test_missing_gc_counters(self):
        for unavailable in ([-1, -1], [0, -1]):
            stats = compare.extras(dict(whole_ms=[100, 100], gc_cycle_n=unavailable,
                                        gc_cycle_ms=unavailable, gc_pause_ms=[2, 0]))
            self.assertIsNone(stats['GC cycle / s'])
            self.assertIsNone(stats['gc_cycle_ms 合计 (ms)'])
            self.assertEqual(stats['gc_pause_ms 合计 (ms)'], 2)

    def test_report_and_missing_group(self):
        first = self.write('a.csv', [(20, 0, 3)])
        second = self.write('b.csv', [(10, 0, 0)])
        self.assertIn('待测', compare.report(first))
        report = compare.report(first, second)
        self.assertNotIn('待测', report)
        self.assertIn('| 20.000 | 10.000 | -50.00% |', report)
        self.assertIn('| 20.000 | 无数据 | — |', report)

    def test_corrupt_or_empty_input(self):
        for rows in ([], [('NaN', 0, 0)], [(0, 0, 0)]):
            with self.assertRaises(ValueError):
                compare.read_frames(self.write('bad.csv', rows))


if __name__ == '__main__':
    unittest.main()
