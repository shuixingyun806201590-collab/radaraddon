"""Java 17 only. Compile the production methods against deterministic terrain fixtures in a temporary directory."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

here = Path(__file__).resolve().parent
src = here.parents[3] / "src/main/java/com/yourname/radaraddon/campaign"
ground = (src / "CampaignRoadGround.java").read_text(encoding="utf8")
ponds = (src / "CampaignCityPonds.java").read_text(encoding="utf8")
check = (here / "WorkCheck.java").read_text(encoding="utf8")
methods = ground[ground.index("    LevelChunk cityChunk("):ground.index("    @Override public boolean tree(")]
methods = methods.replace("@Override ", "").replace("net.minecraft.world.level.block.", "")
check = check.replace("// INSERT GROUND", methods)
check = check.replace("// INSERT PONDS", ponds[ponds.index("    static boolean dry("):ponds.index("    private CampaignCityPondStep awaitDependency(")])
with tempfile.TemporaryDirectory(prefix="city62-work-") as d:
    java = Path(d) / "WorkCheck.java"
    java.write_text(check, encoding="utf8")
    sources = [src / "city" / (n + ".java") for n in ("CityPondDependencyAccess", "CityPondDependencies", "CityPondPos")]
    subprocess.run(["javac", "-J-Xmx128m", "-J-XX:ActiveProcessorCount=2", "-encoding", "UTF-8", "--release", "17",
                    "-proc:none", "-d", d, *sources, java], cwd=d, check=True)
    subprocess.run(["java", "-Xmx96m", "-XX:ActiveProcessorCount=2", "-ea", "-cp", d, "WorkCheck"], cwd=d, check=True)

# Optional real 1.20.1 blocks. Use the unsigned mapped test JAR and its library directory.
# No game startup, Gradle, saves, network requests or files outside the temporary directory.
if len(sys.argv) > 1:
    jar, libs = (Path(p).resolve() for p in sys.argv[1:])
    tests = here.parents[1] / "city-tests/felling"
    sources = [src / "CampaignCityFelling.java", src / "CampaignCityFellWorld.java",
               tests / "CityFellingCheck.java", *sorted((tests / "stubs").glob("*.java")),
               here / "FellingSliceCheck.java"]
    with tempfile.TemporaryDirectory(prefix="city62-fell-") as d:
        cp = os.pathsep.join((d, str(jar), str(libs / "*")))
        subprocess.run(["javac", "-J-Xmx224m", "-J-XX:ActiveProcessorCount=2", "-encoding", "UTF-8",
                        "--release", "17", "-proc:none", "-cp", cp, "-d", d, *sources], cwd=d, check=True)
        for name in ("CityFellingCheck", "FellingSliceCheck"):
            subprocess.run(["java", "-Xmx360m", "-XX:ActiveProcessorCount=2", "-ea", "-cp", cp,
                            "com.yourname.radaraddon.campaign." + name], cwd=d, check=True)
