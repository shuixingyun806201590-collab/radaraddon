#!/usr/bin/env python3
"""CVBG-RAIL-2 §3.4: slide rail wedge models (Forge OBJ) and the two blockstates. Deterministic - rerun after changes.

A wedge (w, j) is modelled rail along Z, rising toward +Z: the rail top runs from (j)/w at z = 0 to (j+1)/w at z = 1
(block units above the cell floor). The flat rail's profile (12 px bed, tie plates, foot, web, head; crane_rail.json)
follows that line 4 px down, cut at the cell floor. One OBJ per (w, j) shared by both rails: its materials reference
the model's texture slots (#bed, #plate, #web, #head), so slide_rail and slide_rail_drive differ only in their JSON.
Blockstates: SLOPE = 0 keeps the flat JSON model; a wedge turns by y for its axis and direction (Z+: 0, Z-: 180,
X+: 270, X-: 90 - vanilla y turns clockwise seen from above). The buffer sits on the wedge's high end.

Usage: python tools/ai/gen_slide_rail_slopes.py           (write)
       python tools/ai/gen_slide_rail_slopes.py --check   (exit 1 if the files on disk differ; self-checks only)
"""
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/radaraddon"
MAX_W = 8
PAIRS = MAX_W * (MAX_W + 1) // 2
EPS = 1e-9
OBJ_DIR = "block/slide_rail_slope"
TEX = {
    "slide_rail": {"particle": "radaraddon:block/crane_rail_bed", "bed": "radaraddon:block/crane_rail_bed",
                   "plate": "radaraddon:block/crane_rail_plate", "head": "radaraddon:block/crane_rail_head",
                   "web": "radaraddon:block/crane_rail_web"},
    "slide_rail_drive": {"particle": "create:block/andesite_casing", "bed": "create:block/andesite_casing",
                         "plate": "radaraddon:block/crane_rail_plate", "head": "radaraddon:block/crane_rail_head",
                         "web": "radaraddon:block/crane_rail_web"},
}
FLAT = {"slide_rail": "radaraddon:block/slide_rail", "slide_rail_drive": "radaraddon:block/slide_rail_drive"}


def state_index(w: int, j: int, d: int) -> int:
    """Same as RampShape.stateIndex (checked against the Java class by test_cvbg_rail2.py)."""
    return 1 + w * (w - 1) // 2 + j + (PAIRS if d < 0 else 0)


def rot_y(axis: str, d: int) -> int:
    return {("z", 1): 0, ("z", -1): 180, ("x", 1): 270, ("x", -1): 90}[(axis, d)]


# ---- geometry ----------------------------------------------------------------------------------------------------------

# parts: (name, material for top, material for the rest, x0, x1, z0, z1, bottom offset or None = the cell floor, top offset)
# offsets in blocks below the rail top (flat rail: bed 0..12 px, plates 12..13, foot 13..14, web 14..15, head 15..16)
PX = 1.0 / 16.0
PARTS = [
    ("bed", "bed", "bed", 0.0, 1.0, 0.0, 1.0, None, -4 * PX),
    ("plate", "plate", "plate", 3 * PX, 13 * PX, 2 * PX, 6 * PX, -4 * PX, -3 * PX),
    ("plate", "plate", "plate", 3 * PX, 13 * PX, 10 * PX, 14 * PX, -4 * PX, -3 * PX),
    ("foot", "web", "web", 5 * PX, 11 * PX, 0.0, 1.0, -3 * PX, -2 * PX),
    ("web", "web", "web", 7 * PX, 9 * PX, 0.0, 1.0, -2 * PX, -1 * PX),
    ("head", "head", "web", 6 * PX, 10 * PX, 0.0, 1.0, -1 * PX, 0.0),
]


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(a):
    n = math.sqrt(a[0] ** 2 + a[1] ** 2 + a[2] ** 2)
    return (a[0] / n, a[1] / n, a[2] / n) if n > EPS else (0.0, 0.0, 0.0)


class Mesh:
    def __init__(self):
        self.faces = {}  # material -> list of [(pos, uv)]

    def face(self, mat, pts, outward):
        """A planar face (3-4 corners with uv), wound counter-clockwise seen from outside; degenerate corners dropped."""
        out = []
        for p in pts:
            if not out or max(abs(p[0][i] - out[-1][0][i]) for i in range(3)) > EPS:
                out.append(p)
        while len(out) > 1 and max(abs(out[0][0][i] - out[-1][0][i]) for i in range(3)) <= EPS:
            out.pop()
        if len(out) < 3:
            return
        n = (0.0, 0.0, 0.0)
        for i in range(1, len(out) - 1):
            c = cross(sub(out[i][0], out[0][0]), sub(out[i + 1][0], out[0][0]))
            n = (n[0] + c[0], n[1] + c[1], n[2] + c[2])
        area = math.sqrt(n[0] ** 2 + n[1] ** 2 + n[2] ** 2) / 2
        if area <= 1e-7:
            return
        if n[0] * outward[0] + n[1] * outward[1] + n[2] * outward[2] < 0:
            out.reverse()
            n = (-n[0], -n[1], -n[2])
        self.faces.setdefault(mat, []).append((out, norm(n)))


def t_of(w, j, z):
    return (j + z) / w


def wedge_mesh(w: int, j: int) -> Mesh:
    m = Mesh()
    for name, mtop, mside, x0, x1, za, zb, boff, toff in PARTS:
        def top(z):
            return max(0.0, t_of(w, j, z) + toff)

        def bot(z):
            return 0.0 if boff is None else max(0.0, t_of(w, j, z) + boff)

        cuts = {za, zb}
        for off in ([toff] + ([] if boff is None else [boff])):
            zc = -off * w - j          # where t(z) + off = 0
            if za + EPS < zc < zb - EPS:
                cuts.add(zc)
        zs = sorted(cuts)
        for k in range(len(zs) - 1):
            z0, z1 = zs[k], zs[k + 1]
            b0, b1, h0, h1 = bot(z0), bot(z1), top(z0), top(z1)
            if max(h0 - b0, h1 - b1) <= EPS:
                continue
            tz0, tz1 = t_of(w, j, z0), t_of(w, j, z1)

            def v(z, y, tz):          # side / cap texture: height under the rail top, as on the flat rail
                return min(1.0, max(0.0, tz - y))
            # top and bottom: u = x, v = z
            m.face(mtop, [((x0, h0, z0), (x0, z0)), ((x0, h1, z1), (x0, z1)), ((x1, h1, z1), (x1, z1)), ((x1, h0, z0), (x1, z0))],
                   (0, 1, -(h1 - h0) / (z1 - z0)))
            m.face(mside, [((x0, b0, z0), (x0, z0)), ((x1, b0, z0), (x1, z0)), ((x1, b1, z1), (x1, z1)), ((x0, b1, z1), (x0, z1))],
                   (0, -1, (b1 - b0) / (z1 - z0)))
            # sides
            m.face(mside, [((x0, b0, z0), (z0, v(z0, b0, tz0))), ((x0, b1, z1), (z1, v(z1, b1, tz1))),
                           ((x0, h1, z1), (z1, v(z1, h1, tz1))), ((x0, h0, z0), (z0, v(z0, h0, tz0)))], (-1, 0, 0))
            m.face(mside, [((x1, b0, z0), (1 - z0, v(z0, b0, tz0))), ((x1, h0, z0), (1 - z0, v(z0, h0, tz0))),
                           ((x1, h1, z1), (1 - z1, v(z1, h1, tz1))), ((x1, b1, z1), (1 - z1, v(z1, b1, tz1)))], (1, 0, 0))
            # end caps only at the part's own ends
            if abs(z0 - za) <= EPS and h0 - b0 > EPS:
                m.face(mside, [((x0, b0, z0), (1 - x0, v(z0, b0, tz0))), ((x1, b0, z0), (1 - x1, v(z0, b0, tz0))),
                               ((x1, h0, z0), (1 - x1, v(z0, h0, tz0))), ((x0, h0, z0), (1 - x0, v(z0, h0, tz0)))], (0, 0, -1))
            if abs(z1 - zb) <= EPS and h1 - b1 > EPS:
                m.face(mside, [((x0, b1, z1), (x0, v(z1, b1, tz1))), ((x1, b1, z1), (x1, v(z1, b1, tz1))),
                               ((x1, h1, z1), (x1, v(z1, h1, tz1))), ((x0, h1, z1), (x0, v(z1, h1, tz1)))], (0, 0, 1))
    return m


def fmt(x: float) -> str:
    s = f"{x:.6f}"
    return "0.000000" if s == "-0.000000" else s


def obj_text(w: int, j: int, m: Mesh) -> str:
    vs, vts, vns = {}, {}, {}
    lines_v, lines_vt, lines_vn, body = [], [], [], []

    def idx(table, lines, key, prefix):
        if key not in table:
            table[key] = len(table) + 1
            lines.append(prefix + " " + " ".join(fmt(c) for c in key))
        return table[key]

    for mat in sorted(m.faces):
        body.append(f"usemtl {mat}")
        for pts, n in m.faces[mat]:
            ni = idx(vns, lines_vn, tuple(round(c, 6) for c in n), "vn")
            refs = []
            for pos, uv in pts:
                vi = idx(vs, lines_v, tuple(round(c, 6) for c in pos), "v")
                ti = idx(vts, lines_vt, tuple(round(c, 6) for c in uv), "vt")
                refs.append(f"{vi}/{ti}/{ni}")
            body.append("f " + " ".join(refs))
    head = [f"# CVBG-RAIL-2 slide rail wedge w={w} j={j}: rail top {j}/{w} at z=0 to {j + 1}/{w} at z=1 (tools/ai/gen_slide_rail_slopes.py)",
            "mtllib radaraddon:models/block/slide_rail_slope/slide_rail_slope.mtl", f"o wedge_w{w}_j{j}"]
    return "\n".join(head + lines_v + lines_vt + lines_vn + body) + "\n"


MTL = "".join(f"newmtl {m}\nKd 1 1 1\nd 1\nmap_Kd #{m}\n" for m in ("bed", "head", "plate", "web"))


def model_json(rail: str, w: int, j: int) -> dict:
    return {"parent": "minecraft:block/block", "loader": "forge:obj",
            "model": f"radaraddon:models/{OBJ_DIR}/w{w}_j{j}.obj", "automatic_culling": False, "flip_v": False,
            "shade_quads": True, "render_type": "minecraft:cutout", "textures": TEX[rail]}


def buffer_json(w: int, j: int) -> dict:
    # on the high end (+Z in model space): its low edge on the rail top at z = 0.6
    yb = round(16.0 * t_of(w, j, 0.6), 4)
    faces = {f: {"texture": "#buffer"} for f in ("north", "south", "east", "west", "up", "down")}
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
            "textures": {"particle": "minecraft:block/red_terracotta", "buffer": "minecraft:block/red_terracotta"},
            "elements": [{"name": "buffer", "from": [3, yb, 9], "to": [13, round(yb + 6, 4), 15], "faces": faces}]}


def blockstate(rail: str) -> dict:
    parts = []
    for axis, y in (("z", 0), ("x", 90)):
        a = {"model": FLAT[rail]}
        if y:
            a["y"] = y
        parts.append({"when": {"axis": axis, "slope": "0"}, "apply": a})
    for axis, y in (("z", 0), ("x", 90)):
        a = {"model": "radaraddon:block/slide_rail_buffer"}
        if y:
            a["y"] = y
        parts.append({"when": {"end_stop": "true", "axis": axis, "slope": "0"}, "apply": a})
    folder = "slide_rail_slope" if rail == "slide_rail" else "slide_rail_drive_slope"
    for w in range(1, MAX_W + 1):
        for j in range(w):
            for d in (1, -1):
                s = str(state_index(w, j, d))
                for axis in ("z", "x"):
                    y = rot_y(axis, d)
                    a = {"model": f"radaraddon:block/{folder}/w{w}_j{j}"}
                    if y:
                        a["y"] = y
                    parts.append({"when": {"axis": axis, "slope": s}, "apply": a})
                    b = {"model": f"radaraddon:block/slide_rail_slope/buffer_w{w}_j{j}"}
                    if y:
                        b["y"] = y
                    parts.append({"when": {"end_stop": "true", "axis": axis, "slope": s}, "apply": b})
    return {"multipart": parts}


# ---- self-checks -------------------------------------------------------------------------------------------------------

def turn(y: int, x: float, z: float):
    """Vanilla blockstate y turn (clockwise seen from above) about the block centre."""
    cx, cz = x - 0.5, z - 0.5
    for _ in range((y // 90) % 4):
        cx, cz = -cz, cx
    return cx + 0.5, cz + 0.5


def self_check():
    errs = []
    for w in range(1, MAX_W + 1):
        for j in range(w):
            # four orientations: the rail top along +u matches RampShape.edges (low side first by dir)
            for axis in ("x", "z"):
                for d in (1, -1):
                    y = rot_y(axis, d)
                    left, right = ((j / w, (j + 1) / w) if d > 0 else ((j + 1) / w, j / w))
                    for a in (0.0, 0.25, 0.5, 1.0):
                        # model point on the rail centre line at model z, turned into the world; find its along coordinate
                        for zm in (0.0, 0.25, 0.5, 0.75, 1.0):
                            wx, wz = turn(y, 0.5, zm)
                            along = wx if axis == "x" else wz
                            if abs(along - a) <= 1e-9:
                                want = left + (right - left) * a
                                if abs(t_of(w, j, zm) - want) > 1e-9:
                                    errs.append(f"w{w} j{j} {axis}{'+' if d > 0 else '-'} at along {a}: model {t_of(w, j, zm)} want {want}")
            m = wedge_mesh(w, j)
            ys = [p[1] for fs in m.faces.values() for pts, _ in fs for p, _ in pts]
            if min(ys) < -EPS or max(ys) > 1 + EPS:
                errs.append(f"w{w} j{j}: geometry outside the cell ({min(ys)}..{max(ys)})")
            heads = [p for pts, n in m.faces.get("head", []) for p, _ in pts if n[1] > 0.5]
            for p in heads:
                if abs(p[1] - max(0.0, t_of(w, j, p[2]))) > 1e-6:
                    errs.append(f"w{w} j{j}: head top {p} off the rail line")
            if not heads:
                errs.append(f"w{w} j{j}: no head top")
    return errs


def outputs() -> dict:
    out = {}
    for w in range(1, MAX_W + 1):
        for j in range(w):
            out[f"models/{OBJ_DIR}/w{w}_j{j}.obj"] = obj_text(w, j, wedge_mesh(w, j))
            out[f"models/block/slide_rail_slope/w{w}_j{j}.json"] = json.dumps(model_json("slide_rail", w, j), indent=2) + "\n"
            out[f"models/block/slide_rail_drive_slope/w{w}_j{j}.json"] = json.dumps(model_json("slide_rail_drive", w, j), indent=2) + "\n"
            out[f"models/block/slide_rail_slope/buffer_w{w}_j{j}.json"] = json.dumps(buffer_json(w, j), indent=2) + "\n"
    out[f"models/{OBJ_DIR}/slide_rail_slope.mtl"] = MTL
    for rail in ("slide_rail", "slide_rail_drive"):
        out[f"blockstates/{rail}.json"] = json.dumps(blockstate(rail), indent=2) + "\n"
    return out


def main() -> int:
    errs = self_check()
    for e in errs:
        print("SELF-CHECK", e)
    if errs:
        return 1
    files = outputs()
    if "--check" in sys.argv:
        bad = [rel for rel, text in files.items() if not (ASSETS / rel).exists() or (ASSETS / rel).read_text(encoding="utf-8") != text]
        for rel in bad:
            print("DIFFERS", rel)
        print(f"checked {len(files)} files, {len(bad)} differ")
        return 1 if bad else 0
    for rel, text in files.items():
        p = ASSETS / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8", newline="\n")   # LF on every machine (step-2 review low 4)
    print(f"wrote {len(files)} files; self-check ok")
    return 0


if __name__ == "__main__":
    sys.exit(main())
