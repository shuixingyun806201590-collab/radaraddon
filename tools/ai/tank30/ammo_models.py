"""Rebuild the four inventory rounds, or verify their checked-in geometry with --check."""
import argparse
from itertools import product
import json
from math import cos, radians, sin, sqrt
from pathlib import Path
from struct import pack
import zlib

ROOT = Path(__file__).resolve().parents[3] / "src/main/resources/assets/radaraddon"
FINISH = ROOT / "textures/item/shell_finish.png"
# The longest uninterrupted case panel spans 21 texels.
TILE = 32
DIM = TILE * 4
BRASS, LIP, COPPER, SEAL, CASE, GREEN, DRAB, BLACK, STEEL, SILVER, ROD, PAINT, GOLD, LENS, BROWN, SHADE = range(16)
# Body, worn lip, narrow recess. Each atlas cell has a plain strip on its left.
COLORS = (
    (0xC89B4B, 0xDFB86E, 0x8E6A2E), (0xDFB86E, 0xEBC886, 0xC89B4B),
    (0xB56846, 0xD79163, 0x8B462E), (0x22242A, 0x34373D, 0x181A1E),
    (0x646654, 0x7A7D6B, 0x4D5143), (0x58634B, 0x6D7A5E, 0x3F4836),
    (0x666C3D, 0x858850, 0x474E30), (0x303137, 0x45474D, 0x202126),
    (0xA8B1BC, 0xC5CDD6, 0x7A828C), (0xC5CDD6, 0xDBE2E9, 0xA8B1BC),
    (0x494B44, 0x696C64, 0x30332E), (0xA5AC9C, 0xBBC2B6, 0x808878),
    (0xE7BD3C, 0xFFDA62, 0xBE9026), (0x1B2030, 0x62708E, 0x111522),
    (0x89703D, 0xA8894E, 0x65512D), (0x3F4836, 0x58634B, 0x30392B))
AXES = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1),
        "up": (0, 2), "down": (0, 2)}
KINDS = ("apfsds", "heatfs", "hefrag", "atgm")


def palette():
    """Use one-pixel channels on selected facets only. Keep the caps clean."""
    raw = bytearray()
    for y in range(DIM):
        raw.append(0)
        for x in range(DIM):
            mat = y // TILE * 4 + x // TILE
            u, v = x % TILE, y % TILE
            tone = 0
            if u == 16:
                tone = 2
            elif u == 24 and (mat != LENS or v in (15, 16)):
                tone = 1
            raw.extend(COLORS[mat][tone].to_bytes(3, "big"))

    def chunk(tag, data):
        return pack(">I", len(data)) + tag + data + pack(">I", zlib.crc32(tag + data))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", pack(">IIBBBBB", DIM, DIM, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def transform(rotation, scale, offset=(0, 0, 0)):
    return dict(rotation=rotation, scale=[scale] * 3, translation=offset)



LENGTH = 45
BASE = 8 - LENGTH / 2


def model(kind):
    elements = []

    def box(y, top, w, depth, mat, angle=0, x=0, z=0, sides=AXES, detail=None):
        center = (8 + x, BASE + (y + top) / 2, 8 + z)
        half = (w / 2, (top - y) / 2, depth / 2)
        lo, hi = [[round(c + s * h, 5) for c, h in zip(center, half)] for s in (-1, 1)]
        faces = {}
        for side in sides:
            i, j = AXES[side]
            du, dv = hi[i] - lo[i], hi[j] - lo[j]
            u = mat % 4 * TILE + 7
            if side in (detail or ()):
                u += 9.5 if detail[side] == "groove" else 18.0 - du / 2
            v = mat // 4 * TILE + 16
            uv = [round(a * 16 / DIM, 7) for a in (u - du/2, v - dv/2, u + du/2, v + dv/2)]
            faces[side] = dict(uv=uv, texture="#finish")
        element = {"from": lo, "to": hi, "faces": faces}
        if angle:
            element["rotation"] = dict(origin=[8, 8, 8], axis="y", angle=angle)
        elements.append(element)

    def stack(layers):
        # Four intersecting strips tile a complete octagon. Omit inward faces,
        # tuck exposed caps in by a hair to avoid fighting in their overlap.
        y = 0
        previous = 0
        for n, (top, r, mat, *style) in enumerate(layers):
            following = layers[n+1][1] if n+1 < len(layers) else 0
            d, h = 2*r, 2*r*(sqrt(2) - 1)
            for i, angle in enumerate((0, 0, 45, 45)):
                sides = ["east", "west"] if i%2 == 0 else ["north", "south"]
                detail = {}
                if style == ["seam"] and i < 2:
                    detail = {s: "groove" for s in sides}
                if style == ["edge"] and i == 2:
                    detail = {"east": "lip", "west": "lip"}
                if style == ["glint"] and i == 1:
                    detail = {"north": "lip", "south": "lip"}
                if previous < r:
                    sides.append("down")
                if following < r:
                    sides.append("up")
                w, depth = (d, h) if i%2 == 0 else (h, d)
                box(y + (.003*i if previous < r else 0), top - (.003*i if following < r else 0),
                    w, depth, mat, angle, sides=sides, detail=detail)
            previous, y = r, top
        assert y == LENGTH

    def fins(y, heights, mat):
        for top, reach in heights:
            for sign in (-1, 1):
                outer = sign * (2.81 + reach) / 2
                box(y, top, reach - 2.81, .34, mat, x=outer)
                box(y, top, .34, reach - 2.81, mat, z=outer)
            y = top

    # End height, radius, finish, optional edge. The primer, rim and
    # extractor recess are shared by all three cased rounds.
    rim = [(.13, .72, COPPER), (.31, 2.78, BRASS), (.85, 3, LIP),
           (1.13, 2.76, BROWN), (3.35, 2.91, BRASS, "edge"), (3.72, 2.91, BROWN)]
    if kind == "apfsds":
        stack(rim + [
            (19.82, 2.91, CASE, "edge"), (20.93, 2.77, CASE), (21.98, 2.62, CASE),
            (22.42, 2.60, SEAL), (22.76, 2.63, STEEL), (23.40, 2.61, BLACK),
            (24.00, 2.64, SILVER, "seam"), (24.45, 2.32, STEEL, "seam"),
            (24.92, 2.03, STEEL, "seam"), (29.44, 1.84, STEEL, "seam"),
            (29.94, 2.03, STEEL, "seam"), (30.38, 2.32, STEEL, "seam"),
            (31.50, 2.64, SILVER, "seam"), (31.61, 2.18, ROD),
            (40.87, .78, ROD), (41.94, .78, SEAL), (42.82, .63, SEAL),
            (43.65, .46, SEAL), (44.42, .28, SEAL), (45, .13, SEAL)])
    elif kind == "heatfs":
        stack(rim + [
            (23.55, 2.91, CASE, "edge"), (24.76, 2.82, CASE), (26.10, 2.72, CASE),
            (26.39, 2.72, SEAL), (32.91, 2.72, BLACK, "edge"), (33.20, 2.72, SEAL),
            (34.42, 2.72, GOLD), (36.55, 2.72, BLACK), (38.05, 2.49, BLACK),
            (38.88, 2.23, BLACK), (39.57, 2.05, DRAB), (40.25, 1.86, DRAB),
            (40.92, 1.63, DRAB), (41.46, 1.37, DRAB), (41.89, .91, ROD),
            (44.58, .37, STEEL), (45, .40, SILVER)])
    elif kind == "hefrag":
        stack(rim + [
            (20.54, 2.91, BROWN, "edge"), (23.53, 2.91, BRASS, "edge"),
            (25.70, 2.74, BRASS), (26.10, 2.74, BROWN), (26.61, 2.74, DRAB),
            (26.97, 2.79, SHADE), (28.30, 2.88, COPPER, "edge"), (28.69, 2.79, SHADE),
            (32.86, 2.77, DRAB, "edge"), (34.16, 2.77, GOLD), (36.20, 2.77, DRAB),
            (38.14, 2.53, DRAB), (39.81, 2.27, DRAB), (41.30, 1.92, DRAB),
            (42.03, 1.59, STEEL), (42.77, 1.43, STEEL), (43.25, 1.20, SILVER),
            (44.17, .93, STEEL), (45, .52, SILVER)])
    else:
        stack([(0.27, 1.52, SEAL), (1.48, 2.41, BLACK), (2.23, 2.24, SEAL),
               (2.60, 2.52, ROD), (3.16, 2.56, SEAL), (9.17, 2.94, PAINT, "edge"),
               (9.61, 2.94, SHADE), (10.53, 2.94, PAINT), (10.91, 2.98, BLACK),
               (19.20, 2.98, GREEN, "edge"), (19.62, 2.98, BLACK),
               (22.11, 2.98, PAINT), (22.46, 2.98, SHADE), (30.27, 2.98, PAINT, "edge"),
               (30.73, 2.98, BLACK), (34.10, 2.98, GREEN), (34.40, 2.98, SHADE),
               (34.99, 2.98, GOLD), (38.95, 2.98, GREEN, "edge"), (39.40, 3, STEEL),
               (39.83, 2.95, SEAL), (41.35, 2.95, LENS), (42.65, 2.83, LENS, "glint"),
               (43.48, 2.56, LENS), (44.14, 2.16, LENS), (44.61, 1.65, LENS),
               (44.91, 1.16, LENS), (45, .68, LENS)])
        fins(3.47, [(6.04, 4.20), (6.56, 3.92), (7.06, 3.62), (7.61, 3.29)], PAINT)
        fins(27.14, [(27.88, 4.02), (28.31, 3.69), (28.75, 3.39)], PAINT)
    display = dict(gui=transform([9, 20, -45], 1), fixed=transform([-4, 204, 0], 1),
                   ground=transform([0, 0, -90], .32, [0, -.25, 0]))
    for side in ("righthand", "lefthand"):
        display["firstperson_" + side] = transform([-18, 16, 14], .37, [-1.65, 4.3, -3.65])
        display["thirdperson_" + side] = transform([66, 0, -7], .38, [0, 1, 2])
    obj = dict(ambientocclusion=False, gui_light="side", display=display,
               textures=dict(finish="radaraddon:item/shell_finish", particle="#finish"), elements=elements)
    for mode, target in (("gui", 13.6), ("fixed", 14.45)):
        xy = bounds(obj, mode)[:2]
        scale = round(target / max(b-a for a, b in xy), 5)
        # Bring the deepest rim or fin just in front of the backing plane.
        depth = (8 - bounds(obj, mode)[2][1]) * scale - .25 if mode == "fixed" else 0
        shift = [round((8 - (a+b)/2) * scale, 5) for a, b in xy] + [round(depth, 5)]
        display[mode] = transform(display[mode]["rotation"], scale, shift)
    return obj


def bounds(obj, mode):
    """Project all model corners about the item centre in display order."""
    trs = obj["display"][mode]
    projected = []
    for element in obj["elements"]:
        for point in product(*zip(element["from"], element["to"])):
            p = list(point)
            if "rotation" in element:
                rot = element["rotation"]
                assert rot["axis"] == "y" and abs(rot["angle"]) == 45
                cx, _, cz = rot["origin"]
                x, z = (p[0] - cx) / sqrt(2), (p[2] - cz) / sqrt(2)
                sign = rot["angle"] / 45
                p[0], p[2] = cx + x + sign * z, cz + z - sign * x
            p = [(v - 8) * s for v, s in zip(p, trs["scale"])]
            for i in (2, 1, 0):
                a = radians(trs["rotation"][i])
                j, k = (i + 1) % 3, (i + 2) % 3
                p[j], p[k] = p[j] * cos(a) - p[k] * sin(a), p[j] * sin(a) + p[k] * cos(a)
            projected.append([v + t + 8 for v, t in zip(p, trs["translation"])])
    return [(min(axis), max(axis)) for axis in zip(*projected)]


def audit_profile(kind, obj):
    # Inspect the serialized cross sections, including the four diagonal faces.
    parts = obj["elements"]
    base = min(e["from"][1] for e in parts)
    length = max(e["to"][1] for e in parts) - base
    core = [e for e in parts if e["from"][0] < 8 < e["to"][0] and e["from"][2] < 8 < e["to"][2]]
    diameter = max(e["to"][0] - e["from"][0] for e in core)
    assert abs(length / diameter - 7.5) < .01
    layers = []
    for group in range(0, len(core), 4):
        pieces = core[group:group+4]
        assert len(pieces) == 4
        radius = pieces[0]["to"][0] - 8
        for i, e in enumerate(pieces):
            assert e.get("rotation", {}).get("angle", 0) == (45 if i >= 2 else 0)
            assert set(e["faces"]) - {"up", "down"} == ({"north", "south"} if i%2 else {"east", "west"})
            assert abs(e["to"][2*(i%2)] - 8 - radius) < .00001
            assert abs(e["to"][2-2*(i%2)] - 8 - radius*(sqrt(2)-1)) < .00001
        lo, hi = pieces[0]["from"][1] - base, pieces[0]["to"][1] - base
        assert abs(lo - (layers[-1][1] if layers else 0)) < .00001
        u, v = pieces[0]["faces"]["east"]["uv"][:2]
        layers.append((lo, hi, radius, int(v//4)*4 + int(u//4)))

    def layer_at(y):
        return next(row for row in layers if row[0] <= y < row[1])

    if kind == "apfsds":
        assert abs(layer_at(23.5)[0]/length - .52) < .0001
        assert abs(layer_at(31.4)[1]/length - .70) < .0001
        assert layer_at(23.5)[2] == layer_at(31.4)[2] > layer_at(27)[2]
        assert all(m in (STEEL, SILVER) for lo, hi, r, m in layers if 23.4 < hi < 31.6)
        assert layer_at(36)[2] < .8 and layers[-1][3] == SEAL
    elif kind in ("heatfs", "hefrag"):
        assert abs(layer_at(26)[1]/length - .58) < .0001 and len(parts) == len(core)
        assert min(row[2] for row in layers if row[0] >= 3.72 and row[0] < 36) >= 2.71
        nose = [r for lo, hi, r, _ in layers if lo >= 35 and hi < 44.9]
        assert len(nose) >= 6 and all(a >= b for a,b in zip(nose, nose[1:]))
        if kind == "heatfs":
            assert layer_at(30)[3] == BLACK and layer_at(34)[3] == GOLD
            assert layer_at(43)[3] == STEEL and layer_at(43)[2] < .45
        else:
            assert [layer_at(y)[3] for y in [10, 24, 28, 32, 34, 44]] == [BROWN, BRASS, COPPER, DRAB, GOLD, STEEL]
    else:
        assert layers[-1][3] == LENS and max(COLORS[LENS][0].to_bytes(3, 'big')) <= 48
        for y in (5, 27.5):
            fins = [e for e in parts if e not in core and e["from"][1] < y+base < e["to"][1]]
            assert len(fins) == 4 and all(any(e["from"][axis] < 5 for e in fins) and
                                         any(e["to"][axis] > 11 for e in fins) for axis in (0, 2))
    for hand in ("righthand", "lefthand"):
        fps = obj["display"]["firstperson_" + hand]
        assert fps["rotation"][0] < -10 and 15 <= length*fps["scale"][1] <= 18
        assert 15 <= length*obj["display"]["thirdperson_" + hand]["scale"][1] <= 18
    assert abs(max(b-a for a,b in bounds(obj, "gui")[:2]) / 16 - .85) < .001
    assert abs(bounds(obj, "fixed")[2][1] - 7.75) < .001


def audit(kind, obj):
    audit_profile(kind, obj)
    densities = []
    for i, element in enumerate(obj["elements"]):
        spans = [b - a for a, b in zip(element["from"], element["to"])]
        assert all(0 < v <= TILE - 2 for v in spans)
        assert all(-16 <= v <= 32 for key in ("from", "to") for v in element[key])
        assert set(element["faces"]) <= set(AXES)
        for face, data in element["faces"].items():
            uv = data["uv"]
            assert data["texture"] == "#finish" and all(0 <= v <= 16 for v in uv)
            axes = (0, 1) if face in ("north", "south") else (0, 2) if face in ("up", "down") else (2, 1)
            for index, axis in enumerate(axes):
                lo, hi = uv[index] * DIM / 16, uv[index + 2] * DIM / 16
                assert int(lo // TILE) == int(hi // TILE)
                density = (hi - lo) / (spans[axis] / 16)
                assert abs(density - 16) < .001, (kind, i, face, density)
                densities.append(density)
    assert obj["display"]["gui"]["rotation"][2] == -45
    for mode in ("gui", "fixed"):
        assert all(.2 <= lo < hi <= 15.8 for lo, hi in bounds(obj, mode)[:2]), (kind, mode, bounds(obj, mode))
    gui = tuple(round(v, 2) for side in bounds(obj, "gui")[:2] for v in side)
    print(f"{kind:6s} elements={len(obj['elements'])} faces={len(densities)//2} "
          f"L/D=7.50 density={min(densities):.4f}..{max(densities):.4f} gui_xy={gui}")
    return len(densities) // 2


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify without writing")
    args = parser.parse_args()
    outputs = {FINISH: palette(), FINISH.with_suffix(".png.mcmeta"): b'{"texture":{"blur":false,"clamp":true}}\n'}
    paths = {}
    for kind in KINDS:
        obj = model(kind)
        path = ROOT / "models/item" / ("tank_ammo_" + kind + ".json")
        paths[kind] = path
        lines = [json.dumps(e, separators=(",", ":")) for e in obj.pop("elements")]
        outputs[path] = (json.dumps(obj, indent=2)[:-2] + ',\n  "elements": [\n    ' +
                         ',\n    '.join(lines) + '\n  ]\n}\n').encode()
    for path, data in outputs.items():
        if not args.check:
            path.write_bytes(data)
        actual = path.read_bytes()
        if path != FINISH:
            actual = actual.replace(b"\r\n", b"\n")
        assert actual == data, f"Out of date: {path}"
    total = sum(audit(k, json.loads(p.read_bytes())) for k, p in paths.items())
    print(f"OK: {total} faces, {2*total} spans, nearest")


if __name__ == "__main__":
    main()
