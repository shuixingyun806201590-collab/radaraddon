"""GRP-1 grapple cannon art (钩锁炮), card docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md section 3.2:
  - grapple_barrel: a narrow tube (6 px bore wall) with a ring collar at its joint - the proportions of a narrow naval
    tube (CBC More Shells' torpedo tube was looked at for scale only; nothing of its files is used);
  - grapple_breech_p0..p3: the winch breech - closed back plate, body, neck into the barrel, a rope drum with flanges on
    its side, four lamps on its front showing the pull level (block state power 0..3: lamps 0..power lit);
  - grapple_hook: the four-claw hook shell - shaft, crown and point, four claws swept back with barbs, the rope eye aft.
    CBC draws a projectile with its block model along its flight, so one model is both the loaded and the flying hook;
  - textures/block/grapple_*.png, and textures/entity/grapple_rope.png for the rope (phase C).
Models are drawn along +y (the muzzle / flight direction); block states turn them like CBC's own cannon blocks (B-a).
Clean flat colours, only the structure drawn (user 11-12 on the drag chute: "贴图不要做的太脏"). Every face's UV is
written out; zfight_lib.fix_data before writing.
Run: python tools/ai/gen_grapple_art.py [--preview-only]   (--preview-only: models and textures into scratch, not the mod)
"""
from pathlib import Path
import json
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import box, disc, hx, model  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"

CLEAR = (0, 0, 0, 0)
GUN, GUN_HI, GUN_LO, GUN_EDGE = hx("#5d666e"), hx("#7a858e"), hx("#474f56"), hx("#353b40")
RIVET = hx("#9aa4ac")
BORE, BORE_RING = hx("#16191b"), hx("#2c3135")
HEMP, HEMP_HI, HEMP_LO = hx("#c8a96e"), hx("#dcc391"), hx("#9b7f4b")
STEEL, STEEL_HI, STEEL_LO, TIP = hx("#838c94"), hx("#aab3bb"), hx("#5f676e"), hx("#d4dbe0")
LAMP_ON, LAMP_ON_HI, LAMP_OFF = hx("#ffb52e"), hx("#ffe39a"), hx("#3d3426")
RED = hx("#b8322b")


def sheet(fill):
    return Image.new("RGBA", (16, 16), fill)


def tube_tex():
    """Barrel side: brushed steel along the length, a highlight and a shadow line, a seam at the collar."""
    im = sheet(GUN)
    for y in range(16):
        for x in range(16):
            c = GUN
            if x in (6, 7):
                c = GUN_HI
            elif x == 10:
                c = GUN_LO
            im.putpixel((x, y), c)
    return im


def collar_tex():
    """Joint collar: darker ring with a rivet line and a thin red index mark (a harpoon gun's paint, one pixel)."""
    im = sheet(GUN_LO)
    for x in range(16):
        im.putpixel((x, 14), GUN_EDGE)
        im.putpixel((x, 15), GUN_EDGE)
        im.putpixel((x, 0), GUN_EDGE)
    for x in (5, 8, 11):
        im.putpixel((x, 1), RIVET)
        im.putpixel((x, 13), RIVET)
    im.putpixel((8, 7), RED)
    return im


def bore_tex():
    """Barrel / neck ends: the dark bore inside a lighter ring (UV 0..16 maps the whole end face of each element)."""
    im = sheet(GUN_LO)
    for y in range(16):
        for x in range(16):
            if 5 <= x <= 10 and 5 <= y <= 10:
                im.putpixel((x, y), BORE_RING)
            if 6 <= x <= 9 and 6 <= y <= 9:
                im.putpixel((x, y), BORE)
    return im


def breech_tex():
    """Breech body plates: panel lines and rivets; lighter top edge."""
    im = sheet(GUN)
    for i in range(16):
        im.putpixel((i, 0), GUN_EDGE)
        im.putpixel((i, 15), GUN_EDGE)
        im.putpixel((0, i), GUN_EDGE)
        im.putpixel((15, i), GUN_EDGE)
        im.putpixel((i, 1), GUN_HI)
    for y in range(3, 14):
        im.putpixel((8, y), GUN_LO)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        im.putpixel((x, y), RIVET)
    return im


def plate_tex():
    """Back plate and flanges: the darkest steel, a bright bevel line."""
    im = sheet(GUN_LO)
    for i in range(16):
        im.putpixel((i, 0), GUN_HI)
        im.putpixel((i, 15), GUN_EDGE)
    for x, y in ((2, 7), (13, 7), (7, 2), (7, 13)):
        im.putpixel((x, y), RIVET)
    return im


def drum_tex():
    """Rope on the drum: hemp wound in diagonal turns."""
    im = sheet(HEMP)
    for y in range(16):
        for x in range(16):
            k = (x + y) % 4
            im.putpixel((x, y), HEMP_HI if k == 0 else HEMP_LO if k == 2 else HEMP)
    return im


def lamp_tex(on):
    im = sheet(LAMP_ON if on else LAMP_OFF)
    if on:
        for x, y in ((6, 6), (7, 6), (6, 7)):
            im.putpixel((x, y), LAMP_ON_HI)
    return im


def hook_tex():
    """Hook steel: a polished highlight band, darker underside."""
    im = sheet(STEEL)
    for y in range(16):
        for x in range(16):
            c = STEEL
            if x % 8 in (2, 3):
                c = STEEL_HI
            elif x % 8 == 6:
                c = STEEL_LO
            im.putpixel((x, y), c)
    return im


def tip_tex():
    return sheet(TIP)


def rope_tex():
    """Phase C rope: three-strand twist along u (repeats every 4 px), 16x16."""
    im = sheet(HEMP)
    for y in range(16):
        for x in range(16):
            k = (x + y) % 4
            im.putpixel((x, y), HEMP_HI if k == 0 else HEMP_LO if k == 2 else HEMP)
    return im


TEXTURES = {
    "block/grapple_tube": tube_tex, "block/grapple_collar": collar_tex, "block/grapple_bore": bore_tex,
    "block/grapple_breech": breech_tex, "block/grapple_plate": plate_tex, "block/grapple_drum": drum_tex,
    "block/grapple_lamp_on": lambda: lamp_tex(True), "block/grapple_lamp_off": lambda: lamp_tex(False),
    "block/grapple_hook": hook_tex, "block/grapple_tip": tip_tex, "entity/grapple_rope": rope_tex,
}
FULL = [0, 0, 16, 16]
SIDES = ("north", "south", "east", "west")


def barrel_model():
    e = [
        box("tube", (5, 0, 5), (11, 16, 11), {**{d: "tube" for d in SIDES}, "up": "bore", "down": "bore"},
            uv={"up": FULL, "down": FULL}),
        box("collar", (4, 0, 4), (12, 2, 12), {**{d: "collar" for d in SIDES}, "up": "collar", "down": "collar"}),
    ]
    return model({"particle": "radaraddon:block/grapple_tube", "tube": "radaraddon:block/grapple_tube",
                  "collar": "radaraddon:block/grapple_collar", "bore": "radaraddon:block/grapple_bore"}, e,
                 "GRP-1 grapple cannon narrow barrel (tools/ai/gen_grapple_art.py)")


def breech_model(power):
    lamps = []
    for i in range(4):
        x0 = 10.25 - 2.25 * i                      # lamp 0 on the viewer's left when facing the front (-z) face
        key = "lamp_on" if i <= power else "lamp_off"
        lamps.append(box(f"lamp{i}", (x0, 9, 1.5), (x0 + 1.5, 10.5, 2), {d: key for d in ("north", "east", "west", "up", "down")},
                         uv={d: [6, 6, 8, 8] for d in ("north", "east", "west", "up", "down")}))
    e = [
        box("back_plate", (1, 0, 1), (15, 3, 15), "plate"),
        box("body", (2, 3, 2), (14, 13, 14), {**{d: "breech" for d in SIDES}, "up": "plate"}),
        box("neck", (4, 13, 4), (12, 16, 12), {**{d: "collar" for d in SIDES}, "up": "bore"}, uv={"up": FULL}),
        *disc("drum", 3.5, 12.5, 8, 16.5, [(2.5, 1.5), (1.5, 2.5)], (0, 0), "plate", "drum",
              edges=("south", "up", "down")),
        *disc("flange_w", 2.5, 3.5, 8, 16.5, [(3.5, 2), (2, 3.5)], (0, 0), "plate", "plate", edges=("south", "up", "down")),
        *disc("flange_e", 12.5, 13.5, 8, 16.5, [(3.5, 2), (2, 3.5)], (0, 0), "plate", "plate", edges=("south", "up", "down")),
        *lamps,
    ]
    return model({"particle": "radaraddon:block/grapple_breech", "breech": "radaraddon:block/grapple_breech",
                  "plate": "radaraddon:block/grapple_plate", "collar": "radaraddon:block/grapple_collar",
                  "bore": "radaraddon:block/grapple_bore", "drum": "radaraddon:block/grapple_drum",
                  "lamp_on": "radaraddon:block/grapple_lamp_on", "lamp_off": "radaraddon:block/grapple_lamp_off"}, e,
                 f"GRP-1 grapple cannon winch breech, pull level {power} (tools/ai/gen_grapple_art.py)")


def claw(name, sx, sz):
    """One claw on the +x (sx=1) / -x / +z (sz=1) / -z side, 1.5 px thick: out from the shaft below the spearhead,
    leaning out, a barb swept back toward the eye, its point turned in (a grapnel's fluke)."""
    def b(n, y0, y1, r0, r1, tex="hook"):
        if sx:
            a, c = (8 + sx * r0, y0, 7.25), (8 + sx * r1, y1, 8.75)
        else:
            a, c = (7.25, y0, 8 + sz * r0), (8.75, y1, 8 + sz * r1)
        lo = tuple(min(p, q) for p, q in zip(a, c))
        hi = tuple(max(p, q) for p, q in zip(a, c))
        return box(f"{name}_{n}", lo, hi, tex)
    return [b("root", 9, 10.5, 1, 3), b("arm", 8, 9.5, 2.75, 4.5), b("bend", 6.5, 8.25, 4.25, 5.75),
            b("barb", 4.25, 6.75, 5, 6.25), b("point", 3.25, 4.5, 4, 5.75, "tip")]


def hook_model():
    e = [
        box("shaft", (7, 3, 7), (9, 11, 9), "hook"),
        box("head_1", (6, 11, 6), (10, 12, 10), "hook"),
        box("head_2", (6.5, 12, 6.5), (9.5, 13, 9.5), "hook"),
        box("head_3", (7, 13, 7), (9, 14.5, 9), "tip"),
        box("tip", (7.5, 14.5, 7.5), (8.5, 16, 8.5), "tip"),
        box("eye_bottom", (6, 0, 7.5), (10, 1, 8.5), "hook"),
        box("eye_w", (6, 1, 7.5), (7, 3, 8.5), "hook"),
        box("eye_e", (9, 1, 7.5), (10, 3, 8.5), "hook"),
    ]
    for name, sx, sz in (("claw_e", 1, 0), ("claw_w", -1, 0), ("claw_s", 0, 1), ("claw_n", 0, -1)):
        e += claw(name, sx, sz)
    return model({"particle": "radaraddon:block/grapple_hook", "hook": "radaraddon:block/grapple_hook",
                  "tip": "radaraddon:block/grapple_tip"}, e, "GRP-1 grapple hook shell, four claws (tools/ai/gen_grapple_art.py)")


# models are drawn along +y (the muzzle / flight direction); CBC blocks face along FACING (as naval_cannon_barrel.json)
ROT = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "east": {"x": 90, "y": 90},
       "west": {"x": 90, "y": 270}}


def blockstate(name, model_for):
    return {"variants": {f"facing={f}": {"model": "radaraddon:block/" + model_for(f), **r} for f, r in ROT.items()}}


def breech_blockstate():
    v = {}
    for f, r in ROT.items():
        for p in range(4):
            v[f"facing={f},power={p}"] = {"model": f"radaraddon:block/grapple_breech_p{p}", **r}
    return {"variants": v}


def models():
    out = {"grapple_barrel": barrel_model(), "grapple_hook": hook_model()}
    for p in range(4):
        out[f"grapple_breech_p{p}"] = breech_model(p)
    for m in out.values():                              # face textures refer to the model's keys as "#key"
        for el in m["elements"]:
            for f in el["faces"].values():
                if not f["texture"].startswith("#"):
                    f["texture"] = "#" + f["texture"]
    return out


def main():
    preview = "--preview-only" in sys.argv
    base = Path(sys.argv[sys.argv.index("--out") + 1]) if "--out" in sys.argv else RES
    tex_dir, mod_dir = base / "textures", base / "models"
    for key, fn in TEXTURES.items():
        p = tex_dir / f"{key}.png"
        p.parent.mkdir(parents=True, exist_ok=True)
        fn().save(p)
    (mod_dir / "block").mkdir(parents=True, exist_ok=True)
    for name, m in models().items():
        Z.fix_data(m)
        (mod_dir / "block" / f"{name}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    if not preview:
        bs = base / "blockstates"
        for name, model_for in (("grapple_barrel", lambda f: "grapple_barrel"), ("grapple_hook", lambda f: "grapple_hook")):
            (bs / f"{name}.json").write_text(json.dumps(blockstate(name, model_for), indent=2) + "\n", encoding="utf-8")
        (bs / "grapple_breech.json").write_text(json.dumps(breech_blockstate(), indent=2) + "\n", encoding="utf-8")
        for item, parent in (("grapple_barrel", "grapple_barrel"), ("grapple_breech", "grapple_breech_p1"), ("grapple_hook", "grapple_hook")):
            (mod_dir / "item" / f"{item}.json").write_text(json.dumps({"parent": "radaraddon:block/" + parent}, indent=2) + "\n", encoding="utf-8")
    print("grapple art written to", base, "(preview only)" if preview else "")


if __name__ == "__main__":
    main()
