#!/usr/bin/env python3
"""Rotate a TAOV AI blueprint (.nbt) 90 degrees clockwise about Y, keeping every block and block entity consistent.

User 10-24: the ch53 was built along X (nose +X) while TAOV and every other bundled aircraft fly along Z (nose +Z, ai_flight/ai_air/
ai_weapon and the propulsion jets facing south, ai_manager/ai_schematic facing north); its two jets also faced north, sideways to the
fuselage, and it flew sideways. Rotating it clockwise puts the nose on +Z; `--face NAME=DIR` then sets a block's facing after the turn.

What turns (checked on the ch53 against its own left/right mirror symmetry, see the task card):
  - block positions (relative to the blueprint centre) (x, z) -> (-z, x); block entity x/z and KineticPos follow;
  - horizontal `facing` north->east->south->west, `axis` x<->z;
  - copycat half layers / slabs on axis z become axis x and their positive/negative (bottom/top) sides swap, with the multistate
    block entity's material_data keys swapped to match (+Z turns into -X); on axis x they keep their sides (+X turns into +Z);
  - stairs `shape`, door `hinge`, vertical `half`, stacked half layers' layers: unchanged (rotation keeps handedness and up/down).

Usage: python tools/ai/rotate_ai_blueprint.py IN.nbt OUT.nbt [--face vscontrolcraft:jet=south ...]
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import jar_ai_blueprint as j  # noqa: E402

CW = {"north": "east", "east": "south", "south": "west", "west": "north"}


def sx(v: int, bits: int) -> int:
    v &= (1 << bits) - 1
    return v - (1 << bits) if v >= 1 << (bits - 1) else v


def unpack(l: int) -> tuple[int, int, int]:
    return sx(l >> 38, 26), sx(l, 12), sx(l >> 12, 26)


def pack(x: int, y: int, z: int) -> int:
    v = ((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)
    return v - (1 << 64) if v >= 1 << 63 else v


def turn(x: int, z: int) -> tuple[int, int]:
    return -z, x


def props(state: dict) -> dict:
    return state["Properties"][1] if "Properties" in state else {}


def rotate_state(state: dict) -> bool:
    """Rotates one palette state in place. True when its positive/negative (bottom/top) sides swapped."""
    p = props(state)
    swapped = False
    if "facing" in p and p["facing"][1] in CW:
        p["facing"] = (8, CW[p["facing"][1]])
    if "axis" in p and p["axis"][1] in ("x", "z"):
        was = p["axis"][1]
        p["axis"] = (8, "z" if was == "x" else "x")
        if was == "z":
            if "positive_layers" in p and "negative_layers" in p:
                p["positive_layers"], p["negative_layers"] = p["negative_layers"], p["positive_layers"]
                swapped = True
            if "type" in p and p["type"][1] in ("top", "bottom"):
                p["type"] = (8, "bottom" if p["type"][1] == "top" else "top")
                swapped = True
    return swapped


def rotate(root: dict, faces: dict[str, str]) -> dict:
    c = root["schematicsContent"][1]
    center = unpack(c["oldChunkCenter"][1]["value"][1])
    pal = c["offset_palette"][1]
    swapped = set()
    for pid, entry in pal.items():
        if entry[0] != 10:
            continue
        state = entry[1]
        if rotate_state(state):
            swapped.add(int(pid))
        name = state["Name"][1]
        if name in faces:
            p = props(state)
            if "facing" not in p:
                raise SystemExit(f"{name} has no facing to set")
            p["facing"] = (8, faces[name])
    bes = c["saved_be_tags"][1]
    for entry in c["block_data"][1].values():
        if entry[0] != 10:
            continue
        b = entry[1]
        x, y, z = unpack(b["pos"][1])
        nx, nz = turn(x, z)
        b["pos"] = (4, pack(nx, y, nz))
        be = bes.get("element_%d" % b["extraDataId"][1])
        if be is None or be[0] != 10:
            continue
        t = be[1]
        t["x"] = (3, center[0] + nx)
        t["z"] = (3, center[2] + nz)
        if t["y"][1] != center[1] + y:
            raise SystemExit("block entity y does not match its block")
        if "KineticPos" in t:
            t["KineticPos"] = (4, pack(t["x"][1], t["y"][1], t["z"][1]))
        if b["paletteId"][1] in swapped and "material_data" in t:
            md = t["material_data"][1]
            for a, bb in (("positive_layers", "negative_layers"), ("bottom", "top")):
                if a in md or bb in md:
                    va, vb = md.pop(a, None), md.pop(bb, None)
                    if vb is not None:
                        md[a] = vb
                    if va is not None:
                        md[bb] = va
    return root


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("src")
    ap.add_argument("out")
    ap.add_argument("--face", action="append", default=[], help="NAME=DIR: set this block's facing after the turn")
    a = ap.parse_args(argv)
    faces = dict(f.split("=", 1) for f in a.face)
    name, root = j.read_nbt(Path(a.src).read_bytes())
    j.schematic_key(root)
    rotate(root, faces)
    Path(a.out).write_bytes(j.write_nbt(name, root))
    print(f"rotated {a.src} -> {a.out}" + (f" (facing set: {faces})" if faces else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
