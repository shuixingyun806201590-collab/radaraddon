"""Run with python -B tools/ai/flight1228/test_compare.py."""
import io
import unittest
from contextlib import redirect_stdout

if __package__:
    from . import compare
else:
    import compare


class LowFpsTest(unittest.TestCase):
    def test_historical_tail_sizes(self):
        for size, rounded, ceiling in ((20580, 206, 206), (20361, 204, 204),
                                       (65536, 655, 656), (47793, 478, 478)):
            self.assertEqual(compare.tail_count(size, 10), rounded)
            self.assertEqual(compare.tail_count(size, 10, ceil=True), ceiling)

    def test_minimum_exact_and_half_up(self):
        self.assertEqual(compare.low_fps([25], 1), 40)
        self.assertEqual(compare.tail_count(100, 10, ceil=True), 1)
        self.assertEqual(compare.tail_count(250, 10), 3)
        self.assertEqual(compare.tail_count(2500, 1), 3)

    def test_same_frames_different_report_rules(self):
        # Both sections can contain exactly the same frames.
        keys = compare.GAUGES + compare.WORK + compare.ALLOC + compare.GC + ["mesh", "alloc_sampled"]
        data = {key: [0] * 101 for key in keys}
        data["whole_ms"] = [10] * 99 + [50, 150]
        for unflagged, rule, rate in ((False, "round", "6.67"), (True, "ceil", "10.00")):
            buf = io.StringIO()
            with redirect_stdout(buf):
                compare.report(data, range(101), None, unflagged=unflagged)
            output = buf.getvalue()
            self.assertIn(f"1%low={rate} 0.1%low=6.67", output)
            self.assertIn(f"1%low_rule={rule} round=6.67 (k=1) ceil=10.00 (k=2)", output)


if __name__ == "__main__":
    unittest.main()
