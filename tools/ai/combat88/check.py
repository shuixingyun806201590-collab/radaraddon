"""Run spawn, vapor, terrain and guard regressions using a Forge named classpath argfile."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

here = Path(__file__).resolve().parent
src = here.parents[2] / "src/main/java/com/yourname/radaraddon"
cp = Path(sys.argv[1]).resolve()
named = cp.read_text(encoding="utf-8-sig").strip().removeprefix("-cp").strip().strip('"')
with tempfile.TemporaryDirectory(dir=sys.argv[2] if len(sys.argv) > 2 else None) as temp:
    out = Path(temp).resolve()
    args = out / "tests.args"
    args.write_text('-cp "' + out.as_posix() + os.pathsep + named + '"', encoding="utf-8")
    production = ("client/vapor/VaporClient", "client/vapor/VaporPreviewMesh", "client/vapor/WingGeometry",
                  "dhground/DhGroundMemoryGuard", "campaign/city/CityGapReach", "campaign/CampaignJournalPacer")
    subprocess.run(["javac", "-J-Xmx768m", "-proc:none", "-encoding", "UTF-8", "--release", "17",
                    "@"+str(cp), "-d", out, *(src / (p+".java") for p in production),
                    *sorted(here.glob("*.java"))], check=True)
    for test in ("client.vapor.VaporCheck", "dhground.GuardCheck", "campaign.PacerCheck", "campaign.city.GapCheck"):
        subprocess.run(["java", "-Xmx384m", "@"+str(args), "com.yourname.radaraddon."+test], check=True)
