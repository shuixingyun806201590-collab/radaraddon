#!/usr/bin/env python3
"""LANCE-1: copy the CBC light lance art (origin/art/cbc-light-lance-20261106) into game resources.

Art is copied as-is: PNG bytes untouched; OBJ geometry/UV/normals untouched, only the `mtllib` line is
rewritten to a resource location (Forge OBJ loader) - the art OBJ keeps Blockbench bottom-left UV, so the
model JSON uses flip_v=true. One MTL per module points its texture at `#lance`, so the radiator's three heat
states reuse one OBJ and swap the atlas (light_lance / light_lance_heat_warm / light_lance_heat_hot).
Sounds: see install_light_lance_sounds.py.

LANCE-2 (animation): the OBJ objects that move are split out verbatim (same vertices/UVs, indices renumbered):
  *_module.obj  static block model drawn by CBC (assembled) / the block (placed) - moving objects removed
  *_full.obj    every object, used by the item model only
  parts/*.obj   receiver_lever, receiver_fan, muzzle_focus_seats, muzzle_focus_lens, muzzle_charge -
                drawn by LanceModuleRenderer (BER, also inside CBC/Create contraptions) with the art pivots.
Extra models: receiver/radiator_warm/hot_fins (heat overlay, heat atlases cut to the art heat mask),
  parts/muzzle_charge_emissive (light_lance_emissive atlas).

Run: python tools/ai/install_light_lance_assets.py [--ref origin/art/cbc-light-lance-20261106] [--check]
"""
import argparse
import lance_obj_zfix as zfix
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ART = "docs/ai/assets/cbc_light_lance_20261106"
RES = ROOT / "src/main/resources/assets/radaraddon"
MODULES = ("receiver", "radiator", "guide", "muzzle")
TEXTURES = ("light_lance", "light_lance_heat_warm", "light_lance_heat_hot", "light_lance_emissive")
# moving objects (art bones focus_lever / cooling_fan / focus / charge), by module
PARTS = {
    "receiver_lever": ("receiver", ("lever_hub", "lever_arm", "lever_grip")),
    "receiver_fan": ("receiver", ("fan_hub", "fan_blade_0", "fan_blade_1", "fan_blade_2", "fan_blade_3")),
    "muzzle_focus_seats": ("muzzle", ("lens_inner_seat_0", "lens_inner_seat_1", "lens_inner_seat_2", "lens_inner_seat_3")),
    "muzzle_focus_lens": ("muzzle", ("pixel_focus_lens",)),
    "muzzle_charge": ("muzzle", ("charge_edge_-1", "charge_edge_1")),
}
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


def obj_objects(text):
    """[(name, [v lines], [vt lines], [face index triples])] with global 1-based indices."""
    objs, v, vt = [], [], []
    for line in text.splitlines():
        p = line.split()
        if not p:
            continue
        if p[0] == "o":
            objs.append([p[1], [], [], []])
        elif p[0] == "v":
            v.append(line)
            objs[-1][1].append(len(v))
        elif p[0] == "vt":
            vt.append(line)
            objs[-1][2].append(len(vt))
        elif p[0] == "f":
            objs[-1][3].append([tuple(int(x) for x in c.split("/")[:2]) for c in p[1:]])
    return objs, v, vt


def obj_subset(text, keep, mtllib):
    """Write only objects whose name is in keep (callable), renumbering v/vt; geometry and UVs unchanged."""
    objs, v, vt = obj_objects(text)
    out = [f"mtllib {mtllib}", "usemtl surface"]
    nv = nt = 0
    for name, vi, ti, faces in objs:
        if not keep(name):
            continue
        mv = {g: nv + i + 1 for i, g in enumerate(vi)}
        mt = {g: nt + i + 1 for i, g in enumerate(ti)}
        out.append(f"o {name}")
        out += [v[g - 1] for g in vi]
        out += [vt[g - 1] for g in ti]
        for f in faces:
            out.append("f " + " ".join(f"{mv[a]}/{mt[b]}" for a, b in f))
        nv += len(vi)
        nt += len(ti)
    return "\n".join(out) + "\n"


def masked(png, mask_png):
    """Heat atlas with alpha 0 outside the art heat mask; colours inside the mask unchanged."""
    import io
    from PIL import Image
    img = Image.open(io.BytesIO(png)).convert("RGBA")
    m = Image.open(io.BytesIO(mask_png)).convert("RGBA")
    px, mp = img.load(), m.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = mp[x, y]
            if r + g + b == 0 or a == 0:
                px[x, y] = (0, 0, 0, 0)
    out = io.BytesIO()
    img.save(out, format="PNG", optimize=False)
    return out.getvalue()


def moving(module):
    return {o for _, (m, names) in PARTS.items() if m == module for o in names}


def model_json(module, texture, obj=None):
    return {
        "parent": "minecraft:block/block",
        "loader": "forge:obj",
        "model": f"radaraddon:models/block/light_lance/{obj or module + '_module'}.obj",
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
    mtl = b"newmtl surface\nKd 1 1 1\nd 1\nmap_Kd #lance\n"
    for m in MODULES:
        full = obj_text(show(ref, f"{ART}/{m}_module.obj"), m)
        lib = f"radaraddon:models/block/light_lance/{m}_module.mtl"
        mov = moving(m)
        files[RES / f"models/block/light_lance/{m}_module.obj"] = obj_subset(full, lambda n, mov=mov: n not in mov, lib).encode()
        files[RES / f"models/block/light_lance/{m}_full.obj"] = full.encode()
        files[RES / f"models/block/light_lance/{m}_module.mtl"] = mtl
        files[RES / f"models/block/light_lance/{m}.json"] = (json.dumps(model_json(m, "light_lance"), indent=2) + "\n").encode()
        files[RES / f"models/block/light_lance/{m}_item.json"] = (json.dumps(model_json(m, "light_lance", m + "_full"), indent=2) + "\n").encode()
        files[RES / f"blockstates/light_lance_{m}.json"] = (json.dumps(blockstate(m), indent=2) + "\n").encode()
        files[RES / f"models/item/light_lance_{m}.json"] = (json.dumps({"parent": f"radaraddon:block/light_lance/{m}_item"}, indent=2) + "\n").encode()
    for part, (m, names) in PARTS.items():
        full = obj_text(show(ref, f"{ART}/{m}_module.obj"), m)
        lib = f"radaraddon:models/block/light_lance/{m}_module.mtl"
        files[RES / f"models/block/light_lance/parts/{part}.obj"] = obj_subset(full, lambda n, names=names: n in names, lib).encode()
        files[RES / f"models/block/light_lance/parts/{part}.json"] = (json.dumps(model_json(m, "light_lance", "parts/" + part), indent=2) + "\n").encode()
    # 11-06 flicker fix: flush coplanar faces pushed apart (tools/ai/lance_obj_zfix.py), same moves in full/static/parts
    for m in MODULES:
        moves, _left = zfix.nudges_for(files[RES / f"models/block/light_lance/{m}_full.obj"].decode())
        for path in [p for p in files if p.suffix == ".obj" and (p.name.startswith(m + "_") or p.parent.name == "parts" and p.stem.startswith(m + "_"))]:
            files[path] = zfix.apply(files[path].decode(), moves)[0].encode()
    files[RES / "models/block/light_lance/parts/muzzle_charge_emissive.json"] = (json.dumps(
        model_json("muzzle", "light_lance_emissive", "parts/muzzle_charge"), indent=2) + "\n").encode()
    mask = show(ref, f"{ART}/light_lance_heat_mask.png")
    for heat, tex in (("warm", "light_lance_heat_warm"), ("hot", "light_lance_heat_hot")):
        files[RES / f"models/block/light_lance/radiator_{heat}.json"] = (json.dumps(model_json("radiator", tex), indent=2) + "\n").encode()
        # LANCE-2 continuous heat overlay: the art heat atlas cut to the art heat mask (fins only), so the
        # overlay and its glow never touch the body/keel/collar (thermal_fx.json "no body recolor").
        files[RES / f"textures/block/light_lance/{tex}_fins.png"] = masked(show(ref, f"{ART}/{tex}.png"), mask)
        for m in ("receiver", "radiator"):
            files[RES / f"models/block/light_lance/{m}_{heat}_fins.json"] = (json.dumps(model_json(m, tex + "_fins"), indent=2) + "\n").encode()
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
