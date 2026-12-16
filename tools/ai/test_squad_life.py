"""Pure squad state, garrison slots, real motion and save logic against small entity fixtures."""
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

tools = Path(__file__).resolve().parent
src = tools.parents[1] / "src/main/java"
pkg = "com.yourname.radaraddon.campaign."
campaign = src / "com/yourname/radaraddon/campaign"
tests = tools / "coordination"
sources = [*sorted((tools / "squad-tests").glob("*.java")),
           tests / "RoomQueueChecks.java", tests / "SquadMindChecks.java",
           campaign / "soldier/SoldierMotion.java", campaign / "soldier/SquadSave.java"]
with TemporaryDirectory(prefix="squad-life-") as out:
    subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-d", out, "-sourcepath", str(src),
                    *map(str, sources)], check=True)
    for check in ["SquadMindChecks", pkg + "RoomQueueChecks", pkg + "soldier.MotionTest"]:
        subprocess.run(["java", "-ea", "-cp", out, check], check=True)
