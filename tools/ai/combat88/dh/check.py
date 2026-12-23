"""python check.py <named classpath .args> <game directory> [scratch directory] [release jar]"""
from pathlib import Path
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

here = Path(__file__).resolve().parent
src = here.parents[3] / "src/main/java/com/yourname/radaraddon"
dh = Path(sys.argv[2]) / "mods/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar"
libs = Path(sys.argv[1]).read_text(encoding="utf-8-sig").strip().removeprefix("-cp").strip().strip('"')
with zipfile.ZipFile(dh) as jar:
    for name, digest in {
        "LodRenderSection": "77aeb037a6f7d4a911a2ef2cdfa62995ba374e2a658b13fd26008d84764a85f3",
        "LodQuadTree": "862faaf5ff4dfa5b8d1742270c31e835df795664fcc4c3b577b80e8dc3e3e1d5",
    }.items():
        assert hashlib.sha256(jar.read("com/seibel/distanthorizons/core/render/"+name+".class")).hexdigest() == digest

with tempfile.TemporaryDirectory(dir=sys.argv[3] if len(sys.argv) > 3 else None) as temp:
    out = Path(temp).resolve()
    # Keep the JVM argfile ASCII even if the game path contains CJK characters.
    shutil.copyfile(dh, out / dh.name)
    cp = os.pathsep.join(['.', dh.name, libs])
    (out / "class.args").write_text('-cp "' + cp.replace(chr(92), "/") + '"', encoding="utf-8")
    production = ["dhground/DhGroundMemoryGuard", "client/perf/DhUploadPressure", "mixin/dh/MixinDhUploadPressure"]
    subprocess.run(["javac", "-J-Xmx256m", "@class.args", "-encoding", "UTF-8", "-proc:none", "--release", "17",
                    "-d", out, here.parents[1] / "vs_idle/ProbeService.java",
                    *(src / (j + ".java") for j in production), *here.glob("*.java")], check=True, cwd=out)
    if len(sys.argv) > 4:
        with zipfile.ZipFile(sys.argv[4]) as release:
            for name in production:
                path = "com/yourname/radaraddon/" + name + ".class"
                (out / path).write_bytes(release.read(path))
    services = out / "META-INF/services"
    services.mkdir(parents=True)
    for name in ["IMixinService", "IGlobalPropertyService"]:
        (services / ("org.spongepowered.asm.service." + name)).write_text("DhUploadWeave\n")
    config = dict(required=True, minVersion="0.8.5", package="com.yourname.radaraddon.mixin.dh",
                  compatibilityLevel="JAVA_17", mixins=["MixinDhUploadPressure"])
    (out / "dh-upload-check.mixins.json").write_text(json.dumps(config))
    for test in ["com.yourname.radaraddon.client.perf.DhUploadChecks", "DhUploadWeave"]:
        subprocess.run(["java", "-ea", "-Xmx192m", "@class.args", test], cwd=out, check=True)
