#!/usr/bin/env python3
"""SOLDIER-3 (user 11-09 "对于玩家的VS实体载具 还需要你来做专门的模型RPG士兵"): builds the RPG soldier's SamModels from the
shoulder-launcher soldier (soldier_verba_<hold|walk|aim>, GPT art R4): same body, bones and clips; the weapon node's mesh is
replaced by an original shoulder-fired rocket launcher built here from boxes, textured in the free lower half of the soldier's
256 px atlas (rows 128-191; the delivered art uses rows 0-97). Pixel materials follow TK-ART-001: per material four tones (seam,
dark, base, light), quiet large faces, light only on the top edge, wood with grain, a darker olive warhead.
Writes src/main/resources/assets/radaraddon/sam_models/soldier_rpg_<pose>.json and textures/sam/soldier_rpg_<pose>.png.
Usage: python tools/ai/build_soldier_rpg.py [--check]   (--check: rebuild in memory and compare with the files)"""
import copy, io, json, pathlib, sys

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
MODELS = ROOT / "src/main/resources/assets/radaraddon/sam_models"
TEX = ROOT / "src/main/resources/assets/radaraddon/textures/sam"
POSES = ["hold", "walk", "aim"]
ATLAS = 256
PX = 16.0  # model px per block for the texture's world density

# materials: swatch origin (x, y) and size in the atlas, four tones seam / dark / base / light (RGB)
MAT = {
    "steel":   ((0, 128), (32, 16), [(38, 41, 40), (62, 66, 64), (88, 93, 90), (128, 134, 129)]),
    "olive":   ((32, 128), (32, 16), [(44, 50, 30), (70, 79, 46), (94, 104, 62), (126, 136, 86)]),
    "wood":    ((64, 128), (32, 16), [(62, 38, 22), (98, 62, 36), (128, 84, 48), (160, 112, 68)]),
    "rubber":  ((96, 128), (32, 16), [(18, 18, 18), (30, 30, 30), (42, 42, 42), (64, 64, 64)]),
    "warhead": ((128, 128), (32, 16), [(36, 42, 26), (56, 64, 38), (76, 86, 50), (104, 114, 70)]),
    "glass":   ((160, 128), (16, 16), [(20, 34, 40), (34, 58, 66), (52, 86, 96), (120, 170, 182)]),
}

# launcher parts in the weapon node's space (blocks): axis along z (front = -z), centre line x = CX, y = CY
CX, CY = -0.262, 1.27


def box(name, mat, cx, cy, z0, z1, w, h):
    return (name, mat, (cx - w / 2, cy - h / 2, z0), (cx + w / 2, cy + h / 2, z1))


PARTS = [
    box("tube", "steel", CX, CY, -0.26, 0.70, 0.11, 0.11),
    box("venturi", "steel", CX, CY, 0.70, 0.84, 0.15, 0.15),
    box("venturi_lip", "rubber", CX, CY, 0.84, 0.87, 0.17, 0.17),
    box("shield", "wood", CX, CY, 0.05, 0.42, 0.14, 0.14),
    box("grip", "wood", CX, CY - 0.11, 0.24, 0.31, 0.05, 0.12),
    box("trigger_guard", "steel", CX, CY - 0.085, 0.18, 0.24, 0.03, 0.05),
    box("fore_grip", "wood", CX, CY - 0.10, -0.06, 0.01, 0.05, 0.10),
    box("sight_mount", "steel", CX - 0.07, CY + 0.03, 0.12, 0.30, 0.03, 0.04),
    box("sight", "rubber", CX - 0.10, CY + 0.05, 0.10, 0.32, 0.05, 0.06),
    box("sight_lens", "glass", CX - 0.10, CY + 0.05, 0.32, 0.33, 0.04, 0.04),
    box("warhead_neck", "warhead", CX, CY, -0.34, -0.26, 0.13, 0.13),
    box("warhead_body", "warhead", CX, CY, -0.56, -0.34, 0.20, 0.20),
    box("warhead_cone", "warhead", CX, CY, -0.64, -0.56, 0.13, 0.13),
    box("warhead_tip", "steel", CX, CY, -0.69, -0.64, 0.05, 0.05),
]


def paint(img):
    """The material swatches: four-tone fills with seams, a light top edge, wood grain, warhead bands."""
    px = img.load()
    for name, ((ox, oy), (w, h), tones) in MAT.items():
        seam, dark, base, light = tones
        for y in range(h):
            for x in range(w):
                c = base
                if y == 0:
                    c = light
                elif y == h - 1 or x == 0 or x == w - 1:
                    c = seam
                elif y >= h - 3:
                    c = dark
                if name == "wood" and 0 < y < h - 1 and (y % 4 == 2 or (y % 4 == 3 and x % 7 == 3)):
                    c = dark
                if name == "steel" and 0 < y < h - 1 and x % 8 == 7:
                    c = dark
                if name == "warhead" and 0 < y < h - 1 and x in (10, 11, 21, 22):
                    c = seam
                if name == "glass" and 2 <= x <= 5 and 2 <= y <= 4:
                    c = light
                px[ox + x, oy + y] = c + (255,)


def face_uv(mat, du, dv):
    """UV rectangle for a face du x dv blocks: from the swatch origin, scaled to at most the swatch."""
    (ox, oy), (w, h), _ = MAT[mat]
    uw = min(w, max(1.0, du * PX * 2)),
    uw = uw[0]
    vh = min(h, max(1.0, dv * PX * 2))
    return (ox / ATLAS, oy / ATLAS, (ox + uw) / ATLAS, (oy + vh) / ATLAS)


def quads(part):
    """Six quads (x, y, z, u, v, nx, ny, nz per vertex) of a box."""
    _, mat, (x0, y0, z0), (x1, y1, z1) = part
    out = []
    faces = [
        ((0, 0, -1), [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], x1 - x0, y1 - y0),
        ((0, 0, 1), [(x1, y0, z1), (x0, y0, z1), (x0, y1, z1), (x1, y1, z1)], x1 - x0, y1 - y0),
        ((-1, 0, 0), [(x0, y0, z1), (x0, y0, z0), (x0, y1, z0), (x0, y1, z1)], z1 - z0, y1 - y0),
        ((1, 0, 0), [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], z1 - z0, y1 - y0),
        ((0, 1, 0), [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], x1 - x0, z1 - z0),
        ((0, -1, 0), [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)], x1 - x0, z1 - z0),
    ]
    for n, vs, du, dv in faces:
        u0, v0, u1, v1 = face_uv(mat, du, dv)
        uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
        q = []
        for (x, y, z), (u, v) in zip(vs, uvs):
            q += [round(x, 5), round(y, 5), round(z, 5), round(u, 6), round(v, 6), float(n[0]), float(n[1]), float(n[2])]
        out.append(q)
    return out


LAUNCHER = [q for p in PARTS for q in quads(p)]


def find(node, name):
    if node["name"] == name:
        return node
    for c in node["children"]:
        r = find(c, name)
        if r:
            return r
    return None


def build(pose):
    src = json.load(open(MODELS / f"soldier_verba_{pose}.json"))
    model = copy.deepcopy(src)
    weapon = None
    for n in model["nodes"]:
        weapon = weapon or find(n, "weapon")
    weapon["q"] = [list(q) for q in LAUNCHER]
    for c in weapon["children"]:   # the delivered missile-in-tube node: the RPG's warhead is part of the launcher mesh
        c["q"] = []
    img = Image.open(TEX / f"soldier_verba_{pose}.png").convert("RGBA")
    paint(img)
    return model, img


def main():
    check = "--check" in sys.argv
    bad = 0
    for pose in POSES:
        model, img = build(pose)
        text = json.dumps(model, separators=(",", ":"))
        jp, pp = MODELS / f"soldier_rpg_{pose}.json", TEX / f"soldier_rpg_{pose}.png"
        if check:
            same = jp.exists() and jp.read_text() == text
            buf = io.BytesIO(); img.save(buf, "PNG")
            same_png = pp.exists() and Image.open(pp).convert("RGBA").tobytes() == img.tobytes()
            print(f"soldier_rpg_{pose}: json {'ok' if same else 'DIFF'}, png {'ok' if same_png else 'DIFF'}")
            bad += (not same) + (not same_png)
        else:
            jp.write_text(text)
            img.save(pp, "PNG")
            print(f"wrote soldier_rpg_{pose}: {len(LAUNCHER)} launcher quads, png {img.size}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
