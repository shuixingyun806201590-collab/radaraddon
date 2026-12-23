"""python check.py <named compile .args> <pack directory> [scratch directory]
Only the Minecraft, Forge configuration and clock boundaries are simulated at runtime.
The original installed RPL ChunkManager methods and the production mixin run together.
"""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

tests = Path(__file__).resolve().parent
root = tests.parents[3]
src = root / "src/main/java/com/yourname/radaraddon"
jar = Path(sys.argv[2]) / "mods/ritchiesprojectilelib-2.1.1-mc.1.20.1-forge.jar"
libs = Path(sys.argv[1]).read_text(encoding="utf-8-sig").strip().removeprefix("-cp").strip().strip('"')
with zipfile.ZipFile(jar) as archive:
    digest = hashlib.sha256(archive.read("rbasamoyai/ritchiesprojectilelib/chunkloading/ChunkManager.class")).hexdigest()
if digest not in (src / "mixin/RadarMixinPlugin.java").read_text(encoding="utf8"):
    raise ValueError(f"RPL class not allowlisted by the project ({digest})")
print("RPL ChunkManager:", digest, flush=True)

with tempfile.TemporaryDirectory(dir=sys.argv[3] if len(sys.argv) > 3 else None) as folder:
    out = Path(folder).resolve()
    shutil.copyfile(jar, out / jar.name)
    cp = os.pathsep.join([".", jar.name, libs])
    (out / "class.args").write_text('-cp "' + cp.replace("\\", "/") + '"', encoding="utf-8")
    javac = ["javac", "@class.args", "-encoding", "UTF-8", "-proc:none", "--release", "17", "-d", "."]
    java = ["java", "-ea", "-Xmx256m", "@class.args"]
    subprocess.run([*javac, tests.parents[1] / "vs_idle/ProbeService.java", tests / "RplWeaveChecks.java",
                    src / "mixin/cbc/MixinProjectileChunkQueue.java", src / "debug/AirCombatProbe.java"],
                   check=True, cwd=out)
    services = out / "META-INF/services"
    services.mkdir(parents=True)
    for name in ["IMixinService", "IGlobalPropertyService"]:
        (services / ("org.spongepowered.asm.service." + name)).write_text("RplWeaveChecks\n")
    config = dict(required=True, minVersion="0.8.5", package="com.yourname.radaraddon.mixin.cbc",
                  compatibilityLevel="JAVA_17", mixins=["MixinProjectileChunkQueue"])
    (out / "rpl-check.mixins.json").write_text(json.dumps(config))
    subprocess.run([*java, "RplWeaveChecks"], cwd=out, check=True)
    # Keep fixture classes out of the Mixin host. Runtime sees both SRG and named aliases.
    fixtures = []
    for unit in (tests / "fixtures.txt").read_text(encoding="utf8").split("/// ")[1:]:
        name, source = unit.split("\n", 1)
        package, cls = name.strip().rsplit(".", 1)
        file = out / (cls + ".java")
        file.write_text(f"package {package};\n{source}", encoding="utf8")
        fixtures.append(file)
    subprocess.run([*javac, *fixtures, tests / "RplQueueChecks.java"], cwd=out, check=True)
    subprocess.run([*java, "RplQueueChecks"], cwd=out, check=True)
