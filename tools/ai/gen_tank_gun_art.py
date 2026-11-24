"""TKG-1 tank gun models, v4: built on CBC: Modern Warfare's own models and textures (user 11-24: "你建模的这个真不行 你要么
还是直接从cbc和cbcms的模型基础上搞吧", "直接使用cbc和cbcms的材质"). Earlier versions (own painted art) are gone.

Source: an unzipped CBC: Modern Warfare 0.0.6c jar (`--mw <dir>`, kept outside the repository). Its models and the
textures used are copied into radaraddon (licence and origin: textures/block/tank_gun/cbcms/ATTRIBUTION.md):
  - barrel, section=sleeve    <- mediumcannon/barrel          (the plain 8 px tube)
  - barrel, section=evacuator <- mediumcannon/recoil_barrel   (10 px: reads as the fume evacuator)
  - barrel, section=muzzle    <- mediumcannon/barrel_flanged  (the stepped muzzle end)
  - breech (+ _rotated, item) <- mediumcannon/breech, breech_rotated, breech_item (their 14 px ring, scaled to 10 px
                                 across and 3/4 long - user 11-24 "炮栓还是太大了"; open slot along z)
  - wedge partial             <- mediumcannon/falling_breech  (slides along model z, the axis CBC's quick-firing
                                 renderer moves its own wedge - so CBC's renderer opens it)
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
    "block/tank_gun_breech": ("mediumcannon/breech", "steel_medium_breech"),
    "block/tank_gun_breech_rotated": ("mediumcannon/breech_rotated", "steel_medium_breech"),
    "block/tank_gun_breechblock": ("mediumcannon/falling_breech", "steel_medium_breech"),
    "item/tank_gun_breech": ("mediumcannon/breech_item", "steel_medium_breech"),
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


# breech scale (user 11-24 twice: "炮栓太大了"): cbcms's 14 px ring -> 10 px across the bore (x, z about the centre),
# 3/4 as long along it (y), its front face (y 16) kept against the barrel
BREECH_XZ = 10.0 / 14.0
BREECH_Y = 0.75
BREECH_MODELS = ("block/tank_gun_breech", "block/tank_gun_breech_rotated", "block/tank_gun_breechblock", "item/tank_gun_breech")


def scale_breech(m):
    def xz(v):
        return round(8 + (v - 8) * BREECH_XZ, 4)

    def y(v):
        return round(16 - (16 - v) * BREECH_Y, 4)

    for e in m["elements"]:
        for k in ("from", "to"):
            e[k] = [xz(e[k][0]), y(e[k][1]), xz(e[k][2])]
        r = e.get("rotation")
        if r and "origin" in r:
            o = r["origin"]
            r["origin"] = [xz(o[0]), y(o[1]), xz(o[2])]
    m["credit"] += ", scaled to 10 px across and 3/4 long"
    return m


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
    # same table as CBC's quick-firing breeches (axis_along_first picks the plain or the rotated slot)
    plain, turned = "radaraddon:block/tank_gun_breech", "radaraddon:block/tank_gun_breech_rotated"
    v = {}
    for along in ("false", "true"):
        for f, r in ROT.items():
            use_plain = (along == "false") == (f in ("east", "west"))
            v["axis_along_first=%s,facing=%s" % (along, f)] = dict({"model": plain if use_plain else turned}, **r)
    return {"variants": v}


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
    for k in BREECH_MODELS:
        out[k] = scale_breech(out[k])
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
