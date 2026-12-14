"""Coast and brake with delayed poses on long side-mounted legs."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[3]
with tempfile.TemporaryDirectory() as out:
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", out, "-sourcepath", "src/main/java",
                    "tools/ai/limb/core/CoreSim.java"], cwd=root, check=True)
    for terrain in ("flat", "diagonal", "rough"):
        times = []
        for brake in ("false", "true"):
            row = subprocess.check_output(["java", "-Dbrake="+brake, "-cp", out,
                "com.yourname.radaraddon.limb.core.CoreSim", "layout=longside", "legs3",
                "terrain="+terrain, "secs=13", "speed=18", "stop=6", "lagjit=3"],
                cwd=root, text=True).splitlines()[-1].split()
            tilt, yaw, ground, stop, lying = (float(row[i]) for i in (3, 4, 8, 12, 19))
            print(terrain, brake, tilt, yaw, ground, stop, lying)
            times.append(stop)
            assert tilt < 35 and yaw < 15 and ground < .1 and 0 < stop < 6 and not lying
        assert times[1] < times[0]
