"""check.py <named classpath .args> [frame.csv|-] [forge client jar] [optional release.jar]"""
import json, os, subprocess, sys, tempfile, zipfile
from pathlib import Path
here = Path(__file__).resolve().parent
root = here.parents[2]
src = root / "src/main/java/com/yourname/radaraddon"
libs = Path(sys.argv[1]).read_text(encoding="utf-8-sig").strip().removeprefix("-cp").strip().strip('"')
with tempfile.TemporaryDirectory() as temp:
    out = Path(temp)
    (out / "class.args").write_text('-cp ".' + os.pathsep + libs.replace(chr(92), "/") + '"', encoding="utf-8")
    names = ["client/perf/IntegratedViewRelief", "mixin/client/MixinIntegratedViewRelief"]
    subprocess.run(["javac", "@class.args", "-proc:none", "--release", "17", "-encoding", "UTF-8",
                    "-d",out,here.parent/"vs_idle/ProbeService.java",*(src/(n+".java") for n in names),
                    *here.glob("*.java")],check=True,cwd=out)
    if len(sys.argv)>4:
        with zipfile.ZipFile(sys.argv[4]) as z:
            assert "client.MixinIntegratedViewRelief" in json.loads(z.read("mixins.radaraddon.json"))["client"]
            for n in names:
                key="com/yourname/radaraddon/"+n+".class"
                (out/key).write_bytes(z.read(key))
    services=out/"META-INF/services"
    services.mkdir(parents=True)
    for role in ["IMixinService","IGlobalPropertyService"]:
        (services/("org.spongepowered.asm.service."+role)).write_text("ReliefWeave"+chr(10))
    (out/"view.mixins.json").write_text(json.dumps(dict(required=True,minVersion="0.8.5",
            package="com.yourname.radaraddon.mixin.client",compatibilityLevel="JAVA_17",
            mixins=["MixinIntegratedViewRelief"])))
    csv = [str(Path(sys.argv[2]).resolve())] if len(sys.argv)>2 and sys.argv[2]!="-" else []
    runs = [["ReliefCheck", *csv], ["ReliefWeave"]]
    if len(sys.argv)>3:
        runs.append(["ReliefWeave", str(Path(sys.argv[3]).resolve())])
    for run in runs:
        subprocess.run(["java","-ea","@class.args",*run],cwd=out,check=True)
