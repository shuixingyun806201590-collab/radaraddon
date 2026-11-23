#!/usr/bin/env python3
"""PA-5 item 2 (user 11-23 "伞兵一直说没门要么就是一直跳不出去"): make the IL-76 transport blueprint jumpable.

Found with check_pa5_transport_door.py on the jar blueprint: the cargo floor is copycat top slabs / upside-down stairs,
which HullSnapshot records as partial collision ('H'), and ShipCells.floor only stands on full blocks, so the cabin had
no standable cell; and the hull was closed (no opening at all). ShipEntries found nothing -> door_no_door.
Edits (idempotent):
  1. cabin floor y=1, x -2..2, z -45..1: partial blocks -> light grey flat riveted locometal (full block, same top height);
  2. left side door at z -41/-40: sill (-3,1,z) full block, doorway (-3,2..3,z) and (-4,2..3,z) cleared (lintel kept);
  3. a two-cell static line branch at (-1,6,-41..-40) beside the main line, so the sill is within the 4.5-block line.
"""
from __future__ import annotations

import pathlib, sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent)); sys.path.insert(0, str(HERE))
import jar_ai_blueprint as jab  # noqa: E402
import check_pa4_blueprint as c4  # noqa: E402

DEFAULT = HERE.parents[2] / "src/main/resources/data/radaraddon/ai_schematics/default-para-transport.nbt"
FLOOR = "railways:light_gray_flat_riveted_locometal"
DOOR_Z = (-41, -40)
BRANCH = [(-1, 6, -41), (-1, 6, -40)]


def pack(x: int, y: int, z: int) -> int:
    v = ((x & ((1 << 26) - 1)) << 38) | ((z & ((1 << 26) - 1)) << 12) | (y & ((1 << 12) - 1))
    return v - (1 << 64) if v >= 1 << 63 else v


def main() -> int:
    path = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
    name, root = jab.read_nbt(path.read_bytes())
    c = root["schematicsContent"][1]
    bd, pal, be = c["block_data"][1], c["offset_palette"][1], c["saved_be_tags"][1]
    floor_id = next(int(k) for k, v in pal.items() if v[0] == 10 and v[1]["Name"][1] == FLOOR)
    cells = {}
    for k, (t, v) in bd.items():
        if t != 10:
            continue
        assert pack(*c4.unpack(v["pos"][1])) == v["pos"][1]
        cells[c4.unpack(v["pos"][1])] = v
    nm = lambda v: pal[str(v["paletteId"][1])][1]["Name"][1]
    cable = next(v for v in cells.values() if nm(v) == "radaraddon:static_line_cable")
    changed = 0

    def full(pos):
        nonlocal changed
        v = cells.get(pos)
        if v is None:
            cells[pos] = {"pos": (4, pack(*pos)), "paletteId": (3, floor_id), "extraDataId": (3, -1)}
            changed += 1
        elif nm(v) != FLOOR and any(s in nm(v) for s in ("slab", "stairs", "layer", "slice", "byte", "slope", "prism")):
            v["paletteId"] = (3, floor_id); v["extraDataId"] = (3, -1); changed += 1

    for x in range(-2, 3):
        for z in range(-45, 2):
            if (x, 1, z) in cells:
                full((x, 1, z))
    for z in DOOR_Z:
        full((-3, 1, z))
        for pos in ((-3, 2, z), (-3, 3, z), (-4, 2, z), (-4, 3, z)):
            if cells.pop(pos, None) is not None:
                changed += 1
    nxt = max(int(k.split("_")[1]) for k in be if k.startswith("element_")) + 1
    for pos in BRANCH:
        if pos in cells:
            continue
        be["element_%d" % nxt] = (10, {"id": (8, "radaraddon:static_line_cable"), "x": (3, pos[0]), "y": (3, pos[1]), "z": (3, pos[2]), "ForgeCaps": (10, {})})
        cells[pos] = {"pos": (4, pack(*pos)), "paletteId": (3, cable["paletteId"][1]), "extraDataId": (3, nxt)}
        nxt += 1; changed += 1
    # keep the original order (the first cable stays first), new cells last
    order = [c4.unpack(v["pos"][1]) for k, (t, v) in bd.items() if t == 10]
    seq = [p for p in order if p in cells] + [p for p in cells if p not in set(order)]
    new = {str(i): (10, cells[p]) for i, p in enumerate(seq)}
    new["size"] = (3, len(seq))
    c["block_data"] = (10, new)
    path.write_bytes(jab.write_nbt(name, root))
    print(f"{path.name}: {changed} cells changed, {len(seq)} blocks")
    return 0


if __name__ == "__main__":
    sys.exit(main())
