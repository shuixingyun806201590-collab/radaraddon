"""TKG-1 tank gun models, v4: built on CBC: Modern Warfare's own models and textures (user 11-24: "你建模的这个真不行 你要么
还是直接从cbc和cbcms的模型基础上搞吧", "直接使用cbc和cbcms的材质"). Earlier versions (own painted art) are gone.

Source: an unzipped CBC: Modern Warfare 0.0.6c jar (`--mw <dir>`, kept outside the repository). Its models and the
textures used are copied into radaraddon (licence and origin: textures/block/tank_gun/cbcms/ATTRIBUTION.md):
  - barrel, section=sleeve    <- mediumcannon/barrel          (the plain 8 px tube)
  - barrel, section=evacuator <- mediumcannon/recoil_barrel   (10 px: reads as the fume evacuator)
  - barrel, section=muzzle    <- mediumcannon/barrel_flanged  (the stepped muzzle end)
  - breech (+ _rotated, item, wedge partial): a modern vertical-sliding-wedge breech, own geometry on CBC's own steel
                                 breech / barrel textures (see "the modern breech" below); the wedge slides along model
                                 z, the axis CBC's quick-firing renderer moves its own wedge
  - round                     <- cartridge_sabot (case + sabot + long rod, 2 blocks long) with every y halved to fit
                                 one block (card 3.1: 8 x 8 px, 16 long)
Run: python3 tools/ai/gen_tank_gun_art.py --mw /path/to/unzipped/cbcmodernwarfare
"""
from pathlib import Path
import copy
import json
import shutil
import sys

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
OURS = "radaraddon:block/tank_gun/cbcms/"

TEXTURES = {  # file here <- path under the mod's assets/cbcmodernwarfare/textures/
    "steel_medium_barrel": "block/mediumcannon/steel_medium_barrel.png",
    "steel_medium_recoil_barrel": "block/mediumcannon/steel_medium_recoil_barrel.png",
    "steel_medium_breech": "block/mediumcannon/steel_medium_breech.png",
    "sabot_steel": "block/projectile/sabot_steel.png",
    "cartridge": "item/cartridge.png",
}

# our model <- (their model, the copied texture bound to their '#material')
MODELS = {
    "block/tank_gun_barrel_sleeve": ("mediumcannon/barrel", "steel_medium_barrel"),
    "block/tank_gun_barrel_evacuator": ("mediumcannon/recoil_barrel", "steel_medium_recoil_barrel"),
    "block/tank_gun_barrel_muzzle": ("mediumcannon/barrel_flanged", "steel_medium_barrel"),
}
CREDIT = "CBC: Modern Warfare model (CC BY-NC-SA, see textures/block/tank_gun/cbcms/ATTRIBUTION.md)"


def load(mw, name):
    return json.loads((mw / "assets/cbcmodernwarfare/models/block" / (name + ".json")).read_text(encoding="utf-8"))


def rebind(m, material):
    """Their part models take '#material' from a per-material child; ours bind it to the copied texture directly."""
    m = copy.deepcopy(m)
    m["textures"] = {k: (OURS + material if v == "#material" else v) for k, v in (m.get("textures") or {}).items()}
    m["credit"] = CREDIT
    m.pop("groups", None)
    return m


# ---- the modern breech (user 11-24: "炮栓需要改 改成现代的炮栓 但是cbc的风格依然还在", then "拿个现实的去比较": M256) ---------
# v7: the geometry below (ring / wedge docstrings); the wedge is drawn by our renderer, dropping 7 px. Older v6 notes:
# Own geometry, CBC's own textures named in place (CBC is a hard dependency; nothing copied):
#   breech ring 10 px across (x 3..13), 12 px along the slide (z 2..14), 12 px long (y 4..16, front face on the barrel);
#   the vertical sliding wedge 6 px thick (y 6..12) through it (x 5..11, z 1..15: 1 px proud each side, so when CBC's
#   quick-firing renderer slides it 13 px along model z it still touches the ring); two recoil cylinders (2 px) along
#   the barrel on both sides of the ring; the rear face solid steel (v6 showed a big black bore there).
CBC = "createbigcannons:block/"
BT = {"side": CBC + "sliding_breech/steel_sliding_breech_side", "hole": CBC + "sliding_breech/steel_sliding_breech_hole",
      "inside": CBC + "sliding_breech/steel_sliding_breech_inside", "rod": CBC + "cannon_barrel/steel_cannon_barrel_side",
      "rod_end": CBC + "cannon_barrel/steel_cannon_barrel_end",
      "wedge_side": CBC + "sliding_breech/steel_sliding_breech_breechblock_side",
      "wedge_end": CBC + "sliding_breech/steel_sliding_breech_breechblock_end",
      "wedge_top": CBC + "sliding_breech/steel_sliding_breech_breechblock_top",
      "wedge_bottom": CBC + "sliding_breech/steel_sliding_breech_breechblock_bottom"}
DIRS = ("north", "south", "east", "west", "up", "down")


def auto_uv(d, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {"up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0],
            "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0],
            "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0]}[d]


def el(name, a, b, tex):
    """tex: one '#key' for every face, or {face: '#key'} (faces missing are left out)."""
    faces = {}
    for d in DIRS:
        t = tex.get(d) if isinstance(tex, dict) else tex
        if t:
            faces[d] = {"texture": t, "uv": auto_uv(d, a, b)}
    return {"name": name, "from": list(a), "to": list(b), "faces": faces}


# v8 (user 11-24, with an M256 photo and a GDLS render: "还是丑的要死"): the breech ring as on the real gun - a dark block
# about twice the barrel, the bore in its upper half, a U-shaped loading notch cut into the upper rear, a vertical slot
# the wedge drops down through, a small lug on the side. Faces take fixed plain regions of CBC: Modern Warfare's steel
# medium-breech sheet (64 x 32 px; uv in 1/16 of the sheet: 1 u = 4 px across, 1 v = 2 px down).
MB = "#mb"
UV_DARK = [0.5, 0.5, 3.5, 6.5]      # px 2..14 x 1..13: plain dark steel
UV_LIT = [4.5, 1, 7.5, 5]           # px 18..30 x 2..10: the lit band (top faces)
UV_CHAMBER = [8, 0, 11.5, 7]        # px 32..46 x 0..14: framed chamber mouth
UV_STRIPE = [7.5, 8, 10.25, 12.5]   # px 30..41 x 16..25: the striped wedge


def box(name, a, b, faces):
    """faces: {face: uv region} on the sheet; faces left out are not drawn."""
    return {"name": name, "from": list(a), "to": list(b),
            "faces": {d: {"texture": MB, "uv": uv} for d, uv in faces.items()}}


def solid(name, a, b, skip=()):
    f = {d: UV_DARK for d in DIRS if d not in skip}
    if "south" in f:
        f["south"] = UV_LIT   # model +z = up on a level gun: the lit top
    return box(name, a, b, f)


def ring():
    """Model space: bore along +y at x = z = 8 (8 px barrel x/z 4..12), model +z = up on a level gun.
    Ring x 2..14, z 0..14 (6 above the bore centre, 8 below), y 5..16. Wedge slot x 4..12, y 9..13, from z 0 to 12."""
    parts = [
        # front plate (y 13..16): its rear face is the chamber mouth, seen through the slot when the wedge is down
        box("front", (2, 13, 0), (14, 16, 14), {"north": UV_DARK, "south": UV_LIT, "east": UV_DARK, "west": UV_DARK,
                                                "down": UV_CHAMBER}),
        # slot cheeks (y 9..13) and the bridge over the wedge (z 12..14)
        solid("cheek_left", (2, 9, 0), (4, 13, 14)),
        solid("cheek_right", (12, 9, 0), (14, 13, 14)),
        solid("bridge", (4, 9, 12), (12, 13, 14)),
        # rear (y 5..9): full below the notch, two horns either side of it above
        solid("rear_low", (2, 5, 0), (14, 9, 9)),
        solid("horn_left", (2, 5, 9), (5, 9, 14)),
        solid("horn_right", (11, 5, 9), (14, 9, 14)),
        # the side lug (GDLS render) and a chamfer strip along the top edges
        solid("lug", (14, 8, 3), (15, 14, 8)),
        solid("chamfer", (3, 9, 14), (13, 16, 14.5)),
    ]
    return parts


def wedge():
    """The vertical wedge, closed: in the slot (y 9..13), 8 wide, z 1..12 - its rear face is the floor of the notch view;
    it drops 8 px along model -z when the breech opens (TankGunBreechRenderer.DROP)."""
    return [box("wedge", (4.1, 9, 1), (11.9, 13, 12), {"north": UV_DARK, "south": UV_LIT, "east": UV_STRIPE, "west": UV_STRIPE,
                                                        "up": UV_DARK, "down": UV_DARK})]


def swap_xz(e):
    a, b = e["from"], e["to"]
    m = {"north": "west", "south": "east", "west": "north", "east": "south", "up": "up", "down": "down"}
    return {"name": e["name"], "from": [a[2], a[1], a[0]], "to": [b[2], b[1], b[0]],
            "faces": {m[d]: dict(f) for d, f in e["faces"].items()}}


def breech_model(elements):
    return {"credit": "TKG-1 M256-style breech, own geometry on CBC: Modern Warfare's steel medium-breech texture "
                      "(CC BY-NC-SA, see textures/block/tank_gun/cbcms/ATTRIBUTION.md)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"mb": OURS + "steel_medium_breech", "particle": OURS + "steel_medium_breech"}, "elements": elements}


def round_model(mw):
    m = copy.deepcopy(load(mw, "cartridge_sabot"))
    for e in m["elements"]:
        e["from"][1] /= 2.0
        e["to"][1] /= 2.0
        r = e.get("rotation")
        if r and "origin" in r:
            r["origin"][1] /= 2.0
    m["textures"] = {"0": OURS + "cartridge", "1": OURS + "sabot_steel", "particle": OURS + "cartridge"}
    m["credit"] = CREDIT + ", cartridge_sabot with y halved"
    m.pop("groups", None)
    return m


ROT = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
       "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}


def barrel_states():
    return {"variants": {"facing=%s,section=%s" % (f, s): dict({"model": "radaraddon:block/tank_gun_barrel_" + s}, **r)
                         for s in ("evacuator", "muzzle", "sleeve") for f, r in ROT.items()}}


def breech_states():
    # one model for both of CBC's slot axes: the wedge is drawn by our own renderer (TankGunBreechRenderer), always down
    return {"variants": {"axis_along_first=%s,facing=%s" % (along, f): dict({"model": "radaraddon:block/tank_gun_breech"}, **r)
                         for along in ("false", "true") for f, r in ROT.items()}}


def main():
    if "--mw" not in sys.argv:
        sys.exit("usage: gen_tank_gun_art.py --mw <unzipped cbcmodernwarfare jar>")
    mw = Path(sys.argv[sys.argv.index("--mw") + 1])
    tdir = RES / "textures/block/tank_gun/cbcms"
    tdir.mkdir(parents=True, exist_ok=True)
    for old in tdir.glob("*.png"):
        old.unlink()
    for ours, theirs in TEXTURES.items():
        shutil.copyfile(mw / "assets/cbcmodernwarfare/textures" / theirs, tdir / (ours + ".png"))
    out = {k: rebind(load(mw, src), mat) for k, (src, mat) in MODELS.items()}
    out["block/tank_gun_breech"] = breech_model(ring())
    out["block/tank_gun_breechblock"] = breech_model(wedge())
    out["item/tank_gun_breech"] = breech_model(ring() + wedge())
    out["block/tank_apfsds_round"] = round_model(mw)
    out["item/tank_gun_barrel"] = {"parent": "radaraddon:block/tank_gun_barrel_sleeve"}
    out["item/tank_apfsds_round"] = {"parent": "radaraddon:block/tank_apfsds_round"}
    for path, m in out.items():
        p = RES / "models" / (path + ".json")
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    states = {"tank_gun_barrel": barrel_states(),
              "tank_apfsds_round": {"variants": {"facing=" + f: dict({"model": "radaraddon:block/tank_apfsds_round"}, **r)
                                                 for f, r in ROT.items()}},
              "tank_gun_breech": breech_states()}
    for name, st in states.items():
        (RES / "blockstates" / (name + ".json")).write_text(json.dumps(st, indent=2) + "\n", encoding="utf-8")
    print("textures", len(TEXTURES), "models", len(out), "blockstates", len(states))


if __name__ == "__main__":
    main()
