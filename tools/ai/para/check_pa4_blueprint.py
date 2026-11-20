#!/usr/bin/env python3
"""PA-4 A0: the jar blueprint default-para-transport has the transport fittings from the card.

Reads a TAOV AI schematic with jar_ai_blueprint.read_nbt. The raw IL-76 structure is not that
format, so the same script fails on it (the demonstration in the card).

Cabin length is the centerline run that has a floor five blocks under the static-line cable
and two blocks of headroom. The cable has to cover that run, short by at most two.
"""
from __future__ import annotations

import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import jar_ai_blueprint as jab  # noqa: E402


def sx(v, bits):
    v &= (1 << bits) - 1
    return v - (1 << bits) if v >= 1 << (bits - 1) else v


def unpack(p):
    return sx(p >> 38, 26), sx(p, 12), sx(p >> 12, 26)


def load(path: Path):
    name, root = jab.read_nbt(path.read_bytes())
    jab.schematic_key(root)
    c = root["schematicsContent"][1]
    pal = c["offset_palette"][1]
    be = c["saved_be_tags"][1]
    cells = []
    for key, (t, v) in c["block_data"][1].items():
        if t != 10:
            continue
        st = pal[str(v["paletteId"][1])][1]
        props = {k: pv[1] for k, pv in st.get("Properties", (10, {}))[1].items()}
        x, y, z = unpack(v["pos"][1])
        extra = v["extraDataId"][1]
        tag = be.get("element_%d" % extra)
        cells.append((st["Name"][1], props, x, y, z, tag[1] if tag else None))
    return root, cells


def cabin_len(cells):
    cables = [c for c in cells if c[0] == "radaraddon:static_line_cable"]
    if not cables:
        return 0, set()
    cx, cy = cables[0][2], cables[0][3]
    occ = {(c[2], c[3], c[4]) for c in cells}
    zs = []
    for z in range(min(c[4] for c in cells), max(c[4] for c in cells) + 1):
        if (cx, cy - 5, z) in occ and (cx, cy - 4, z) not in occ and (cx, cy - 3, z) not in occ:
            zs.append(z)
    if not zs or zs != list(range(zs[0], zs[-1] + 1)):
        return len(zs), set(zs)
    return len(zs), set(zs)


def check(path: Path) -> list[str]:
    root, cells = load(path)
    ns, name = jab.schematic_key(root)
    bad = []
    if (ns, name) != ("default", "para-transport"):
        bad.append(f"key {ns}:{name}")
    names = Counter(c[0] for c in cells)
    want = {
        "radaraddon:troop_seat": 12,
        "create:black_seat": 2,
        "radaraddon:jump_light": 1,
        "taov_core:ai_manager": 1,
        "taov_core:ai_flight": 1,
        "taov_core:ai_air": 1,
        "taov_core:ai_weapon": 1,
        "taov_core:ai_schematic": 1,
        "taov_core:schematic_anchor": 1,
        "vscontrolcraft:jet_rudder": 2,
    }
    for block, n in want.items():
        if names[block] != n:
            bad.append(f"{block} {names[block]} != {n}")
    faces = Counter((c[0], c[1].get("facing"), c[1].get("axis")) for c in cells)
    if faces[("vscontrolcraft:jet", "south", None)] != 8 or faces[("vscontrolcraft:jet", "up", None)] != 4:
        bad.append(f"jets { {k: v for k, v in faces.items() if k[0].endswith(':jet')} }")
    if faces[("taov_core:ai_manager", "north", None)] != 1:
        bad.append("ai_manager facing")
    for block in ("taov_core:ai_flight", "taov_core:ai_air", "taov_core:ai_weapon"):
        if faces[(block, "south", None)] != 1:
            bad.append(block + " facing")
    if faces[("taov_core:ai_schematic", "north", None)] != 1:
        bad.append("ai_schematic facing")
    if faces[("vscontrolcraft:jet_rudder", "north", None)] != 2:
        bad.append("jet_rudder facing")
    east = sum(1 for c in cells if c[0] == "radaraddon:troop_seat" and c[1].get("facing") == "east")
    west = sum(1 for c in cells if c[0] == "radaraddon:troop_seat" and c[1].get("facing") == "west")
    if east != 6 or west != 6:
        bad.append(f"troop seat facing east {east} west {west}")
    schem = next(c for c in cells if c[0] == "taov_core:ai_schematic")
    tag = schem[5] or {}
    if tag.get("id", (8, ""))[1] != "vscontrolcraft:ai_schematic":
        bad.append("ai_schematic block entity id " + repr(tag.get("id")))
    saved = tag.get("saveloads", (10, {}))[1]
    inner = saved.get("name", (10, {}))[1].get("value", (8, ""))[1] if saved else ""
    if inner != "para-transport":
        bad.append("ai_schematic name " + repr(inner))
    length, cabin_z = cabin_len(cells)
    cable_z = {c[4] for c in cells if c[0] == "radaraddon:static_line_cable"}
    if names["radaraddon:static_line_cable"] < length - 2:
        bad.append(f"cable {names['radaraddon:static_line_cable']} < cabin {length} - 2")
    if not cable_z or not cabin_z or not cable_z <= cabin_z or len(cabin_z - cable_z) > 2:
        bad.append(f"cable does not run the cabin (cabin {len(cabin_z)} cable {len(cable_z)})")
    if bad:
        raise SystemExit("FAIL " + path.name + "\n  " + "\n  ".join(bad))
    print(f"PASS {path.name} key {ns}:{name} blocks {len(cells)} cable {len(cable_z)} cabin {length}")
    return bad


def main(argv=None) -> int:
    args = list(sys.argv[1:] if argv is None else argv)
    if not args:
        args = [str(Path(__file__).resolve().parents[3] / "src/main/resources/data/radaraddon/ai_schematics/default-para-transport.nbt")]
    for a in args:
        try:
            check(Path(a))
        except jab.ToolError as e:
            print(f"FAIL {Path(a).name}: {e}")
            return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
