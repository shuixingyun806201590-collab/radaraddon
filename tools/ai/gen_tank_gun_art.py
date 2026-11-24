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
# medium-breech sheet. v9 (user 11-24 "你这贴图丑的没边了": v8 stretched sheet patches over faces of other sizes): every
# face now has its own cell in tank_gun_breech.png at one texel per model pixel - cut 1:1 (tiled, never stretched)
# from that sheet's plain dark steel / wedge stripes, then finished as CBC draws its parts: 1 px dark outline, a lighter
# bevel ring inside it, lit top faces; the chamber face gets a framed bore drawn in.
MB = "#mb"
UV_DARK, UV_LIT, UV_CHAMBER, UV_STRIPE = "dark", "lit", "chamber", "stripe"   # face roles (v9: pixel-exact atlas)


ROLE_UV = {}   # filled by build_atlas: role name -> marker; faces carry roles until the atlas is packed


def box(name, a, b, faces):
    """faces: {face: role} ('dark' / 'lit' / 'chamber' / 'stripe'); each face gets its own pixel-exact atlas cell."""
    return {"name": name, "from": list(a), "to": list(b),
            "faces": {d: {"texture": MB, "role": role} for d, role in faces.items()}}


def solid(name, a, b, skip=()):
    f = {d: UV_DARK for d in DIRS if d not in skip}
    if "south" in f:
        f["south"] = UV_LIT   # model +z = up on a level gun: the lit top
    return box(name, a, b, f)


def ring():
    """v12 (user 11-24, GDLS render): model space bore along +y at x = z = 8, model +z = up on a level gun. Ring x 2..14,
    z 0..14, y 4..16. The U loading notch is cut deep - down to the bore (z 8) and back from the rear to y 12 -, its
    front wall the wedge's face; the wedge rides in a vertical slot y 12..14 just behind the chamber (the front plate's
    rear face) and drops out of the bottom; an L lug on the right, the recoil boss under the front."""
    return [
        box("front", (2, 14, 0), (14, 16, 14), {"north": UV_DARK, "south": UV_LIT, "east": UV_DARK, "west": UV_DARK,
                                                "down": UV_CHAMBER}),
        solid("cheek_left", (2, 12, 0), (4, 14, 14)),
        solid("cheek_right", (12, 12, 0), (14, 14, 14)),
        solid("bridge", (4, 12, 12), (12, 14, 14)),
        solid("rear_low", (2, 4, 0), (14, 12, 8)),
        solid("horn_left", (2, 4, 8), (5, 12, 14)),
        solid("horn_right", (11, 4, 8), (14, 12, 14)),
        solid("lug", (14, 5, 1), (15, 11, 6)),
        solid("lug_foot", (14, 5, 1), (16, 7, 6)),
        solid("boss", (6, 12, -1.5), (10, 16, 0)),
    ]


def wedge():
    """The vertical wedge, closed: in the slot (y 12..14), 8 wide, z 1..12 - its rear face is the front wall of the
    notch; it drops 8 px along model -z when the breech opens (TankGunBreechRenderer.DROP)."""
    return [box("wedge", (4.1, 12, 1), (11.9, 14, 12), {"north": UV_DARK, "south": UV_LIT, "east": UV_STRIPE, "west": UV_STRIPE,
                                                        "up": UV_DARK, "down": UV_DARK})]


def swap_xz(e):
    a, b = e["from"], e["to"]
    m = {"north": "west", "south": "east", "west": "north", "east": "south", "up": "up", "down": "down"}
    return {"name": e["name"], "from": [a[2], a[1], a[0]], "to": [b[2], b[1], b[0]],
            "faces": {m[d]: dict(f) for d, f in e["faces"].items()}}


ATLAS = 256   # px; uv unit = ATLAS / 16 px
# the ring is one forged block: its sub-boxes draw an outline only on the block's own outer edges, not on the seams
RING_PARTS = {"front", "cheek_left", "cheek_right", "bridge", "rear_low", "horn_left", "horn_right"}
RING_BOUNDS = {"x": (2, 14), "y": (4, 16), "z": (0, 14)}
# face -> (u axis, u grows with the coordinate?, v axis, v grows with the coordinate?) (Minecraft's own face UVs)
FACE_AXES = {"up": ("x", True, "z", True), "down": ("x", True, "z", False), "north": ("x", False, "y", False),
             "south": ("x", True, "y", False), "west": ("z", True, "y", False), "east": ("z", False, "y", False)}


def build_atlas(models, mw):
    """Packs one cell per face (size = the face in model px) into tank_gun_breech.png and writes each face's uv."""
    from PIL import Image
    # v11 (user 11-24 "贴图棱边颜色过深和炮管的纹理完全不一样"): the breech takes the barrel's own steel - cbcms
    # steel_medium_barrel, its side strip px 0..16 (along the barrel) x 0..8 (across): rows 2..5 are the steel band,
    # row 0 its edge colour - which is the outline here too (no darker line, no extra bevel ring)
    barrel = Image.open(mw / "assets/cbcmodernwarfare/textures/block/mediumcannon/steel_medium_barrel.png").convert("RGBA")
    src = Image.open(mw / "assets/cbcmodernwarfare/textures/block/mediumcannon/steel_medium_breech.png").convert("RGBA")
    stripe = src.crop((30, 16, 41, 25))  # the striped breechblock, 11 x 9
    edge_c = barrel.getpixel((0, 0))
    bore_c = barrel.getpixel((20, 2))
    out = Image.new("RGBA", (ATLAS, ATLAS), (0, 0, 0, 0))
    k = ATLAS / 16.0
    x = y = row = 0
    cells = {}

    def shade(c, f):
        return tuple(max(0, min(255, int(v * f))) for v in c[:3]) + (255,)

    def steel(along, across):
        """v12 (user 11-24 "颜色改深色哑光"): the barrel's grain, contrast flattened and darkened to the breech's matte
        black of the photo."""
        c = barrel.getpixel((along % 16, 2 + across % 4))
        mean = 96
        return tuple(max(0, min(255, int((mean + (v - mean) * 0.45) * 0.42))) for v in c[:3]) + (255,)

    def cell(w, h, role, seed, edges=(True, True, True, True), along_v=False):
        """edges: outline on (u min, u max, v min, v max) of the cell; along_v: the face's v runs along the bore."""
        nonlocal x, y, row
        if x + w > ATLAS:
            x, y, row = 0, y + row, 0
        cx, cy = x, y
        x += w
        row = max(row, h)
        for j in range(h):
            for i in range(w):
                if role == "stripe":
                    c = stripe.getpixel(((i + seed * 3) % stripe.width, (j + seed) % stripe.height))
                elif along_v:
                    c = steel(j + seed * 5, i)
                else:
                    c = steel(i + seed * 5, j)
                if role == "lit":
                    c = shade(c, 1.25)
                elif role == "stripe":
                    c = shade(c, 0.55)
                edge = (i == 0 and edges[0]) or (i == w - 1 and edges[1]) or (j == 0 and edges[2]) or (j == h - 1 and edges[3])
                if edge:
                    c = shade(c, 1.35)   # a worn, slightly lighter edge on matte black (not a dark line)
                if role == "chamber":
                    dx, dy = i - (w - 1) / 2, j - (h - 1) / 2
                    r = max(abs(dx), abs(dy))
                    if r < 2.6:
                        c = bore_c                               # the bore, as dark as the barrel's
                    elif r < 3.6:
                        c = shade(barrel.getpixel((4, 3)), 1.15)  # the chamber ring, the barrel's brightest steel
                    elif r < 4.4:
                        c = edge_c
                out.putpixel((cx + i, cy + j), c)
        return [cx / k, cy / k, (cx + w) / k, (cy + h) / k]

    n = 0
    for m in models:
        for e in m["elements"]:
            a, b = e["from"], e["to"]
            size = {"x": abs(b[0] - a[0]), "y": abs(b[1] - a[1]), "z": abs(b[2] - a[2])}
            for d, f in e["faces"].items():
                role = f.pop("role")
                u, up, v, vp = FACE_AXES[d]
                w, h = max(1, round(size[u])), max(1, round(size[v]))
                lo = {ax: min(a["xyz".index(ax)], b["xyz".index(ax)]) for ax in "xyz"}
                hi = {ax: max(a["xyz".index(ax)], b["xyz".index(ax)]) for ax in "xyz"}

                def outer(ax, val):
                    return e["name"] not in RING_PARTS or val in RING_BOUNDS[ax]
                umin, umax = (lo[u], hi[u]) if up else (hi[u], lo[u])
                vmin, vmax = (lo[v], hi[v]) if vp else (hi[v], lo[v])
                edges = (outer(u, umin), outer(u, umax), outer(v, vmin), outer(v, vmax))
                along = v == "y" and role != "stripe"
                key = (w, h, role, n % 4, edges, along)
                if key not in cells:
                    cells[key] = cell(w, h, role, n % 4, edges, along)
                f["uv"] = cells[key]
                n += 1
    out.save(RES / "textures/block/tank_gun/tank_gun_breech.png")
    return len(cells)


def breech_model(elements):
    return {"credit": "TKG-1 M256-style breech, own geometry; texture cut 1:1 from CBC: Modern Warfare's steel medium "
                      "breech (CC BY-NC-SA, see textures/block/tank_gun/cbcms/ATTRIBUTION.md)",
            "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"mb": "radaraddon:block/tank_gun/tank_gun_breech", "particle": "radaraddon:block/tank_gun/tank_gun_breech"},
            "elements": elements}


def tube_steps(steps, extra=()):
    """A tapering tube along +y on cbcms's barrel texture: steps = [(width px, y0, y1)], centred on the bore. Side faces
    take the slice of the barrel strip for their length (uv as cbcms's barrel: rotated 270), ends its end patch."""
    els = []
    for w, y0, y1 in list(steps) + list(extra):
        c0, c1 = 8 - w / 2.0, 8 + w / 2.0
        side = {"uv": [y1 / 2.0, 8, y0 / 2.0, 0], "rotation": 270, "texture": "#12"}
        f = {d: dict(side) for d in ("north", "south", "east", "west")}
        f["up"] = {"uv": [8, 0, 12, 8], "rotation": 270, "texture": "#12"}
        f["down"] = {"uv": [8, 0, 12, 8], "rotation": 270, "texture": "#12"}
        els.append({"name": "tube", "from": [c0, y0, c0], "to": [c1, y1, c1], "faces": f})
    return {"credit": CREDIT + ", stepped taper (user 11-24 \"炮管加锥度\")", "parent": "minecraft:block/block",
            "render_type": "minecraft:cutout", "textures": {"12": OURS + "steel_medium_barrel", "particle": OURS + "steel_medium_barrel"},
            "elements": els}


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
                         for s in ("evacuator", "muzzle", "root", "sleeve") for f, r in ROT.items()}}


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
    # M256 / GDLS render: thick at the breech end, tapering; thin towards the muzzle (half-pixel steps)
    out["block/tank_gun_barrel_root"] = tube_steps([(10, 0, 4), (9.5, 4, 8), (9, 8, 12), (8.5, 12, 16)])
    out["block/tank_gun_barrel_muzzle"] = tube_steps([(8, 0, 5), (7.5, 5, 10), (7, 10, 13), (8, 13, 15), (7, 15, 16)])
    out["item/tank_gun_barrel"] = {"parent": "radaraddon:block/tank_gun_barrel_sleeve"}
    out["item/tank_apfsds_round"] = {"parent": "radaraddon:block/tank_apfsds_round"}
    print("breech atlas cells", build_atlas([out[k] for k in ("block/tank_gun_breech", "block/tank_gun_breechblock", "item/tank_gun_breech")], mw))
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
