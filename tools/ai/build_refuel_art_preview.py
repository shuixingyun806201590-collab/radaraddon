"""AR-ART aerial refuel art review (PL-018; user 11-12 "美术方面你得给我看看"): three looks for the hose-and-drogue set,
shown in one 3D page for the user to pick from. Not game code, not a game screenshot; nothing here is registered.

What each look draws (16 px per block, TK-ART-001: four tones per material, flat fills, geometry carries the silhouette):
- the pod, 12 px round, built from blocks facing north: nose / body (repeatable) / tail. The tail is the working block
  (reel, hose exit, red / amber / green lamp bar under the opening); nose and body would be decoration only.
  A = KC-130 Mk.32B (blunt ogive, dark cap, olive drogue); B = KC-135 MPRS / Cobham (flat nose, two-blade ram-air
  turbine, dark ring stripes, white drogue); C = UPAZ / H-6U / Y-20U family (long sharp cone, red rings, round access
  panels, red rim on the opening, white drogue).
- the receiver probe block: fairing, 2 px pipe reaching 1 block forward, steel nozzle.
- hose (black, banded, 20 blocks) and drogue (steel coupling, spring sheath, 24 ribs, fabric petals): procedural here;
  in the game they are drawn by the hose renderer (AR-4), not block models.
The page: the tanker wing with the pod, the hose deploying and trailing, a receiver nose closing in, contact, push-in,
lamps red -> amber -> green, transfer, back-off, retract (PL-018 section 3 timings); a hangar row with all three side by
side next to a 1.8-block figure and plain blocks for scale.
Self-checks on run: every texture's colour count (clean, not dirty), every UV inside 0..16, no z-fighting faces
(tools/ai/zfight_lib.py) - the run fails loudly if any trips.
Run: python tools/ai/build_refuel_art_preview.py --out <file.html>               (artifact page: three.js from the CDN)
     python tools/ai/build_refuel_art_preview.py --out <file.html> --three <dir> (stand-alone, libraries inlined)
"""
from pathlib import Path
import argparse
import base64
import io
import json
import math
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib  # noqa: E402

CDN = ('<script src="https://cdnjs.cloudflare.com/ajax/libs/three.js/r128/three.min.js"></script>\n'
       '<script src="https://cdn.jsdelivr.net/npm/three@0.128.0/examples/js/controls/OrbitControls.js"></script>')
MAX_COLOURS = 8          # per texture: flat fills, no noise
CY = 6                   # pod axis height in its block (px): the pod spans y 0..12, a 4 px pylon stub fills 12..16
STEEL = ("#4a4e52", "#7d8286", "#a5aaae", "#cdd1d4")
LAMP_OFF = {"r": "#5b2621", "a": "#5c4a1d", "g": "#22472a"}
LAMP_ON = {"r": "#ff4b3a", "a": "#ffb42c", "g": "#4be35c"}
LAMP_DARK = "#26282b"

# four tones per material: deep seam, dark face, base, bright edge
STYLES = {
    "A": {"name": "A · 胖短卵头", "ref": "KC-130 Mk.32B", "chosen": True,
          "shell": ("#62686d", "#8e9499", "#b5bbbf", "#d5d9dc"), "cap": ("#2f3235", "#3d4044", "#4a4e52", "#5d6266"),
          "accent": None, "rim": STEEL[3], "drogue": ("#4e5233", "#62673f", "#767c4c", "#8d935d"),
          "drogue_rim": None, "hose_bands": ["#d9782b", "#e4e4df", "#e4e4df"],
          "notes": ["卵形机头 + 深色头罩，没有风车", "机身侧面一块检修口盖", "橄榄绿锥套；软管白色环，每 3 道里一道橙色"]},
    "B": {"name": "B · 风车直筒", "ref": "KC-135 MPRS / Cobham",
          "shell": ("#50555b", "#767c82", "#9ba1a7", "#c1c6ca"), "cap": ("#2a2d30", "#373a3e", "#44484c", "#575b60"),
          "accent": "#3a3f44", "rim": "#3a3f44", "drogue": ("#a9a69c", "#c8c5bb", "#e2e0d8", "#f2f1ec"),
          "drogue_rim": None, "hose_bands": ["#c9372e", "#c9372e", "#c9372e"],
          "blade": ("#6d7277", "#8c9196", "#c9372e", "#efeee9"),
          "notes": ["平头 + 深色桨毂 + 两叶冲压空气涡轮（叶尖红白）", "几道深色环", "白色羽毛球锥套；软管红色环"]},
    "C": {"name": "C · 尖锥长筒", "ref": "UPAZ（伊尔-78）/ 轰油-6 / 运油-20",
          "shell": ("#7a8185", "#a8aeb1", "#ccd1d3", "#e6e9ea"), "cap": ("#7a8185", "#959ca0", "#b0b6b9", "#ccd1d3"),
          "accent": "#b8302a", "rim": "#b8302a", "drogue": ("#aeaba2", "#cbc8bf", "#e4e2db", "#f3f2ee"),
          "drogue_rim": "#b8302a", "hose_bands": ["#e4e4df", "#e4e4df", "#c9372e"],
          "notes": ["长尖锥机头，两道红环", "机身圆形检修口盖", "出管口红边；白色锥套带红边；软管白环，每 3 道里一道红色"]},
}


# ---------------------------------------------------------------- textures (PIL, 16x16, flat)
def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def img(fill):
    from PIL import Image
    return Image.new("RGBA", (16, 16), hx(fill))


def zpattern(st, part):
    """Colour per texel along the pod (u = z, 0..15): base with seams and rings for this part."""
    seam, dark, base, bright = st["shell"]
    col = [base] * 16
    marks = {"A": {"nose": [(7, 8, seam)], "body": [(0, 1, seam)], "tail": [(0, 1, seam), (10, 11, seam)],
                   "compact": [(4, 5, seam), (11, 12, seam)]},
             "B": {"nose": [(6, 8, st["accent"])], "body": [(0, 1, seam), (11, 13, st["accent"])],
                   "tail": [(0, 1, seam), (4, 5, st["accent"])]},
             "C": {"nose": [(5, 7, st["accent"]), (9, 10, st["accent"])], "body": [(0, 1, seam)],
                   "tail": [(0, 1, seam), (8, 9, seam)]}}
    key = [k for k, s in STYLES.items() if s is st][0]
    for z0, z1, c in marks[key].get(part, []):
        for z in range(z0, z1):
            col[z] = c
    return col


def tex_side(st, part):
    """Long faces east / west: u = z along the pod, v = 16 - y."""
    im = img(st["shell"][2])
    px = im.load()
    col = zpattern(st, part)
    for u in range(16):
        for v in range(16):
            px[u, v] = hx(col[u])
    seam = hx(st["shell"][0])
    key = [k for k, s in STYLES.items() if s is st][0]
    if part == "body" and key == "A":            # a side hatch: seam outline
        for u in range(4, 12):
            px[u, 6] = px[u, 12] = seam
        for v in range(6, 13):
            px[4, v] = px[11, v] = seam
    if part == "body" and key == "C":            # a round access panel
        for u in range(16):
            for v in range(16):
                r = math.hypot(u + .5 - 8, v + .5 - 9.5)
                if 2.6 < r <= 3.6:
                    px[u, v] = seam
    return im


def tex_top(st, part):
    """Up / down faces: v = z along the pod."""
    im = img(st["shell"][2])
    px = im.load()
    col = zpattern(st, part)
    for u in range(16):
        for v in range(16):
            px[u, v] = hx(col[v])
    return im


def tex_tail_end(st, stowed):
    """The tail's back face (south, u = x, v = 16 - y; the opening is centred on the pod axis): rim, then either the
    stowed drogue (fabric ring around the steel coupling) or the dark empty throat with the hose in it."""
    im = img(st["shell"][2])
    px = im.load()
    rim = hx(st["rim"])
    d = st["drogue"]
    for u in range(16):
        for v in range(16):
            r = math.hypot(u + .5 - 8, v + .5 - (16 - CY))
            a = math.atan2(v + .5 - (16 - CY), u + .5 - 8)
            if 3.0 < r <= 4.0:
                px[u, v] = rim
            elif r <= 3.0:
                if not stowed:
                    px[u, v] = hx("#1c1e21") if r > 1.0 else hx("#26272a")
                elif r > 1.5:
                    px[u, v] = hx(d[2] if int((a + math.pi) / (2 * math.pi) * 12) % 2 else d[1])
                else:
                    px[u, v] = hx(STEEL[2] if r > .7 else STEEL[0])
    return im


def tex_lamp(state):
    """The lamp bar's back face: red / amber / green, 2 px each, between dark ends (x 4..12, rows v 14..16)."""
    im = img(LAMP_DARK)
    px = im.load()
    for i, k in enumerate("rag"):
        c = hx((LAMP_ON if state == k else LAMP_OFF)[k])
        for u in range(5 + 2 * i, 7 + 2 * i):
            for v in range(14, 16):
                px[u, v] = c
    return im


def tex_blade(st):
    """A ram-air turbine blade along v (tip at v 0): grey, a white band, a red tip."""
    b = st["blade"]
    im = img(b[1])
    px = im.load()
    for u in range(16):
        for v in range(16):
            px[u, v] = hx(b[2] if v < 2 else b[3] if v < 3 else b[1] if u % 4 else b[0])
    return im


def tex_flat(c):
    return img(c)


def tex_nozzle():
    im = img(STEEL[2])
    px = im.load()
    for u in range(16):
        for v in range(16):
            r = math.hypot(u + .5 - 8, v + .5 - 13)    # the nozzle's front face, centred on the pipe (y 3)
            if r <= .8:
                px[u, v] = hx(STEEL[0])
            elif r <= 1.6:
                px[u, v] = hx(STEEL[3])
    return im


# ---------------------------------------------------------------- geometry: round bodies from blocks
def profile(d):
    """Columns (width, height) of a d px round section: an octagon in 1 px steps, no two columns overlapping."""
    if d >= 6:
        return [(1, d - 4), (1, d - 2), (d - 4, d), (1, d - 2), (1, d - 4)]
    if d == 4:
        return [(1, 2), (2, 4), (1, 2)]
    return [(d, d)]


def zwrap(a, b):
    """UV along the pod for an element reaching past the block (models may run -16..32): back into 0..16."""
    if b <= 0:
        return a + 16, b + 16
    if a >= 16:
        return a - 16, b - 16
    return max(0, a), min(16, b)


def ywrap(a, b):
    return zwrap(a, b)


def round_run(name, slices, cx, cy, keys):
    """slices: [(z0, z1, d, keyset)] front (north) to back; keyset names the textures for side / top / end faces.
    Ends are drawn only where they show: the bigger of two neighbours keeps the shared face, equal ones drop it."""
    els = []
    for k, (z0, z1, d, ks) in enumerate(slices):
        prev = slices[k - 1][2] if k > 0 else 0
        nxt = slices[k + 1][2] if k + 1 < len(slices) else 0
        cols = profile(d)
        x = cx - d / 2
        for i, (w, h) in enumerate(cols):
            x0, x1, y0, y1 = x, x + w, cy - h / 2, cy + h / 2
            x = x1
            hl = cols[i - 1][1] if i > 0 else 0
            hr = cols[i + 1][1] if i + 1 < len(cols) else 0
            uz0, uz1 = zwrap(z0, z1)
            vy0, vy1 = ywrap(16 - y1, 16 - y0)
            t = keys[ks]
            faces = {"up": {"texture": t["top"], "uv": [x0, uz0, x1, uz1]},
                     "down": {"texture": t["top"], "uv": [x0, uz1, x1, uz0]}}
            if h > hl:
                faces["west"] = {"texture": t["side"], "uv": [uz0, vy0, uz1, vy1]}
            if h > hr:
                faces["east"] = {"texture": t["side"], "uv": [uz1, vy0, uz0, vy1]}
            if d > prev:
                faces["north"] = {"texture": t.get("front", t["end"]), "uv": [16 - x1, vy0, 16 - x0, vy1]}
            if d > nxt:
                faces["south"] = {"texture": t.get("back", t["end"]), "uv": [x0, vy0, x1, vy1]}
            els.append({"name": f"{name}{k}_{i}", "from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces})
    return els


def box(name, a, b, tex, faces=("up", "down", "north", "south", "east", "west"), uv=None, cull=()):
    x0, y0, z0 = a
    x1, y1, z1 = b
    auto = {"up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0], "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0],
            "south": [x0, 16 - y1, x1, 16 - y0], "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0]}
    el = {"name": name, "from": list(a), "to": list(b), "faces": {}}
    for d in faces:
        t = tex.get(d) if isinstance(tex, dict) else tex
        if t is None:
            continue
        u = (uv or {}).get(d)
        if u is None:
            u = auto[d]
            u = [min(16, max(0, c)) for c in u]
        el["faces"][d] = {"texture": t, "uv": u}
        if d in cull:
            el["faces"][d]["cullface"] = d
    return el


def pylon(z0, z1):
    return box("pylon", (6, 12, z0), (10, 16, z1), "#pylon", faces=("north", "south", "east", "west"))


SLICES = {
    "A": {"nose": [(-2, 0, 4, "cap"), (0, 2, 6, "nose"), (2, 4, 8, "nose"), (4, 7, 10, "nose"), (7, 16, 12, "nose")],
          "tail": [(0, 10, 12, "tail"), (10, 16, 10, "tailend")],
          "compact": [(-2, 0, 4, "cap"), (0, 2, 8, "nose"), (2, 4, 10, "nose"), (4, 12, 12, "compact"), (12, 16, 10, "compactend")]},
    "B": {"nose": [(-4, -2, 2, "cap"), (-2, 0, 4, "cap"), (0, 2, 10, "nose"), (2, 16, 12, "nose")],
          "tail": [(0, 12, 12, "tail"), (12, 16, 10, "tailend")]},
    "C": {"nose": [(-8, -6, 2, "cap"), (-6, -4, 4, "cone"), (-4, -2, 6, "cone"), (-2, 0, 8, "cone"), (0, 3, 10, "nose"),
                   (3, 16, 12, "nose")],
          "tail": [(0, 12, 12, "tail"), (12, 16, 10, "tailend")]},
}


def pod_models(key):
    """The pod's block models for one look: nose, body, tail x (stowed / out) x (lamp off / red / amber / green)."""
    st = STYLES[key]
    p = f"radaraddon:block/refuel_pod_{key.lower()}"
    common = {"side_nose": p + "_nose_side", "top_nose": p + "_nose_top", "side_body": p + "_body_side",
              "top_body": p + "_body_top", "side_tail": p + "_tail_side", "top_tail": p + "_tail_top", "shell": p + "_shell",
              "cap": p + "_cap", "pylon": p + "_shell", "particle": p + "_shell"}
    keys = {"cap": {"side": "#cap", "top": "#cap", "end": "#cap"}, "cone": {"side": "#shell", "top": "#shell", "end": "#shell"},
            "nose": {"side": "#side_nose", "top": "#top_nose", "end": "#shell"},
            "body": {"side": "#side_body", "top": "#top_body", "end": "#shell"},
            "tail": {"side": "#side_tail", "top": "#top_tail", "end": "#shell"},
            "tailend": {"side": "#side_tail", "top": "#top_tail", "end": "#shell", "back": "#tail_end"},
            "compact": {"side": "#side_compact", "top": "#top_compact", "end": "#shell"},
            "compactend": {"side": "#side_compact", "top": "#top_compact", "end": "#shell", "back": "#tail_end"}}
    out = {}
    nose = round_run("nose", SLICES[key]["nose"], 8, CY, keys) + [pylon(8, 16)]
    if key == "B":                                   # the ram-air turbine: two blades on the spinner
        nose.append(box("blade_up", (7.25, CY + 2, -1.5), (8.75, CY + 10, -.5), "#blade",
                        uv={"north": [0, 0, 1.5, 8], "south": [0, 0, 1.5, 8], "east": [1, 0, 2, 8], "west": [1, 0, 2, 8],
                            "up": [0, 0, 1.5, 1], "down": [0, 8, 1.5, 9]}))
        nose.append(box("blade_down", (7.25, CY - 10, -1.5), (8.75, CY - 2, -.5), "#blade",
                        uv={"north": [0, 8, 1.5, 0], "south": [0, 8, 1.5, 0], "east": [1, 8, 2, 0], "west": [1, 8, 2, 0],
                            "up": [0, 8, 1.5, 9], "down": [0, 0, 1.5, 1]}))
        common["blade"] = p + "_blade"
    out[f"refuel_pod_{key.lower()}_nose"] = {"textures": dict(common), "elements": nose}
    out[f"refuel_pod_{key.lower()}_body"] = {"textures": dict(common),
                                             "elements": round_run("body", [(0, 16, 12, "body")], 8, CY, keys) + [pylon(0, 16)]}
    if "compact" in SLICES[key]:
        common["side_compact"] = p + "_compact_side"
        common["top_compact"] = p + "_compact_top"
    for stowed in (True, False):
        for lamp in ("off", "r", "a", "g"):
            t = dict(common)
            t["tail_end"] = p + ("_tail_end_stowed" if stowed else "_tail_end_open")
            t["lamp"] = "radaraddon:block/refuel_lamp_" + (lamp if lamp == "off" else lamp + "_lit")
            t["lamp_dark"] = "radaraddon:block/refuel_lamp_dark"
            els = round_run("tail", SLICES[key]["tail"], 8, CY, keys) + [pylon(0, 10)]
            els.append(box("lamps", (4, 0, 15), (12, 2, 16.5), {"south": "#lamp", "down": "#lamp_dark", "east": "#lamp_dark",
                                                                 "west": "#lamp_dark", "north": None, "up": None}))
            out[f"refuel_pod_{key.lower()}_tail_{'stowed' if stowed else 'out'}_{lamp}"] = {"textures": t, "elements": els}
            if "compact" in SLICES[key]:     # the single-block pod: nose, body, tail and lamps in one block, the same exit
                els = round_run("compact", SLICES[key]["compact"], 8, CY, keys) + [pylon(5, 13)]
                els.append(box("lamps", (4, 0, 15), (12, 2, 16.5), {"south": "#lamp", "down": "#lamp_dark", "east": "#lamp_dark",
                                                                     "west": "#lamp_dark", "north": None, "up": None}))
                out[f"refuel_pod_{key.lower()}_compact_{'stowed' if stowed else 'out'}_{lamp}"] = {"textures": t, "elements": els}
    return out


PROBE_SHELL = ("#5d6469", "#7f868b", "#9aa1a6", "#bcc2c6")


def probe_models():
    """The receiver probe block, one design for every look (facing north, sits on the fuselage): base plate, fairing,
    2 px pipe reaching 1 block forward, steel nozzle - 2 blocks overall."""
    p = "radaraddon:block/refuel_probe"
    keys = {"fair": {"side": "#shell", "top": "#shell", "end": "#shell"},
            "pipe": {"side": "#shell", "top": "#shell", "end": "#shell"},
            "noz": {"side": "#steel", "top": "#steel", "end": "#steel", "front": "#nozzle"}}
    els = [box("plate", (5, 0, 7), (11, 1, 16), "#shell", faces=("up", "north", "south", "east", "west"))]
    els += round_run("fair", [(4, 7, 2, "fair"), (7, 16, 4, "fair")], 8, 3, keys)
    els += round_run("pipe", [(-12, 0, 2, "pipe")], 8, 3, keys) + round_run("pipe_b", [(0, 4, 2, "pipe")], 8, 3, keys)
    els += round_run("noz", [(-16, -12, 4, "noz")], 8, 3, keys)
    return {"refuel_probe": {"textures": {"shell": p + "_shell", "steel": "radaraddon:block/refuel_steel",
                                                          "nozzle": "radaraddon:block/refuel_nozzle", "particle": p + "_shell"},
                                             "elements": els}}


def textures():
    out = {}
    for key, st in STYLES.items():
        p = f"radaraddon:block/refuel_pod_{key.lower()}"
        for part in ("nose", "body", "tail") + (("compact",) if "compact" in SLICES[key] else ()):
            out[f"{p}_{part}_side"] = tex_side(st, part)
            out[f"{p}_{part}_top"] = tex_top(st, part)
        out[p + "_shell"] = tex_flat(st["shell"][2])
        out[p + "_cap"] = tex_flat(st["cap"][2])
        out[p + "_tail_end_stowed"] = tex_tail_end(st, True)
        out[p + "_tail_end_open"] = tex_tail_end(st, False)
        if "blade" in st:
            out[p + "_blade"] = tex_blade(st)
    for lamp in ("off", "r", "a", "g"):
        out["radaraddon:block/refuel_lamp_" + (lamp if lamp == "off" else lamp + "_lit")] = tex_lamp(lamp)
    out["radaraddon:block/refuel_lamp_dark"] = tex_flat(LAMP_DARK)
    out["radaraddon:block/refuel_probe_shell"] = tex_flat(PROBE_SHELL[2])
    out["radaraddon:block/refuel_steel"] = tex_flat(STEEL[2])
    out["radaraddon:block/refuel_nozzle"] = tex_nozzle()
    return out


def uri(im):
    buf = io.BytesIO()
    im.save(buf, "PNG")
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()


# ---------------------------------------------------------------- self-checks
def check(models, texs):
    bad = []
    for ref, im in texs.items():
        n = len(im.getcolors(maxcolors=4096) or range(4097))
        if n > MAX_COLOURS:
            bad.append(f"texture {ref}: {n} colours > {MAX_COLOURS}")
    for name, m in models.items():
        for el in m["elements"]:
            for c in el["from"] + el["to"]:
                if not -16 <= c <= 32:
                    bad.append(f"{name}/{el['name']}: coordinate {c} outside -16..32")
            for d, f in el["faces"].items():
                if any(not 0 <= c <= 16 for c in f["uv"]):
                    bad.append(f"{name}/{el['name']} {d}: uv {f['uv']} outside 0..16")
                ref = m["textures"].get(f["texture"][1:])
                if ref not in texs:
                    bad.append(f"{name}/{el['name']} {d}: texture {f['texture']} -> {ref} missing")
        hits = zfight_lib.scan_data(m)
        if hits:
            bad.append(f"{name}: {len(hits)} z-fighting face pairs, e.g. {hits[0]}")
    return bad


PAGE = r'''<title>软管加油外观</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Barlow+Condensed:wght@500;600;700&family=IBM+Plex+Mono:wght@400;500&family=Noto+Sans+SC:wght@400;500;700&display=swap">
<style>
/* Layout: the sky fills the view edge to edge; a control rail on the right (under the view on phones). */
:root {
  --bg: #e8ebee; --panel: #f5f6f7; --fg: #1c1e21; --muted: #59606a; --line: #d2d7dd; --chip: #e2e6ea;
  --accent: #9a6d05; --accent-fill: #d8a72a; --sel: #1c1e21; --sel-ink: #f5f6f7;
  --sky-top: #8fb3d6; --sky-bottom: #dfe8f0; --label-bg: rgba(28, 30, 33, .82); --label-fg: #f5f6f7;
  --lamp-r: #d8402f; --lamp-a: #e09a12; --lamp-g: #2f9e45;
  --font-display: "Barlow Condensed", "Noto Sans SC", system-ui, sans-serif;
  --font-body: "Noto Sans SC", system-ui, sans-serif;
  --font-mono: "IBM Plex Mono", ui-monospace, monospace;
}
@media (prefers-color-scheme: dark) { :root:not([data-theme="light"]) {
  --bg: #111316; --panel: #191c20; --fg: #e5e7ea; --muted: #99a1ab; --line: #2a2f35; --chip: #23282e;
  --accent: #e6b84a; --accent-fill: #d8a72a; --sel: #e5e7ea; --sel-ink: #111316;
  --sky-top: #1d2a38; --sky-bottom: #4d5d6d; --label-bg: rgba(245, 246, 247, .9); --label-fg: #111316;
  --lamp-r: #ff6a55; --lamp-a: #ffc043; --lamp-g: #5fe073; color-scheme: dark } }
:root[data-theme="dark"] {
  --bg: #111316; --panel: #191c20; --fg: #e5e7ea; --muted: #99a1ab; --line: #2a2f35; --chip: #23282e;
  --accent: #e6b84a; --accent-fill: #d8a72a; --sel: #e5e7ea; --sel-ink: #111316;
  --sky-top: #1d2a38; --sky-bottom: #4d5d6d; --label-bg: rgba(245, 246, 247, .9); --label-fg: #111316;
  --lamp-r: #ff6a55; --lamp-a: #ffc043; --lamp-g: #5fe073; color-scheme: dark }
html, body { height: 100%; }
body { background: var(--bg); color: var(--fg); font-family: var(--font-body); font-size: 14px; line-height: 1.55; }
.app { display: grid; grid-template-columns: minmax(0, 1fr) 360px; height: 100%; }
.view { position: relative; min-width: 0; min-height: 0; overflow: hidden;
  background: linear-gradient(var(--sky-top), var(--sky-bottom)); }
.view canvas { display: block; width: 100%; height: 100%; touch-action: none; }
.tag { position: absolute; left: 0; top: 0; pointer-events: none; white-space: nowrap; font: 600 13px/1 var(--font-display);
  letter-spacing: .04em; padding: 4px 7px; border-radius: 3px; background: var(--label-bg); color: var(--label-fg);
  transform: translate(-50%, -130%); }
.status { position: absolute; left: max(16px, env(safe-area-inset-left, 0px)); top: 16px; display: flex; gap: 8px; align-items: center;
  background: var(--label-bg); color: var(--label-fg); padding: 7px 11px; border-radius: 4px; font-size: 13px; max-width: calc(100% - 32px); }
.dot { width: 11px; height: 11px; border-radius: 50%; flex: none; background: var(--lamp-r); box-shadow: 0 0 0 2px rgba(0,0,0,.25); }
.dot[data-l="a"] { background: var(--lamp-a); } .dot[data-l="g"] { background: var(--lamp-g); }
.panel { background: var(--panel); border-left: 1px solid var(--line); overflow-y: auto; padding-block: 22px 28px;
  padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px));
  display: flex; flex-direction: column; gap: 18px; }
.eyebrow { margin: 0; font: 600 12px/1 var(--font-display); letter-spacing: .14em; text-transform: uppercase; color: var(--muted); }
h1 { margin: 6px 0 0; font: 700 34px/1 var(--font-display); letter-spacing: .02em; text-wrap: balance; }
h2 { margin: 0; font: 600 20px/1.1 var(--font-display); letter-spacing: .03em; }
.stripe { height: 6px; margin-top: 12px; background: repeating-linear-gradient(90deg, var(--lamp-r) 0 33.3%, var(--lamp-a) 33.3% 66.6%, var(--lamp-g) 66.6% 100%); }
.lede { margin: 12px 0 0; color: var(--muted); }
.styles { display: grid; gap: 8px; }
.style { display: grid; grid-template-columns: auto 1fr; gap: 4px 10px; text-align: left; padding: 10px 12px; border-radius: 6px;
  border: 1px solid var(--line); background: var(--chip); color: var(--fg); cursor: pointer; font: inherit; }
.style[aria-pressed="true"] { border-color: var(--sel); box-shadow: inset 0 0 0 1px var(--sel); background: var(--panel); }
.style .sw { grid-row: span 2; display: flex; flex-direction: column; gap: 3px; padding-top: 2px; }
.style .sw i { display: block; width: 22px; height: 9px; border-radius: 2px; box-shadow: inset 0 0 0 1px rgba(0,0,0,.15); }
.style b { font: 600 18px/1.1 var(--font-display); letter-spacing: .03em; }
.style .ref { color: var(--muted); font-size: 12.5px; }
.style ul { grid-column: 2; margin: 2px 0 0; padding-left: 16px; color: var(--muted); font-size: 12.5px; }
.row { display: flex; gap: 8px; flex-wrap: wrap; }
button.b { font: 500 13.5px/1 var(--font-body); padding: 9px 12px; border-radius: 4px; border: 1px solid var(--line);
  background: var(--chip); color: var(--fg); cursor: pointer; }
button.b:hover, .style:hover { border-color: var(--muted); }
button:focus-visible, input:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
button.primary { background: var(--accent-fill); border-color: var(--accent-fill); color: #1c1e21; font-weight: 700; }
.views button { flex: 1 1 auto; }
.timeline { display: grid; gap: 8px; padding-top: 12px; border-top: 1px solid var(--line); }
input[type=range] { width: 100%; accent-color: var(--accent-fill); margin: 0; }
.readout { display: flex; gap: 14px; flex-wrap: wrap; font-variant-numeric: tabular-nums; color: var(--muted); font-size: 12.5px; }
.readout span b { font: 500 15px/1 var(--font-mono); color: var(--fg); }
.parts { margin: 0; padding: 12px 0 0; list-style: none; display: grid; gap: 7px; border-top: 1px solid var(--line); }
.parts li { display: grid; gap: 1px; }
.parts b { font-weight: 500; }
.parts span { color: var(--muted); font-size: 12.5px; }
.ask { border-top: 1px solid var(--line); padding-top: 12px; }
.ask ol { margin: 8px 0 0; padding-left: 18px; display: grid; gap: 6px; }
.ask li span { color: var(--muted); font-size: 12.5px; display: block; }
.note { margin: 0; color: var(--muted); font-size: 12.5px; }
.axis-head { display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap; }
.num { font: 500 20px/1 var(--font-mono); font-variant-numeric: tabular-nums; margin-left: auto; }
.unit { color: var(--muted); font-family: var(--font-mono); font-size: 12.5px; }
.speeds button, .kinds button { flex: 1 1 auto; }
button.b:disabled { opacity: .45; cursor: not-allowed; }
.chosen { grid-column: 2; justify-self: start; font: 600 11px/1 var(--font-display); letter-spacing: .08em; padding: 3px 6px;
  border-radius: 2px; background: var(--accent-fill); color: #1c1e21; }
@media (max-width: 860px) {
  html, body { height: auto; }
  .app { grid-template-columns: 1fr; height: auto; }
  .view { height: 60vh; min-height: 340px; }
  .panel { border-left: 0; border-top: 1px solid var(--line); overflow: visible; }
}
</style>
<div class="app">
  <div class="view" id="view">
    <div class="status" id="status"><span class="dot" id="dot"></span><span id="phase">收起</span></div>
    <div id="tags"></div>
  </div>
  <aside class="panel">
    <header>
      <p class="eyebrow">PL-018 · AR-ART 美术定稿</p>
      <h1>软管加油外观</h1>
      <div class="stripe" aria-hidden="true"></div>
      <p class="lede">11-13 定了外观 A。吊舱按游戏比例（16 px 一格）挂在一段加油机机翼下面，自动演示放管、对接、输油、脱开、收管；拖下面的速度滑块，看软管怎样随速度变形。B、C 留作对照。</p>
    </header>
    <div class="styles" id="styles" role="group" aria-label="外观方案"></div>
    <div class="row views" role="group" aria-label="视角">
      <button class="b" type="button" data-view="all">总览</button>
      <button class="b" type="button" data-view="pilot">受油机视角</button>
      <button class="b" type="button" data-view="pod">吊舱</button>
      <button class="b" type="button" data-view="drogue">锥套</button>
      <button class="b" type="button" data-view="probe">受油管</button>
      <button class="b" type="button" data-view="hangar">三款并排</button>
    </div>
    <div class="row kinds" role="group" aria-label="吊舱形式">
      <button class="b" type="button" data-kind="seg">分段吊舱（4 格）</button>
      <button class="b" type="button" data-kind="compact">单方块吊舱</button>
    </div>
    <section class="timeline">
      <div class="axis-head"><h2>加油机速度</h2><span class="num" id="v-speed">60</span><span class="unit">m/s</span></div>
      <input type="range" id="speed" min="0" max="105" step="1" value="60" aria-label="加油机速度">
      <div class="row speeds" role="group" aria-label="常用速度">
        <button class="b" type="button" data-speed="0">0 悬停</button><button class="b" type="button" data-speed="25">25</button>
        <button class="b" type="button" data-speed="60">60 螺旋桨</button><button class="b" type="button" data-speed="105">105 喷气</button>
      </div>
      <p class="note">管子的形状 = 重力和气流阻力的平衡：速度 0 时整根垂直挂下，越快越往后拖。改速度时管子慢半拍跟上、摆一两下再停。锥套口朝向跟着管子走，口偏得太多（低速时口朝下）时，朝前的受油管对不上，演示里的受油机就不去接。</p>
    </section>
    <section class="timeline">
      <div class="row"><button class="b primary" id="play" type="button">暂停演示</button></div>
      <input type="range" id="scrub" min="0" max="1000" value="0" aria-label="演示进度">
      <div class="readout"><span>管长 <b id="r-len">0.0</b> / 20 格</span><span>已输 <b id="r-fuel">0.0</b> 桶</span></div>
    </section>
    <ul class="parts">
      <li><b>吊舱尾段（功能方块）</b><span>卷盘、出管口、三色灯条（红 / 琥珀 / 绿，灯在出管口下面，受油机从后面正好看见）</span></li>
      <li><b>吊舱机头、机身（装饰方块，可接长）</b><span>直径 12 px，带 4 px 挂架；机身可以接任意节，演示里是 机头 + 2 节机身 + 尾段 = 4 格</span></li>
      <li><b>单方块吊舱（功能方块）</b><span>机头、机身、出管口、灯条压进一格，逻辑和尾段完全一样；小飞机挂一个就够</span></li>
      <li><b>软管</b><span>20 格，粗约 2.5 px，黑色带色环；靠锥套一段是钢弹簧护套</span></li>
      <li><b>锥套</b><span>直径 1 格：钢接头、24 根肋条、外圈伞衣；收起时缩在出管口里</span></li>
      <li><b>受油管（功能方块，三套通用）</b><span>装在机身上；管子 2 px，往前伸出 1 格（共 2 格长），钢喷嘴</span></li>
    </ul>
    <section class="ask">
      <h2>已定</h2>
      <ol>
        <li>外观 A<span>B、C 留在页面里只作对照</span></li>
        <li>分段吊舱和单方块吊舱都做<span>"只有方块的"按单方块版本理解；如果不是这个意思，告诉我</span></li>
        <li>什么液体都能运<span>一次一种，不做燃油过滤</span></li>
        <li>软管随速度变形<span>只算管子自己，不对任何一架飞机施力</span></li>
        <li>加满自动脱开（11-14）<span>推进去后最近 2 秒受油机平均每秒收不到 0.2 桶就松开（发动机耗的那一点不算）；加油机没油时仍挂着、亮琥珀灯</span></li>
      </ol>
    </section>
    <p class="note">网页示意，不是游戏截图：光照、灯的亮度以游戏为准；软管和锥套在游戏里由渲染器画（AR-4），这里是同样尺寸的示意几何。</p>
  </aside>
</div>
__LIB__
<script>
(function () {
const MODELS = __MODELJSON__, TEX = __TEXJSON__, STYLES = __STYLEJSON__;
const view = document.getElementById('view');
const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true, preserveDrawingBuffer: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
view.prepend(renderer.domElement);
const scene = new THREE.Scene();
const cam = new THREE.PerspectiveCamera(36, 1, 0.05, 320);
const orbit = new THREE.OrbitControls(cam, renderer.domElement);
orbit.enableDamping = true; orbit.dampingFactor = 0.12; orbit.minDistance = 0.8; orbit.maxDistance = 80;
scene.add(new THREE.HemisphereLight(0xeef3f8, 0x6a6458, 0.75));
const sun = new THREE.DirectionalLight(0xfff2dc, 0.8); sun.position.set(-20, 60, -14); sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048); sun.shadow.bias = -0.0004;
Object.assign(sun.shadow.camera, { left: -30, right: 30, top: 30, bottom: -30, near: 1, far: 160 });
sun.target.position.set(6, 10, 12); scene.add(sun); scene.add(sun.target);

// ---- block models (Minecraft model JSON -> meshes, nearest filtering; "_lit" textures drawn full-bright like a lamp) ----
const loader = new THREE.TextureLoader(); const T = {};
for (const k in TEX) { const t = loader.load(TEX[k]); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter; T[k] = t; }
const MAT = {};
function mat(k) { return MAT[k] || (MAT[k] = /_lit$/.test(k) ? new THREE.MeshBasicMaterial({ map: T[k] })
  : new THREE.MeshLambertMaterial({ map: T[k], alphaTest: 0.5 })); }
const FACES = { up: { axis: 1, at: 'to', uv: p => [p[0], p[2]] }, down: { axis: 1, at: 'from', uv: p => [p[0], 16 - p[2]] },
  north: { axis: 2, at: 'from', uv: p => [16 - p[0], 16 - p[1]] }, south: { axis: 2, at: 'to', uv: p => [p[0], 16 - p[1]] },
  west: { axis: 0, at: 'from', uv: p => [p[2], 16 - p[1]] }, east: { axis: 0, at: 'to', uv: p => [16 - p[2], 16 - p[1]] } };
const NORMAL = { up: [0, 1, 0], down: [0, -1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
const BUILT = {};
function buildModel(name) {
  if (BUILT[name]) return BUILT[name].clone();
  const json = MODELS[name], g = new THREE.Group();
  for (const el of json.elements) for (const dir in el.faces) {
    const f = el.faces[dir], F = FACES[dir], tn = json.textures[f.texture.slice(1)];
    const ax = F.axis, o = [0, 1, 2].filter(a => a !== ax), fixed = el[F.at][ax], pts = [];
    for (const a of [el.from[o[0]], el.to[o[0]]]) for (const b of [el.from[o[1]], el.to[o[1]]]) {
      const p = [0, 0, 0]; p[ax] = fixed; p[o[0]] = a; p[o[1]] = b; pts.push(p); }
    const au = pts.map(F.uv), us = au.map(x => x[0]), vs = au.map(x => x[1]);
    const u0 = Math.min(...us), u1 = Math.max(...us), v0 = Math.min(...vs), v1 = Math.max(...vs);
    const fuv = f.uv || [u0, v0, u1, v1];
    const n = NORMAL[dir]; let order = [0, 1, 3, 0, 3, 2];
    const sub = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
    const cr = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
    const nn = cr(sub(pts[1], pts[0]), sub(pts[3], pts[0]));
    if (nn[0] * n[0] + nn[1] * n[1] + nn[2] * n[2] < 0) order = [0, 3, 1, 0, 2, 3];
    const pos = [], uv = [];
    for (const i of order) { const p = pts[i]; pos.push(p[0] / 16 - .5, p[1] / 16 - .5, p[2] / 16 - .5);
      const fu = (au[i][0] - u0) / ((u1 - u0) || 1), fv = (au[i][1] - v0) / ((v1 - v0) || 1);
      uv.push((fuv[0] + fu * (fuv[2] - fuv[0])) / 16, 1 - (fuv[1] + fv * (fuv[3] - fuv[1])) / 16); }
    const geo = new THREE.BufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
    geo.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2)); geo.computeVertexNormals();
    const m = new THREE.Mesh(geo, mat(tn)); m.castShadow = m.receiveShadow = true; g.add(m); }
  BUILT[name] = g; return g.clone();
}
function put(parent, name, x, y, z, ry) {
  const m = buildModel(name), p = new THREE.Group(); p.add(m);
  p.rotation.y = -(ry || 0) * Math.PI / 180; p.position.set(x + .5, y + .5, z + .5); parent.add(p); return p;
}
function canvasTex(w, h, draw, rx, ry) {
  const c = document.createElement('canvas'); c.width = w; c.height = h; draw(c.getContext('2d'));
  const t = new THREE.CanvasTexture(c); t.magFilter = THREE.NearestFilter; t.minFilter = THREE.NearestFilter;
  t.wrapS = t.wrapT = THREE.RepeatWrapping; if (rx) t.repeat.set(rx, ry); return t;
}
const lam = c => new THREE.MeshLambertMaterial({ color: c });
function blockMat(base, line) { return new THREE.MeshLambertMaterial({ map: canvasTex(16, 16, g => { g.fillStyle = base; g.fillRect(0, 0, 16, 16);
  g.fillStyle = line; g.fillRect(0, 0, 16, 1); g.fillRect(0, 0, 1, 16); }) }); }
function cube(parent, m, x, y, z, sx, sy, sz) {
  const b = new THREE.Mesh(new THREE.BoxGeometry(sx || 1, sy || 1, sz || 1), m);
  b.position.set(x + (sx || 1) / 2, y + (sy || 1) / 2, z + (sz || 1) / 2); b.castShadow = b.receiveShadow = true; parent.add(b); return b;
}

// ---- the tanker: a stretch of wing (blocks), the pod hung under it facing north (flight is toward -z) ----
const WING_Y = 20, POD = { x: 6, y: WING_Y - 1, z: 0 };
const wingMat = blockMat('#c3c7ca', '#a9adb0'), wingDark = blockMat('#9da2a6', '#878c90');
for (let x = -6; x < 18; x++) for (let z = 0; z < 6; z++) cube(scene, z === 0 ? wingDark : wingMat, x, WING_Y, z);
for (let x = -9; x < -6; x++) for (let y = WING_Y - 2; y < WING_Y + 3; y++) for (let z = -6; z < 14; z++)
  if (x === -9 || y === WING_Y - 2 || y === WING_Y + 2 || z === -6 || z === 13) cube(scene, wingMat, x, y, z);
const podGroup = new THREE.Group(); scene.add(podGroup);
const EXIT = new THREE.Vector3(POD.x + .5, POD.y + 6 / 16, POD.z + 4);   // the tail block's back face, on the pod axis
let style = 'A', podKind = 'seg', tailKey = '';
const hasCompact = k => !!MODELS[`refuel_pod_${k.toLowerCase()}_compact_out_a`];
function buildPod(parent, key, x, y, z, tail, kind) {
  const k = key.toLowerCase();
  if (kind === 'compact' && hasCompact(key)) return put(parent, `refuel_pod_${k}_compact_${tail}`, x, y, z + 3);   // same exit
  put(parent, `refuel_pod_${k}_nose`, x, y, z); put(parent, `refuel_pod_${k}_body`, x, y, z + 1);
  put(parent, `refuel_pod_${k}_body`, x, y, z + 2); return put(parent, `refuel_pod_${k}_tail_${tail}`, x, y, z + 3);
}
function setPod(stowed, lamp) {
  const key = `${style}_${podKind}_${stowed ? 'stowed' : 'out'}_${lamp}`;
  if (key === tailKey) return; tailKey = key;
  while (podGroup.children.length) podGroup.remove(podGroup.children[0]);
  buildPod(podGroup, style, POD.x, POD.y, POD.z, `${stowed ? 'stowed' : 'out'}_${lamp}`, podKind);
}

// ---- hose and drogue (the game's hose renderer draws these; same sizes here) ----
const HOSE_R = 0.08, HOSE_LEN = 20;
function hoseTex(bands) { return canvasTex(96, 4, g => { g.fillStyle = '#232427'; g.fillRect(0, 0, 96, 4);
  g.fillStyle = '#2e3033'; g.fillRect(0, 0, 96, 1);
  bands.forEach((c, i) => { g.fillStyle = c; g.fillRect(i * 32 + 2, 0, 4, 4); }); }); }
const hoseMat = new THREE.MeshLambertMaterial({ map: hoseTex(STYLES.A.hose_bands) });
let hose = null;
// The hose's shape (card AR-1 r2 3.1): the load below a point = the drogue's (weight + drag) plus the hose's own per
// block; the hose there runs along that load. d = -v|v| (drag, backwards), its upward part capped (a dive never folds the
// hose); g = down; no speed -> straight down.
const HS = { WD: 1, WH: .06, V45D: 28, V45H: 40, N: 24, OMEGA: 2.5, ZETA: .55, DT: .05, G_MIN: .2 };
HS.UP_MAX = .8 * HS.V45D * HS.V45D;
function dragOf(v, g) {
  const sp = Math.hypot(...v), d = v.map(x => -x * sp), up = -(d[0] * g[0] + d[1] * g[1] + d[2] * g[2]);
  return up > HS.UP_MAX ? d.map((x, k) => x + (up - HS.UP_MAX) * g[k]) : d;
}
function shapeFree(E, v, g, len) {
  const d = dragOf(v, g), A = [0, 1, 2].map(k => HS.WD * g[k] + HS.WD / (HS.V45D * HS.V45D) * d[k]);
  const B = [0, 1, 2].map(k => HS.WH * g[k] + HS.WH / (HS.V45H * HS.V45H) * d[k]);
  const pts = [E.clone()], step = len / HS.N;
  for (let i = 0; i < HS.N; i++) {
    const s = len - (i + .5) * step; let c = [A[0] + B[0] * s, A[1] + B[1] * s, A[2] + B[2] * s], m = Math.hypot(...c);
    if (m < 1e-9) { c = g; m = Math.hypot(...g) || 1; }
    pts.push(pts[i].clone().add(new THREE.Vector3(c[0] / m * step, c[1] / m * step, c[2] / m * step)));
  }
  return pts;
}
function shapeAttached(E, tip, v, g, len) {
  const p = shapeFree(E, v, g, len), off = tip.clone().sub(p[HS.N]);
  return p.map((q, i) => q.clone().addScaledVector(off, i / HS.N));
}
// The lag and swing (card AR-1 r2 3.2): a damped spring on the speed v and on g (used normalised) at the server's fixed
// 0.05 s tick, drawn interpolated between the last two ticks.
const SW = { v: [0, 0, -60], vv: [0, 0, 0], g: [0, -1, 0], gv: [0, 0, 0], gDir: [0, -1, 0], pv: [0, 0, -60], pg: [0, -1, 0], acc: 0 };
function springStep(x, v, target) { const w = HS.OMEGA, z = HS.ZETA;
  for (let k = 0; k < 3; k++) { v[k] += (-w * w * (x[k] - target[k]) - 2 * z * w * v[k]) * HS.DT; x[k] += v[k] * HS.DT; } }
function swingAdvance(dt, vT, gT) {
  SW.acc += dt;
  while (SW.acc >= HS.DT) { SW.acc -= HS.DT; SW.pv = SW.v.slice(); SW.pg = SW.gDir.slice();
    springStep(SW.v, SW.vv, vT); springStep(SW.g, SW.gv, gT);
    const m = Math.hypot(...SW.g); if (m >= HS.G_MIN) SW.gDir = SW.g.map(x => x / m); }
}
function swingNow() { const a = SW.acc / HS.DT, g = SW.gDir.map((x, k) => SW.pg[k] + (x - SW.pg[k]) * a), m = Math.hypot(...g) || 1;
  return { v: SW.v.map((x, k) => SW.pv[k] + (x - SW.pv[k]) * a), g: g.map(x => x / m) }; }
function drawHose(pts, len) {
  const curve = new THREE.CatmullRomCurve3(pts, false, 'centripetal');
  if (hose) { scene.remove(hose); hose.geometry.dispose(); }
  hose = new THREE.Mesh(new THREE.TubeGeometry(curve, 72, HOSE_R, 6, false), hoseMat);
  hose.castShadow = true; scene.add(hose);
  hoseMat.map.repeat.set(Math.max(.05, len / 6), 1); hoseMat.map.offset.x = -len / 6;
  return pts[pts.length - 1].clone().sub(pts[pts.length - 2]).normalize();
}
function buildDrogue(st) {
  const g = new THREE.Group(), steel = lam(0xa5aaae), steelD = lam(0x6b7074), dark = lam(0x2b2d30);
  const fab = st.drogue, rimC = st.drogue_rim;
  const z = v => v;   // local +z = backwards along the hose; the coupling at the origin
  const cyl = (r0, r1, len, m, at, seg) => { const c = new THREE.Mesh(new THREE.CylinderGeometry(r1, r0, len, seg || 8), m);
    c.rotation.x = Math.PI / 2; c.position.z = at + len / 2; c.castShadow = true; g.add(c); return c; };
  cyl(.13, .15, .3, steel, z(0)); cyl(.17, .17, .05, steelD, z(.28)); cyl(.1, .1, .08, dark, z(.33), 8);
  for (let i = 0; i < 6; i++) { const t = new THREE.Mesh(new THREE.TorusGeometry(.1, .024, 4, 10), steelD);
    t.position.z = -.08 - i * .085; g.add(t); }                                  // the spring sheath on the hose end
  const N = 24, R0 = .16, R1 = .5, Z0 = .3, Z1 = .95, FAB0 = .5;
  const ribGeo = new THREE.BoxGeometry(.028, .028, 1);
  const pos = [], col = [];
  const c3 = h => new THREE.Color(h);
  for (let i = 0; i < N; i++) {
    const a = i / N * Math.PI * 2, p0 = new THREE.Vector3(Math.cos(a) * R0, Math.sin(a) * R0, Z0),
      p1 = new THREE.Vector3(Math.cos(a) * R1, Math.sin(a) * R1, Z1);
    const r = new THREE.Mesh(ribGeo, steel); r.position.copy(p0).lerp(p1, .5); r.scale.z = p0.distanceTo(p1); r.lookAt(p1); g.add(r);
    const tip = new THREE.Mesh(new THREE.BoxGeometry(.034, .034, .034), steel); tip.position.copy(p1); g.add(tip);
    const a2 = (i + 1) / N * Math.PI * 2, am = (i + .5) / N * Math.PI * 2;
    const at = (aa, t, bulge) => { const rr = R0 + (R1 - R0) * t + bulge; return [Math.cos(aa) * rr, Math.sin(aa) * rr, Z0 + (Z1 - Z0) * t]; };
    const rows = [[FAB0, .015], [.93, .02], [1, 0]];
    for (let k = 0; k + 1 < rows.length; k++) {
      const [ta, ba] = rows[k], [tb2, bb] = rows[k + 1];
      const A = at(a, ta, 0), B = at(a2, ta, 0), C = at(a2, tb2, 0), D = at(a, tb2, 0), M = at(am, (ta + tb2) / 2, ba + bb);
      const cc = c3(k === 1 && rimC ? rimC : fab[i % 2 ? 2 : 1]);
      for (const tri of [[A, B, M], [B, C, M], [C, D, M], [D, A, M]]) for (const v of tri) { pos.push(...v); col.push(cc.r, cc.g, cc.b); }
    }
  }
  const geo = new THREE.BufferGeometry();
  geo.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); geo.setAttribute('color', new THREE.Float32BufferAttribute(col, 3));
  geo.computeVertexNormals();
  const canopy = new THREE.Mesh(geo, new THREE.MeshLambertMaterial({ vertexColors: true, side: THREE.DoubleSide }));
  canopy.castShadow = true; g.add(canopy);
  return g;
}
let drogue = buildDrogue(STYLES.A); scene.add(drogue);

// ---- the receiver: a blocky fighter nose, the probe block on top of its right front corner ----
const receiver = new THREE.Group(); scene.add(receiver);
const rMat = blockMat('#8d969d', '#7a838a'), rDark = blockMat('#6c757c', '#5d656b');
const glass = new THREE.MeshLambertMaterial({ color: 0x3d5468, transparent: true, opacity: .78 });
for (let x = 0; x < 3; x++) for (let y = 0; y < 3; y++) for (let z = 0; z < 8; z++) cube(receiver, y === 0 ? rDark : rMat, x, y, z);
for (let x = 0; x < 3; x++) for (let y = 0; y < 2; y++) cube(receiver, rMat, x === 1 ? x : x, y, -1, 1, 1, 1);
cube(receiver, rMat, 1, 0, -2); cube(receiver, rMat, 1, 1, -2); cube(receiver, rDark, 1, .25, -3, 1, .75, 1);
cube(receiver, glass, .25, 3, 1, 1.5, .7, 2.6);
let probeObj = null;
const PROBE_AT = { x: 2, y: 3, z: 0 }, TIP_LOCAL = new THREE.Vector3(2.5, 3 + 3 / 16, -1);
function setProbe() { if (probeObj) receiver.remove(probeObj);
  probeObj = put(receiver, 'refuel_probe', PROBE_AT.x, PROBE_AT.y, PROBE_AT.z); }

// ---- scale: a 1.8-block figure on the wing root ----
function figure(parent, x, y, z) {
  const f = new THREE.Group(), skin = lam(0xc99a74), shirt = lam(0x3f6f8f), legs = lam(0x34405a), hair = lam(0x4a3524);
  const part = (m, w, h, d, px, py, pz) => { const b = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), m); b.position.set(px, py, pz); b.castShadow = true; f.add(b); };
  part(legs, .5, .75, .25, 0, .375, 0); part(shirt, .5, .75, .25, 0, 1.125, 0); part(shirt, .2, .7, .22, -.35, 1.15, 0);
  part(shirt, .2, .7, .22, .35, 1.15, 0); part(skin, .5, .5, .5, 0, 1.55, 0); part(hair, .52, .12, .52, 0, 1.79, 0);
  f.position.set(x, y, z); parent.add(f); return f;
}
figure(scene, -4.2, WING_Y + 1, 2.5);


// ---- the hangar row: all three looks side by side, stowed, with a short hose let out; probes on stands ----
const HY = 0, hangar = new THREE.Group(); hangar.position.x = 600; scene.add(hangar);   // far off: never in the flight views
const floorTex = canvasTex(32, 32, g => { g.fillStyle = '#8f9091'; g.fillRect(0, 0, 32, 32); g.fillStyle = '#7f8082';
  g.fillRect(0, 0, 32, 1); g.fillRect(0, 0, 1, 32); }, 18, 14);
const floor = new THREE.Mesh(new THREE.BoxGeometry(36, 1, 28), new THREE.MeshLambertMaterial({ map: floorTex }));
floor.position.set(4, HY - .5, 6); floor.receiveShadow = true; hangar.add(floor);
const yellow = lam(0xd9b425), HANGAR = [];
[['A', 'seg', -4], ['B', 'seg', 2], ['C', 'seg', 8], ['A', 'compact', 13]].forEach(([k, kind, x]) => {
  for (const dz of kind === 'compact' ? [3.4] : [.6, 3.4]) { cube(hangar, yellow, x + .15, HY, dz, .12, 1.0, .12);
    cube(hangar, yellow, x + .73, HY, dz, .12, 1.0, .12); cube(hangar, yellow, x + .15, HY + 1, dz, .7, .1, .12); }
  buildPod(hangar, k, x, HY + 1, 0, 'out_a', kind);
  const d = buildDrogue(STYLES[k]); d.position.set(x + .5, HY + 1 + 6 / 16 - .25, 5.6); d.rotation.x = .25; hangar.add(d);
  const hm = new THREE.MeshLambertMaterial({ map: hoseTex(STYLES[k].hose_bands) }); hm.map.repeat.set(1.6 / 6, 1);
  const tube = new THREE.Mesh(new THREE.TubeGeometry(new THREE.LineCurve3(new THREE.Vector3(x + .5, HY + 1 + 6 / 16, 4),
    new THREE.Vector3(x + .5, HY + 1 + 6 / 16 - .25, 5.6)), 4, HOSE_R, 6, false), hm); hangar.add(tube);
  HANGAR.push({ k, kind, at: new THREE.Vector3(600 + x + .5, HY + 2.4, kind === 'compact' ? 3.5 : 1.5) });
});
cube(hangar, blockMat('#7d7d7d', '#6a6a6a'), -2, HY, -1); cube(hangar, blockMat('#a8834f', '#8c6a3c'), -2, HY + 1, -1);
figure(hangar, -1.1, HY, 1.2);
cube(hangar, blockMat('#7f878d', '#6d757b'), 5, HY, 2); put(hangar, 'refuel_probe', 5, HY + 1, 2);
const PROBE_TAG = new THREE.Vector3(600 + 5.5, HY + 1.7, 1.6);

// ---- the demo timeline (PL-018 section 3: deploy ~5 s, closure 0.3-5 m/s, push in >= 1 block, ~2 buckets/s) ----
const PH = [
  { d: 2, l: 'r', t: '收起（红灯：管没放出）' }, { d: 5, l: 'r', t: '放管（红灯：正在放，约 5 秒放满 20 格）' },
  { d: 1.5, l: 'a', t: '放好（琥珀灯：可以对接）' }, { d: 4, l: 'a', t: '受油机靠上来' },
  { d: 1.5, l: 'a', t: '接近：相对速度约 1.3 格/秒' }, { d: 1.2, l: 'a', t: '咔：接住，往前顶 1 格' },
  { d: 5, l: 'g', t: '输油（绿灯：每秒约 2 桶）' }, { d: 2, l: 'a', t: '加满：停止输油（琥珀灯），满 2 秒自动脱开' },
  { d: 2, l: 'r', t: '自动脱开（红灯：2 秒内不能再接），受油机退开' }, { d: 1.5, l: 'a', t: '琥珀灯：可以再接' },
  { d: 4, l: 'r', t: '收管（红灯）' }];
const TOTAL = PH.reduce((s, p) => s + p.d, 0);
const WAIT = EXIT.clone().add(new THREE.Vector3(-1.6, -6.2, 25)), PROBE_FWD = new THREE.Vector3(0, 0, -1);
const ease = u => u * u * (3 - 2 * u), lerpV = (a, b, u) => a.clone().lerp(b, u);
let speed = 60;
// full: the drogue at full length on the live (swinging) hose; axis: its mouth's direction. A forward-pointing probe can
// only meet a mouth within 30 degrees of facing it (card AR-1 3.4) - below that the demo receiver holds back.
function stateAt(t, wall, full, axis) {
  let i = 0, s = 0; while (i < PH.length - 1 && t >= s + PH[i].d) { s += PH[i].d; i++; }
  const u = Math.min(1, (t - s) / PH[i].d), e = ease(u);
  const st = { i, phase: PH[i], lamp: PH[i].l, len: HOSE_LEN, stowed: false, connected: false, fuel: 0, end: full };
  const canDock = PROBE_FWD.angleTo(axis.clone().negate()) <= Math.PI / 6;
  if (!canDock && i >= 3 && i <= 9) {
    st.tip = WAIT; st.lamp = 'a'; st.phase = { t: '琥珀灯：可以对接，但锥套口偏得太多，朝前的受油管对不上' }; return st; }
  const wait = WAIT, pre = full.clone().addScaledVector(axis, 1.6), push = full.clone().addScaledVector(axis, -1.2);
  const wob = new THREE.Vector3(Math.sin(wall * 1.1) * .14, Math.sin(wall * .8) * .1, Math.sin(wall * .6) * .12);
  if (i === 0) { st.len = 0; st.stowed = true; st.tip = wait; }
  else if (i === 1) { st.len = HOSE_LEN * u; st.tip = wait; }
  else if (i === 2) st.tip = wait;
  else if (i === 3) st.tip = lerpV(wait, pre, e);
  else if (i === 4) st.tip = lerpV(pre, full, u);
  else if (i === 5) { st.connected = true; st.tip = lerpV(full, push, e); }
  else if (i === 6) { st.connected = true; st.tip = push.clone().add(wob.clone().multiplyScalar(Math.min(1, u * 4) * Math.min(1, (1 - u) * 4))); st.fuel = 10 * u; }
  else if (i === 7) { st.connected = true; st.tip = push.clone(); st.fuel = 10; }
  else if (i === 8) { st.towards = lerpV(push, full, ease(Math.min(1, u * 3))); st.tip = u < .4 ? push.clone() : lerpV(push, pre, ease((u - .4) / .6)); st.fuel = 10; }
  else if (i === 9) { st.tip = lerpV(pre, wait, e); st.fuel = 10; }
  else { st.len = HOSE_LEN * (1 - u); st.stowed = u >= 1; st.tip = wait; st.fuel = 10; }
  if (st.connected) st.end = st.tip.clone();
  return st;
}

// ---- style picker ----
const box = document.getElementById('styles');
for (const k in STYLES) {
  const s = STYLES[k], b = document.createElement('button');
  b.type = 'button'; b.className = 'style'; b.dataset.k = k;
  const sw = [s.shell[2], s.accent || s.shell[0], s.drogue[2], s.hose_bands[0]];
  b.innerHTML = `<span class="sw">${sw.map(c => `<i style="background:${c}"></i>`).join('')}</span><b>${s.name}</b>` +
    `<span class="ref">参考：${s.ref}</span>${s.chosen ? '<span class="chosen">已选定</span>' : ''}<ul>${s.notes.map(n => `<li>${n}</li>`).join('')}</ul>`;
  b.addEventListener('click', () => setStyle(k)); box.appendChild(b);
}
function setStyle(k) {
  style = k; tailKey = '';
  document.querySelectorAll('.style').forEach(b => b.setAttribute('aria-pressed', b.dataset.k === k ? 'true' : 'false'));
  scene.remove(drogue); drogue = buildDrogue(STYLES[k]); scene.add(drogue);
  hoseMat.map.dispose(); hoseMat.map = hoseTex(STYLES[k].hose_bands); hoseMat.needsUpdate = true;
  setProbe(); setKind(hasCompact(k) ? podKind : 'seg');
}
function setKind(kind) {
  podKind = kind; tailKey = '';
  document.querySelectorAll('[data-kind]').forEach(b => { b.classList.toggle('primary', b.dataset.kind === kind);
    b.disabled = b.dataset.kind === 'compact' && !hasCompact(style); });
}
document.querySelectorAll('[data-kind]').forEach(b => b.addEventListener('click', () => setKind(b.dataset.kind)));
const speedEl = document.getElementById('speed'), speedOut = document.getElementById('v-speed');
function setSpeed(v) { speed = v; speedEl.value = v; speedOut.textContent = v; }
speedEl.addEventListener('input', () => setSpeed(+speedEl.value));
document.querySelectorAll('[data-speed]').forEach(b => b.addEventListener('click', () => setSpeed(+b.dataset.speed)));

// ---- camera ----
let last = { tip: EXIT.clone(), end: EXIT.clone(), full: null };
const VIEWS = {
  all: () => { const c = EXIT.clone().lerp(last.full || last.end, .5), o = cam.aspect < 1 ? [-14.5, 8.5, 35] : [-29, 8.5, 19];   // portrait: from behind
    return [[c.x + o[0], c.y + o[1], c.z + o[2]], c.toArray()]; },
  pilot: () => { const c = last.tip.clone().sub(TIP_LOCAL).add(new THREE.Vector3(1.5, 4.1, 4.5));
    return [c.toArray(), last.end.clone().lerp(EXIT, .3).toArray()]; },
  pod: () => [[1.2, 18.9, 7.6], [6.5, 19.3, 1.8]],
  drogue: () => [last.end.clone().add(new THREE.Vector3(-2.2, .9, 2.6)).toArray(), last.end.toArray()],
  probe: () => { const c = last.tip.clone().sub(TIP_LOCAL); return [c.clone().add(new THREE.Vector3(6, 4.6, -3.4)).toArray(), c.clone().add(new THREE.Vector3(2.3, 3.1, -.2)).toArray()]; },
  hangar: () => [[600 - 14, HY + 10, 21], [600 + 4, HY + 1, 3]],
};
let viewName = 'all';
function setView(name) { viewName = name; const [p, t] = VIEWS[name](); cam.position.set(...p); orbit.target.set(...t); orbit.update();
  document.querySelectorAll('[data-view]').forEach(b => b.classList.toggle('primary', b.dataset.view === name)); }
document.querySelectorAll('[data-view]').forEach(b => b.addEventListener('click', () => setView(b.dataset.view)));

// ---- tags ----
const tagBox = document.getElementById('tags'), TAGS = [];
function tag(text, at, views, shown) { const d = document.createElement('div'); d.className = 'tag'; d.textContent = text; tagBox.appendChild(d);
  TAGS.push({ d, at, views, shown: shown || (() => true) }); return d; }
tag('吊舱', () => new THREE.Vector3(POD.x + .5, POD.y - .3, POD.z + 1.5), ['all']);
tag('锥套', () => last.end.clone().add(new THREE.Vector3(0, .7, .5)), ['all'], () => drogue.visible);
tag('受油管', () => last.tip.clone().add(new THREE.Vector3(0, .5, .6)), ['all']);
for (const h of HANGAR) tag(STYLES[h.k].name + (h.kind === 'compact' ? ' · 单方块' : '') + (STYLES[h.k].chosen ? '（已选）' : ''), () => h.at, ['hangar']);
tag('受油管（通用）', () => PROBE_TAG, ['hangar']);

// ---- play / scrub ----
const reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
let playing = !reduce, t = 0;
const playBtn = document.getElementById('play'), scrub = document.getElementById('scrub');
function setPlay(on) { playing = on; playBtn.textContent = on ? '暂停演示' : '播放演示'; playBtn.classList.toggle('primary', on); }
setPlay(playing);
playBtn.addEventListener('click', () => setPlay(!playing));
scrub.addEventListener('input', () => { setPlay(false); t = scrub.value / 1000 * TOTAL; });
window.demo = { seek: s => { setPlay(false); t = s; }, setStyle, setView, setKind, setSpeed, TOTAL, swing: SW,
  look: (p, q) => { cam.position.set(...p); orbit.target.set(...q); orbit.update(); } };

const phaseEl = document.getElementById('phase'), dot = document.getElementById('dot');
const lenEl = document.getElementById('r-len'), fuelEl = document.getElementById('r-fuel');
setStyle('A'); setKind('seg');
function size() { const w = view.clientWidth, h = view.clientHeight; renderer.setSize(w, h, false);
  renderer.domElement.style.width = w + 'px'; renderer.domElement.style.height = h + 'px'; cam.aspect = w / h; cam.updateProjectionMatrix(); }
size(); setView('all'); window.addEventListener('resize', size);
if (window.ResizeObserver) new ResizeObserver(size).observe(view);
const tmp = new THREE.Vector3();
let prev = performance.now(), wall = 0;
function frame(now) {
  const dt = Math.min(.1, (now - prev) / 1000); prev = now; wall += dt;
  if (playing) { t = (t + dt) % TOTAL; scrub.value = Math.round(t / TOTAL * 1000); }
  swingAdvance(dt, [0, 0, -speed], [0, -1, 0]);     // flying -z, level: v = (0, 0, -speed), g = down
  const sw = swingNow(), fullPts = shapeFree(EXIT, sw.v, sw.g, HOSE_LEN);
  const full = fullPts[HS.N], axis = full.clone().sub(fullPts[HS.N - 1]).normalize();
  const s = stateAt(t, wall, full, axis);
  setPod(s.stowed, s.lamp);
  const show = !s.stowed && s.len > .02;
  hose && (hose.visible = show); drogue.visible = show;
  if (show) {
    const pts = s.connected ? shapeAttached(EXIT, s.tip, sw.v, sw.g, HOSE_LEN)
      : s.towards ? shapeAttached(EXIT, s.towards, sw.v, sw.g, HOSE_LEN) : shapeFree(EXIT, sw.v, sw.g, s.len);
    if (!s.connected) s.end = pts[HS.N];
    else s.len = EXIT.distanceTo(s.tip) + .4;
    const tan = drawHose(pts, s.len);
    drogue.position.copy(s.end); drogue.lookAt(s.end.clone().add(tan));
  }
  receiver.position.copy(s.tip).sub(TIP_LOCAL);
  last = { tip: s.tip, end: s.end, full };
  if (viewName === 'pilot' || viewName === 'drogue' || viewName === 'probe') { const [p, q] = VIEWS[viewName]();
    const dp = new THREE.Vector3(...q).sub(orbit.target); cam.position.add(dp); orbit.target.add(dp); }
  if (phaseEl.textContent !== s.phase.t) phaseEl.textContent = s.phase.t;
  dot.dataset.l = s.lamp; lenEl.textContent = s.len.toFixed(1); fuelEl.textContent = s.fuel.toFixed(1);
  orbit.update(); renderer.render(scene, cam);
  const w = view.clientWidth, h = view.clientHeight;
  for (const g of TAGS) { tmp.copy(g.at()).project(cam);
    const on = g.views.includes(viewName) && g.shown() && tmp.z < 1 && Math.abs(tmp.x) < 1.02 && Math.abs(tmp.y) < 1.02;
    g.d.style.display = on ? '' : 'none';
    if (on) g.d.style.transform = `translate(${(tmp.x + 1) / 2 * w}px, ${(1 - tmp.y) / 2 * h}px) translate(-50%, -130%)`; }
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
})();
</script>'''


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--three", help="directory with three.min.js + OrbitControls.js: inline them and write a full document")
    a = ap.parse_args()
    models = {}
    for k in STYLES:
        models.update(pod_models(k))
    models.update(probe_models())
    texs = textures()
    bad = check(models, texs)
    if bad:
        print("\n".join(bad[:40]))
        sys.exit(1)
    tex = {ref: uri(im) for ref, im in texs.items()}
    lib = CDN
    if a.three:
        d = Path(a.three)
        lib = "<script>" + (d / "three.min.js").read_text(encoding="utf-8") + "</script>\n<script>" + \
              (d / "OrbitControls.js").read_text(encoding="utf-8") + "</script>"
    styles = {k: {f: v for f, v in s.items()} for k, s in STYLES.items()}
    html = (PAGE.replace("__LIB__", lib).replace("__MODELJSON__", json.dumps(models)).replace("__TEXJSON__", json.dumps(tex))
            .replace("__STYLEJSON__", json.dumps(styles, ensure_ascii=False)))
    if a.three:
        html = ('<!doctype html><html lang="zh"><head><meta charset="utf-8"><meta name="viewport" '
                'content="width=device-width, initial-scale=1, viewport-fit=cover"><style>body{margin:0}</style></head><body>'
                + html + "</body></html>")
    Path(a.out).write_text(html, encoding="utf-8")
    print(f"models {len(models)}, textures {len(texs)}, checks clean; written {a.out} {len(html) // 1024} KiB")


if __name__ == "__main__":
    main()
