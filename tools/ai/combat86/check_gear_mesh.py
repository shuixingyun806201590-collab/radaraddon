"""Run with a JOML 1.10 classpath. Nine shipped models, unclipped/near-plane/replacement texture and damaged-wheel transforms.
Extract the production mesh, lookup cache and old per-quad writer; stub only the renderer inputs and texture stream.
"""
import json
import math
import os
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(__file__).resolve().parents[3]
client = root / "src/main/java/com/yourname/radaraddon/client"
assets = root / "src/main/resources/assets/radaraddon"
java = []
for name in ("GearVertexWriter", "GearBoneCache", "TrackRigidMesh"):
    src = (client / f"{name}.java").read_text(encoding="utf8")
    src = src.replace("public final class GearVertexWriter", "final class GearVertexWriter")
    java.extend(line for line in src.splitlines() if not line.startswith(("package ", "import ")))

models = sorted((assets / "geo").glob("landing_gear_*.geo.json"))
assert len(models) == 9
data = []
for path in models:
    for bone in json.loads(path.read_text(encoding="utf8"))["minecraft:geometry"][0]["bones"]:
        cubes = bone.get("cubes", [])
        if not cubes:
            continue
        data.append(f"{bone['name']} {len(cubes)}")
        for c in cubes:
            origin, size = c["origin"], c["size"]
            pivot, rot = c.get("pivot", [0]*3), c.get("rotation", [0]*3)
            assert c.get("inflate", 0) == 0
            position = [-origin[0] - size[0], *origin[1:]]
            angles = [math.radians(n) for n in (-rot[0], -rot[1], rot[2])]
            values = [n/16 for n in position + size + [-pivot[0], *pivot[1:]]] + angles
            data.append(" ".join(map(str, values)))

with tempfile.TemporaryDirectory() as work:
    out = Path(work) / "GearCheck.java"
    harness = Path(__file__).with_name("GearCheck.in").read_text(encoding="utf8")
    assert harness.count("// PRODUCTION") == 1
    out.write_text(harness.replace("// PRODUCTION", "\n".join(java)), encoding="utf8")
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", sys.argv[1], str(out)], check=True)
    subprocess.run(["java", "-ea", "-cp", work+os.pathsep+sys.argv[1], "GearCheck",
                    str(assets / "textures/block/landing_gear.png")], check=True, text=True, input="\n".join(data))
