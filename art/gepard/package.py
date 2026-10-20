"""Validate exported art resources and create a self-contained review archive."""
from pathlib import Path
import hashlib
import json
import math
import struct
import zipfile

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "model-original"

def read(path):
    return json.loads(path.read_text(encoding="utf8"))

gltf = read(OUT / "gepard.gltf")
binary = (OUT / "gepard.bin").read_bytes()
for accessor in gltf["accessors"]:
    view = gltf["bufferViews"][accessor["bufferView"]]
    start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
    components = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[accessor["type"]]
    count = accessor["count"] * components
    code = {5126: "f", 5125: "I"}[accessor["componentType"]]
    values = struct.unpack_from("<" + code * count, binary, start)
    assert all(math.isfinite(v) for v in values)

bb = read(OUT / "gepard.bbmodel")
assert len(bb["animations"]) == 6
assert all(a["animators"] for a in bb["animations"])
assert len({e["uuid"] for e in bb["elements"]}) == len(bb["elements"])
for mesh in bb["elements"]:
    for face in mesh["faces"].values():
        assert all(key in mesh["vertices"] for key in face["vertices"])
        assert all(0 <= x <= 256 for uv in face["uv"].values() for x in uv)

runtime = read(ROOT / "preview/animation-check.json")
imported = read(ROOT / "preview/blockbench-check.json")
assert not runtime["errors"] and not imported["errors"]
source = ROOT.parents[1] / "src/main/resources/assets/radaraddon/textures/particle"
particle_check = {}
for p in (OUT / "particle_assets").glob("*.png"):
    particle_check[p.name] = p.read_bytes() == (source / p.name).read_bytes()
assert len(particle_check) == 6 and all(particle_check.values())
report = {
    "scope": "Art-only; no Minecraft integration, real-time collisions or game test",
    "finite_geometry_animation": True,
    "bb_faces_uv_and_animation_channels": True,
    "blockbench_actual_import": imported,
    "browser_animation": runtime,
    "mod_particles_byte_identical": particle_check,
    "gun_arm_check": read(ROOT / "preview/gun-arm-check.json"),
    "visual_review": ["turret_detail", "turret_side", "radar", "engine", "tracking", "arms", "hero", "side", "top", "fire", "elevated", "folded"],
}
(OUT / "validation.json").write_text(json.dumps(report, indent=2), encoding="utf8")
manifest = read(OUT / "manifest.json")
manifest["sha256"] = {
    p.relative_to(OUT).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
    for p in OUT.rglob("*") if p.is_file() and p.name != "manifest.json"
}
(OUT / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf8")
files = [
    ROOT / name for name in
    ["README.md", "build.py", "geometry.py", "prepare_preview.py", "package.py",
     "preview/index.html", "preview/turret_side.png", "preview/turret_detail.png", "preview/hero.png", "preview/fire.png", "preview/side.png", "preview/top.png", "preview/arms.png", "preview/radar.png", "preview/engine.png",
     "preview/animation-check.json", "preview/blockbench-check.json"]
]
files += [p for folder in [OUT, ROOT / "preview/vendor"] for p in folder.rglob("*") if p.is_file()]
target = ROOT / "gepard-original-model.zip"
with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
    for p in files:
        archive.write(p, p.relative_to(ROOT).as_posix())
with zipfile.ZipFile(target) as archive:
    assert archive.testzip() is None
print(json.dumps({"archive": str(target), "files": len(files), "bytes": target.stat().st_size}))
