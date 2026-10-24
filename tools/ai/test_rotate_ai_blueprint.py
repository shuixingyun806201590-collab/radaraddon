#!/usr/bin/env python3
"""rotate_ai_blueprint: four quarter-turns are the identity, and the bundled ch53-2 (the ch53 turned) follows the aircraft convention
(nose +Z: ai_flight/ai_air/ai_weapon and the propulsion jets facing south, ai_manager/ai_schematic north; user 10-24 "侧着飞")."""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/ai"))
import jar_ai_blueprint as j  # noqa: E402
import rotate_ai_blueprint as r  # noqa: E402

fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    fails += 0 if ok else 1


src = ROOT / "src/main/resources/data/radaraddon/ai_schematics/default-ch53-2.nbt"
name, root = j.read_nbt(src.read_bytes())
base = j.write_nbt(name, root)
for _ in range(4):
    r.rotate(root, {})
check(j.write_nbt(name, root) == base, "four quarter-turns give the same blueprint back")

name, root = j.read_nbt(src.read_bytes())
c = root["schematicsContent"][1]
pal = {int(k): v[1] for k, v in c["offset_palette"][1].items() if v[0] == 10}
facing, zs, xs = {}, [], []
for v in c["block_data"][1].values():
    if v[0] != 10:
        continue
    x, y, z = r.unpack(v[1]["pos"][1])
    xs.append(x)
    zs.append(z)
    st = pal[v[1]["paletteId"][1]]
    p = r.props(st)
    if "facing" in p:
        facing.setdefault(st["Name"][1], set()).add(p["facing"][1])
check(max(zs) - min(zs) > 2 * (max(xs) - min(xs)), "ch53 fuselage lies along Z")
check(all(facing.get(n) == {"south"} for n in ("taov_core:ai_flight", "taov_core:ai_air", "taov_core:ai_weapon", "vscontrolcraft:jet")),
      "ch53 ai_flight/ai_air/ai_weapon and jets face the nose (south)")
check(facing.get("taov_core:ai_manager") == {"north"} and facing.get("taov_core:ai_schematic") == {"north"}, "ch53 ai_manager/ai_schematic face north like every other aircraft")
print(("PASS" if fails == 0 else "FAIL") + " rotate_ai_blueprint")
raise SystemExit(1 if fails else 0)
