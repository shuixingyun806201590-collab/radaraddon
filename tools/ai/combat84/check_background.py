"""JDK 17, offline. Same small MC stubs as the terrain test, plus planner slice charge and catch-up."""
from pathlib import Path
import tempfile
import subprocess
import runpy
import sys

here = Path(__file__).resolve().parent
root = here.parents[2]
src = root / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(here.parent))
test = runpy.run_path(str(here.parent / "test_munition_terrain.py"))
javac, java = test["java_tools"]()
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    for name, body in test["STUBS"].items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body, encoding="utf-8")
    sources = [*work.rglob("*.java"), *(src / "munition/terrain").glob("*.java"),
               *(src / "world" / (name + ".java") for name in ("FlightLoadWindow","FlightWorkPressure","FlightFramePressure","BackgroundBudget")),
               src / "campaign/CityPlanningSlice.java", here / "BackgroundCheck.java", here / "CatchUpCheck.java"]
    subprocess.run([javac, "-encoding", "UTF-8", "-d", work / "out", *sources], check=True)
    for check in ("TerrainHarness","com.yourname.radaraddon.world.CatchUpCheck","com.yourname.radaraddon.campaign.BackgroundCheck"):
        subprocess.run([java,"-cp",work / "out",check],check=True)
