"""Exercise the real house graph, template towers, doorway reservations and glass metadata offline."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess

tools = Path(__file__).resolve().parent
src = tools.parents[1] / "src/main"
checks = tools / "coordination"
sources = [checks / f"{name}.java" for name in ("HouseGrid", "HouseStairsChecks", "RoomSweepChecks", "RoomQueueChecks", "RoomWindowChecks")]
sources.append(tools / "soldier-tests/HouseIndexChecks.java")
with TemporaryDirectory(prefix="house-stairs-") as out:
    subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", out, "-sourcepath", str(src / "java"),
                    *map(str, sources)], check=True)
    for name in ("HouseIndexChecks", "RoomQueueChecks", "HouseStairsChecks", "RoomSweepChecks", "RoomWindowChecks"):
        subprocess.run(["java", "-ea", "-Xmx512m", "-cp", out + os.pathsep + str(src / "resources"),
                        "com.yourname.radaraddon.campaign." + name], check=True)
