#!/usr/bin/env python3
"""LANCE-1: copy the CBC light lance art (origin/art/cbc-light-lance-20261106) into game resources.

Art is copied as-is: PNG bytes untouched; OBJ geometry/UV/normals untouched, only the `mtllib` line is
rewritten to a resource location (Forge OBJ loader) - the art OBJ keeps Blockbench bottom-left UV, so the
model JSON uses flip_v=true. One MTL per module points its texture at `#lance`, so the radiator's three heat
states reuse one OBJ and swap the atlas (light_lance / light_lance_heat_warm / light_lance_heat_hot).
Sounds are NOT copied (third-party Forts audio, redistribution not confirmed) - see gen_light_lance_placeholder_sounds.py.

Run: python tools/ai/install_light_lance_assets.py [--ref origin/art/cbc-light-lance-20261106] [--check]
"""
import argparse
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ART = "docs/ai/assets/cbc_light_lance_20261106"
RES = ROOT / "src/main/resources/assets/radaraddon"
MODULES = ("receiver", "radiator", "guide", "muzzle")
TEXTURES = ("light_lance", "light_lance_heat_warm", "light_lance_heat_hot")
FACING = {"north": {}, "east": {"y": 90}, "south": {"y": 180}, "west": {"y": 270},
          "up": {"x": 270}, "down": {"x": 90}}


def show(ref, path):
    return subprocess.run(["git", "-C", str(ROOT), "show", f"{ref}:{path}"], check=True, capture_output=True).stdout


def obj_text(raw, module):
    out = []
    for line in raw.decode("utf-8").splitlines():
        if line.startswith("mtllib "):
            line = f"mtllib radaraddon:models/block/light_lance/{module}_module.mtl"
        out.append(line)
    return "\n".join(out) + "\n"


def model_json(module, texture):
    return {
        "parent": "minecraft:block/block",
        "loader": "forge:obj",
        "model": f"radaraddon:models/block/light_lance/{module}_module.obj",
        "automatic_culling": False,
        "flip_v": True,
        "shade_quads": True,
        "render_type": "minecraft:cutout",
        "textures": {"lance": f"radaraddon:block/light_lance/{texture}",
                     "particle": f"radaraddon:block/light_lance/{texture}"},
    }


def blockstate(module):
    variants = {}
    for face, rot in FACING.items():
        if module == "radiator":
            for heat, tex in enumerate(("", "_warm", "_hot")):
                variants[f"facing={face},heat={heat}"] = dict({"model": f"radaraddon:block/light_lance/radiator{tex}"}, **rot)
        else:
            variants[f"facing={face}"] = dict({"model": f"radaraddon:block/light_lance/{module}"}, **rot)
    return {"variants": variants}


def plan(ref):
    files = {}
    for t in TEXTURES:
        files[RES / f"textures/block/light_lance/{t}.png"] = show(ref, f"{ART}/{t}.png")
    for m in MODULES:
        files[RES / f"models/block/light_lance/{m}_module.obj"] = obj_text(show(ref, f"{ART}/{m}_module.obj"), m).encode()
        files[RES / f"models/block/light_lance/{m}_module.mtl"] = b"newmtl surface\nKd 1 1 1\nd 1\nmap_Kd #lance\n"
        files[RES / f"models/block/light_lance/{m}.json"] = (json.dumps(model_json(m, "light_lance"), indent=2) + "\n").encode()
        files[RES / f"blockstates/light_lance_{m}.json"] = (json.dumps(blockstate(m), indent=2) + "\n").encode()
        files[RES / f"models/item/light_lance_{m}.json"] = (json.dumps({"parent": f"radaraddon:block/light_lance/{m}"}, indent=2) + "\n").encode()
    for heat, tex in (("warm", "light_lance_heat_warm"), ("hot", "light_lance_heat_hot")):
        files[RES / f"models/block/light_lance/radiator_{heat}.json"] = (json.dumps(model_json("radiator", tex), indent=2) + "\n").encode()
    return files


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--ref", default="origin/art/cbc-light-lance-20261106")
    ap.add_argument("--check", action="store_true", help="only verify the installed files match")
    a = ap.parse_args()
    files = plan(a.ref)
    bad = 0
    for path, data in files.items():
        if a.check:
            if not path.is_file() or path.read_bytes() != data:
                print("MISMATCH", path.relative_to(ROOT))
                bad += 1
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    print(("checked " if a.check else "wrote ") + f"{len(files)} files, {bad} mismatches")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
