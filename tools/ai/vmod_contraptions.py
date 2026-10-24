#!/usr/bin/env python3
"""Pull the moving parts (ControlCraft flap contraptions) out of a VMod ship schematic for a TAOV AI blueprint.

User 10-25: the FV-80's moving control surfaces were lost in its TAOV blueprint (TAOV saves blocks, not entities; an assembled
flap is an entity). This reads the .vschem (VModShipSchematicV2: a short "vschem/<class>" header, then gzip NBT), finds every
`vscontrolcraft:flap_contraption`, and writes them for AiContraptions to put back on spawned hulls:

  data/radaraddon/ai_contraptions/<namespace>-<name>.nbt   {entities: [{x,y,z (doubles, TAOV blueprint frame), entity: <tag>}]}

Frames: VMod grid -> TAOV blueprint is the translation that lines up most blocks of the same name (FV-80: 0,+2,-5). VMod entity
positions sit in their own frame; the translation that puts every flap's controller (entity block + ControllerRelative) on a
compact_flap of the grid is the entity -> grid step (FV-80: 1,0,1). A contraption entity sits at its anchor + 0.5.

Usage: python tools/ai/vmod_contraptions.py SHIP.vschem default-NAME.nbt [OUT.nbt]
"""
from __future__ import annotations

import math
import struct
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import jar_ai_blueprint as j  # noqa: E402
import rotate_ai_blueprint as r  # noqa: E402

ENTITY = "vscontrolcraft:flap_contraption"
CONTROLLER = "vscontrolcraft:compact_flap"


def read_vschem(data: bytes):
    # "\x06vschem" + "/net.spaceeye.vmod.schematic.VModShipSchematicV2" + gzip NBT
    if not data[1:7] == b"vschem":
        raise SystemExit("not a VMod schematic")
    start = data.find(b"\x1f\x8b", 7)
    if start < 0:
        raise SystemExit("VMod schematic without its NBT")
    return j.read_nbt(data[start:])[1]


def dbl(v):
    return struct.unpack(">d", v)[0] if isinstance(v, bytes) else float(v)


def grid_blocks(vs):
    pal = vs["blockPalette"][1][1]
    out = {}
    for ship in vs["gridData"][1].values():
        for g in ship[1][1]:
            out[(g["x"][1], g["y"][1], g["z"][1])] = pal[g["pid"][1]]["Name"][1]
    return out


def taov_blocks(root):
    c = root["schematicsContent"][1]
    pal = c["offset_palette"][1]
    out = {}
    for e in c["block_data"][1].values():
        if e[0] != 10:
            continue
        b = e[1]
        out[r.unpack(b["pos"][1])] = pal[str(b["paletteId"][1])][1]["Name"][1]
    return out


def best_shift(src: dict, dst: dict):
    votes = Counter()
    by_name = {}
    for p, n in dst.items():
        by_name.setdefault(n, []).append(p)
    for p, n in src.items():
        for q in by_name.get(n, ())[:64]:
            votes[(q[0] - p[0], q[1] - p[1], q[2] - p[2])] += 1
    return votes.most_common(1)[0][0]


def entities(vs):
    out = []
    for ship in vs["entityData"][1].values():
        for e in ship[1][1]:
            ent = e["entity"][1]
            if ent["id"][1] == ENTITY:
                out.append(((dbl(e["posx"][1]), dbl(e["posy"][1]), dbl(e["posz"][1])), ent))
    return out


def extract(vs, root):
    grid = grid_blocks(vs)
    to_taov = best_shift(grid, taov_blocks(root))
    flaps = {p for p, n in grid.items() if n == CONTROLLER}
    ents = entities(vs)
    shift = None
    for pos, ent in ents:
        cr = ent["ControllerRelative"][1]
        ctrl = (math.floor(pos[0]) + cr["X"][1], math.floor(pos[1]) + cr["Y"][1], math.floor(pos[2]) + cr["Z"][1])
        s = {(f[0] - ctrl[0], f[1] - ctrl[1], f[2] - ctrl[2]) for f in flaps}
        shift = s if shift is None else shift & s
    if ents and len(shift or ()) != 1:
        raise SystemExit(f"cannot place the flap entities on their controllers (candidates {shift})")
    t = next(iter(shift)) if ents else (0, 0, 0)
    rows = []
    for pos, ent in ents:
        x, y, z = (pos[0] + t[0] + to_taov[0], pos[1] + t[1] + to_taov[1], pos[2] + t[2] + to_taov[2])
        rows.append({"x": (6, struct.pack(">d", x)), "y": (6, struct.pack(">d", y)), "z": (6, struct.pack(">d", z)), "entity": (10, ent)})
    return to_taov, t, rows


def main(argv=None) -> int:
    a = sys.argv[1:] if argv is None else argv
    if len(a) < 2:
        print(__doc__)
        return 2
    vs = read_vschem(Path(a[0]).read_bytes())
    _, root = j.read_nbt(Path(a[1]).read_bytes())
    ns, name = root["schematicsKey"][1]["namespace"][1], root["schematicsKey"][1]["name"][1]
    to_taov, t, rows = extract(vs, root)
    out = Path(a[2]) if len(a) > 2 else Path(__file__).resolve().parents[2] / f"src/main/resources/data/radaraddon/ai_contraptions/{ns}-{name}.nbt"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(j.write_nbt("", {"entities": (9, (10, rows))}))
    print(f"{len(rows)} flap contraptions -> {out} (vmod grid -> TAOV {to_taov}, entity -> grid {t})")
    for row in rows:
        print("  at", tuple(round(dbl(row[k][1]), 2) for k in "xyz"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
