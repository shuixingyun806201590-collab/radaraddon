"""Append the four isolated client fixtures to a separate copy of a sealed, integrated build."""
import os
import runpy
import sys
from pathlib import Path
from zipfile import ZipFile

here = Path(__file__).resolve().parent
out = here.parents[2] / "build/optics28"
jar = Path(sys.argv[1]).resolve(strict=True)
if jar == out / "check-optics28.jar":
    raise ValueError("The test copy must be separate from the input")
with ZipFile(jar) as package:
    names = set(package.namelist())
    for required in ("client/LaserLockClient", "client/hmd/RocketSight", "bombsight/RocketPrediction"):
        if "com/yourname/radaraddon/" + required + ".class" not in names:
            raise ValueError("Missing optics delivery " + required)
    if any("/opticsprobe/" in n for n in names):
        raise ValueError("Use the clean integrated jar")
os.environ["JAVA_TOOL_OPTIONS"] = "-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8"
build = runpy.run_path("tools/director/nativecheck/pack.py")["build"]
build.__globals__.update(HERE=here, PROBE=out)
build(jar, "optics28")
if "--repeat" in sys.argv[2:]:
    with ZipFile(out / "check-optics28.jar", "a") as z:
        z.writestr("optics-repeat.txt","Skip the completed chase pass")
