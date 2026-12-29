"""Append a remapped TK-017 fixture to a private copy of the sealed build."""
import os
from pathlib import Path
import runpy
import sys
from zipfile import ZipFile

here = Path(__file__).resolve().parent
root = here.parents[2]
out = root / "build/close3"
if len(sys.argv) != 2:
    raise SystemExit("python -B tools/ai/close3/pack.py <sealed.jar>")
candidate = Path(sys.argv[1]).resolve(strict=True)
with ZipFile(candidate) as jar:
    if "native-check-mode.txt" in jar.namelist():
        raise ValueError("Use an uninstrumented production candidate")
    for path in ("seal/f.dat", "seal/r.dat", "seal/p.dat", "blockstates/close_missile_3rack.json",
                 "models/item/closemissile_3.json", "textures/block/closemissile_3.png"):
        jar.getinfo("assets/radaraddon/" + path)
    jar.getinfo("com/yourname/radaraddon/bread/entity/Closemissile3tansheEntity.class")

os.environ["JAVA_TOOL_OPTIONS"] = "-XX:ActiveProcessorCount=1 -Dfile.encoding=UTF-8"
build = runpy.run_path(str(root / "tools/director/nativecheck/pack.py"))["build"]
build.__globals__.update(HERE=here, PROBE=out)
build(candidate, "close3")
