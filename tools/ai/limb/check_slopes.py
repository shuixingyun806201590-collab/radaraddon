"""Exercise the planner and the 60 Hz hull controller on complete stair courses."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[3]
with tempfile.TemporaryDirectory() as out:
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", out, "-sourcepath", "src/main/java",
                    "tools/ai/limb/core/CoreSim.java"], cwd=root, check=True)
    for layout in ("four", "hexside", "oct"):
        for speed in ((5, 6, 18) if layout == "four" else (5,)):
            for terrain, length in (("hill", 64), ("steep", 48)):
                result = subprocess.check_output(["java", "-cp", out, "com.yourname.radaraddon.limb.core.CoreSim",
                    f"layout={layout}", f"speed={speed}", f"terrain={terrain}", "secs=22"], cwd=root, text=True)
                row = result.strip().splitlines()[-1].split()
                print(layout, speed, terrain, "progress", row[17], "ground overlap", row[8])
                if not (float(row[17]) >= length and float(row[8]) < 0.1 and row[19] == "0"
                        and float(row[5]) < 0.25 and "fell 0 " in result):
                    raise AssertionError(result)
