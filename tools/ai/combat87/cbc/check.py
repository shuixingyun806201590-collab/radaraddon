"""python check.py <named classpath .args> <pack directory> [scratch directory]"""
from pathlib import Path
import json
import os
import shutil
import subprocess
import sys
import tempfile

tests = Path(__file__).resolve().parent
root = tests.parents[3]
src = root / "src/main/java/com/yourname/radaraddon"
mods = Path(sys.argv[2]) / "mods"
libs = Path(sys.argv[1]).read_text(encoding="utf-8-sig").strip().removeprefix("-cp").strip().strip('"')
with tempfile.TemporaryDirectory(dir=sys.argv[3] if len(sys.argv) > 3 else None) as folder:
    out = Path(folder).resolve()
    jars = [mods / "createbigcannons-5.8.3edited.jar", next(mods.glob("ritchiesprojectilelib-*.jar"))]
    for jar in jars:
        shutil.copyfile(jar, out / jar.name)
    cp = os.pathsep.join([out.as_posix(), *(j.name for j in jars), libs])
    args = out / "class.args"
    args.write_text('-cp "' + cp.replace("\\", "/") + '"', encoding="utf-8")
    production = ["debug/AirCombatProbe", "debug/AllocationMeter", "client/perf/CbcVisualWork", "client/perf/CbcSmokeBudget",
                  "mixin/cbc/MixinAutocannonDrawCost", "mixin/cbc/MixinAutocannonTrailBudget"]
    subprocess.run(["javac", "@class.args", "-encoding", "UTF-8", "-proc:none", "--release", "17",
                    "-d", out, tests.parents[1] / "vs_idle/ProbeService.java",
                    *(src / (j + ".java") for j in production), *tests.glob("*.java")], check=True, cwd=out)
    services = out / "META-INF/services"
    services.mkdir(parents=True)
    for name in ["IMixinService", "IGlobalPropertyService"]:
        (services / ("org.spongepowered.asm.service." + name)).write_text("CbcWeaveChecks\n")
    config = dict(required=True, minVersion="0.8.5", package="com.yourname.radaraddon.mixin.cbc",
                  compatibilityLevel="JAVA_17", mixins=["MixinAutocannonDrawCost", "MixinAutocannonTrailBudget"])
    (out / "cbc-check.mixins.json").write_text(json.dumps(config))
    for test in ["com.yourname.radaraddon.client.perf.CbcSmokeChecks", "CbcWeaveChecks"]:
        subprocess.run(["java", "-ea", "-Xmx256m", "@class.args", test], cwd=out, check=True)
