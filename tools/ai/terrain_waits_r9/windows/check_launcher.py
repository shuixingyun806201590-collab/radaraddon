"""Exercise runner staging, order, failure propagation, and pinned EW path discovery on fixtures."""
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import run_dh as runner


class LaunchTests(unittest.TestCase):
    def test_ew(self):
        with tempfile.TemporaryDirectory() as temp:
            bench = Path(temp)
            placeholder = bench / "example"
            placeholder.write_bytes(b"expected EW bytes")
            staged = bench / "runs" / runner.B3 / "game/mods" / runner.EW_NAME
            staged.parent.mkdir(parents=True)
            with patch.object(runner, "EW_SHA", runner.digest(placeholder)):
                staged.write_bytes(placeholder.read_bytes())
                self.assertEqual(runner.find_ew(bench), staged)
                staged.write_bytes(b"wrong at known path")
                fallback = bench / "runs/other/game/mods" / runner.EW_NAME
                fallback.parent.mkdir(parents=True)
                fallback.write_bytes(placeholder.read_bytes())
                (fallback.parents[2]/"settings.json").write_text(json.dumps(dict(jarSha256=runner.EW_SHA)))
                self.assertEqual(runner.find_ew(bench), fallback)
                build = bench / "terrain-r8-1205/early-warning-0.1.7.0.jar"
                build.parent.mkdir()
                build.write_bytes(placeholder.read_bytes())
                self.assertEqual(runner.find_ew(bench), build)
                with self.assertRaises(ValueError):
                    runner.find_ew(bench, staged)

    def test_serial(self):
        for failure in ("none", "visual preflight", "publish"):
            with self.subTest(failure=failure), tempfile.TemporaryDirectory() as temp:
                t = Path(temp)
                for name in ("flight", "visual", "summarize", "publish_results"):
                    (t/(name+".py")).write_text("import sys\nfrom pathlib import Path\n"
                        "key=Path(__file__).stem + (' preflight' if '--check' in sys.argv else '')\n"
                        "with Path(__file__).with_name('order').open('a') as f: f.write(key+'\\n')\n"
                        f"if key == {('publish_results' if failure=='publish' else failure)!r}: sys.exit(8)\n")
                with patch.object(runner,"PACKAGE",t):
                    if failure == "none":
                        runner.run_trials(t,t,t,t,t)
                    else:
                        with self.assertRaises((SystemExit, runner.subprocess.CalledProcessError)):
                            runner.run_trials(t,t,t,t,t)
                order = ["flight preflight","visual preflight","flight","visual","summarize","publish_results"]
                self.assertEqual((t/"order").read_text().splitlines(),order[:2] if failure=="visual preflight" else order)


if __name__ == "__main__":
    unittest.main()
