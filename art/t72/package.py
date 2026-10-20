"""Validate and package only the original art and licensed preview runtime."""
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

gltf = read(OUT / "t72.gltf")
binary = (OUT / "t72.bin").read_bytes()
for acc in gltf["accessors"]:
    view = gltf["bufferViews"][acc["bufferView"]]
    count = acc["count"] * {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[acc["type"]]
    offset = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    code = {5126: "f", 5125: "I"}[acc["componentType"]]
    assert all(math.isfinite(v) for v in struct.unpack_from("<" + code * count, binary, offset))
bb = read(OUT / "t72.bbmodel")
assert len(bb["animations"]) == 3
for mesh in bb["elements"]:
    for face in mesh["faces"].values():
        assert all(v in mesh["vertices"] for v in face["vertices"])
        assert all(0 <= c <= 256 for uv in face["uv"].values() for c in uv)
runtime = read(ROOT / "preview/check.json")
imported = read(ROOT / "preview/blockbench-check.json")
assert not runtime["errors"] and not imported["errors"]
assert imported["report"]["elements"] == len(bb["elements"])
source = ROOT.parents[1] / "src/main/resources/assets/radaraddon/textures/particle"
identical = {p.name: p.read_bytes() == (source / p.name).read_bytes()
             for p in (OUT / "particle_assets").glob("*.png")}
assert len(identical) == 6 and all(identical.values())
report = {
    "scope": "Art-only; not integrated or tested in Minecraft",
    "finite_geometry_animation": True, "valid_bb_faces_and_uv": True,
    "browser": runtime, "blockbench": imported,
    "existing_mod_particles_byte_identical": identical,
    "visually_reviewed": ["hero", "side", "rear", "top", "turret"],
}
(OUT / "validation.json").write_text(json.dumps(report, indent=2), encoding="utf8")
manifest = read(OUT / "manifest.json")
manifest["sha256"] = {p.relative_to(OUT).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
                      for p in OUT.rglob("*") if p.is_file() and p.name != "manifest.json"}
(OUT / "manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf8")
files = [ROOT / p for p in [
    "README.md", "build.py", "geometry.py", "package.py", "prepare_preview.py",
    "preview/index.html", "preview/check.json", "preview/blockbench-check.json",
    "preview/hero.png", "preview/side.png", "preview/rear.png", "preview/front.png",
    "preview/top.png", "preview/turret.png", "preview/fire.png",
    "preview/turret_side.png", "preview/turret_top.png",
    "preview/mount_front.png",
]]
files += [p for folder in (OUT, ROOT / "preview/vendor") for p in folder.rglob("*") if p.is_file()]
target = ROOT / "t72-original-model.zip"
with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as archive:
    for p in files:
        archive.write(p, p.relative_to(ROOT).as_posix())
with zipfile.ZipFile(target) as archive:
    assert archive.testzip() is None
print(json.dumps({"archive": str(target), "files": len(files), "bytes": target.stat().st_size}))
