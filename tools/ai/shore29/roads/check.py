"""From the repository root: python tools/ai/shore29/roads/check.py. JDK 17+, no Forge."""

import os
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SOURCES = ROOT / "src/main/java/com/yourname/radaraddon/campaign/road"
FIXTURES = ROOT / "tools/ai/road-tests"


def main():
    with TemporaryDirectory(prefix="shore29-road-") as work:
        # The existing physical-construction fixture has no command line flag for the
        # opt-in. Change only its parameter setup in a disposable copy. Preserve all gates.
        old = (FIXTURES / "RoadRealChecks.java").read_text(encoding="utf-8")
        marker = "RoadParams p = new RoadParams();"
        if old.count(marker) != 1:
            raise ValueError("Check RoadRealChecks parameter setup")
        fixture = Path(work) / "RoadRealChecks.java"
        fixture.write_text(old.replace(marker, marker + " p.cachedRouting = true;"), encoding="utf-8")
        java = sorted(SOURCES.glob("*.java")) + sorted(HERE.glob("*.java"))
        java.extend(p for p in sorted(FIXTURES.glob("*.java")) if p.name != fixture.name)
        java.append(fixture)
        run(["javac", "-J-XX:ActiveProcessorCount=1", "-J-Xmx192m", "-encoding", "UTF-8",
             "-proc:none", "-d", work, *map(os.fspath, java)], cwd=ROOT, check=True)
        for entry in ("com.yourname.radaraddon.campaign.road.RoadRoutingCheck",
                      "RoadRoutingBench", "RoadRealChecks"):
            run(["java", "-XX:ActiveProcessorCount=1", "-Xmx192m", "-cp", work, entry],
                cwd=ROOT, check=True)


if __name__ == "__main__":
    main()
