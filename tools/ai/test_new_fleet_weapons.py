"""Kh-35U / Kh-32 / Vikhr + APU-6 wired from the 10-21 art branches (art/kh35u, art/kh32, art/vikhr).

Free-mesh OBJ art -> sam_models/<id>.json via tools/ai/import_obj_mesh.py, drawn by SamModels in the flight frame
(nose -Y, dorsal +Z). Source contracts + resource/mesh checks; no running game here.
Run: python tools/ai/test_new_fleet_weapons.py
"""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
R = ROOT / "src/main/resources"
A = R / "assets/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


rounds = rd("fleet/FleetRound.java")
kinds = rd("fleet/FleetLauncherKind.java")
reg = rd("fleet/FleetRegistry.java")
ent = rd("fleet/FleetCruisemissileEntity.java")
launch = rd("fleet/FleetLaunch.java")
models = rd("fleet/client/FleetModels.java")
scan = rd("LaserPodRackScan.java")

NEW = {"KH35U": ("kh35u", "kh35u_rack", 1), "KH32": ("kh32", "kh32_rack", 1), "VIKHR": ("vikhr", "vikhr_apu6", 6)}

# 1. registry chain
for enum, (rid, rack, cells) in NEW.items():
    check(f'{enum}("{rid}",' in rounds, f"{enum} round")
    check(f'case {enum}->' in rounds.split("public double span()")[1].split("public double halfLength()")[0], f"{enum} span")
    check(f'case {enum}->' in rounds.split("public double halfLength()")[1].split("public byte rackKind()")[0], f"{enum} halfLength")
    check(f'FleetRound.{enum},{cells},0)' in kinds and f'("{rack}",' in kinds, f"{rack} launcher, {cells} cells")
    check(f'{enum}=cruise("{rid}_missile")' in reg, f"{enum} entity")
    check(f"getType()==FleetRegistry.{enum}.get())return FleetRound.{enum};" in ent, f"{enum} entity -> round")
    check(f"case {enum}->FleetRegistry.{enum}.get().create(l);" in launch, f"{enum} spawn")
    check(f"FleetRegistry.{enum}.get(),FleetMissileRenderer::new" in rd("fleet/client/FleetClient.java"), f"{enum} renderer")
check("round.meshModel()||" in kinds.split("public boolean standardRack()")[1][:120], "all three load onto the ordinary rack")

# 2. numbers (relative to the existing anti-ship set)
def stats(enum):
    m = re.search(enum + r'\("[a-z0-9_]+",\s*([\d.]+),\s*([\d.]+),\s*(\d+),\s*(\d+),\s*(\d+),\s*(\d+)\)', rounds)
    return [float(x) for x in m.groups()]
harpoon, oniks, kh35, kh32, vikhr = stats("HARPOON"), stats("ONIKS"), stats("KH35U"), stats("KH32"), stats("VIKHR")
check(abs(kh35[0] - harpoon[0]) < .5 and kh35[5] < harpoon[5], "Kh-35U: Harpoon-class speed, smaller warhead (145 vs 221 kg)")
check(kh32[0] > oniks[0] and kh32[5] > oniks[5] and kh32[4] > oniks[4], "Kh-32: faster, heavier and longer-ranged than Oniks")
check(vikhr[4] < 3000 and vikhr[5] <= 6, "Vikhr: short range, small blast")
check("this==VIKHR?47" in rounds and "this==VIKHR?9" in rounds, "Vikhr: own rack kind 47, agile turn")
check("FleetRound.of(source)==com.yourname.radaraddon.fleet.FleetRound.VIKHR" in rd("destruction/WarheadPenetration.java"), "Vikhr gets the HEAT armour jet floor")
check("round()==FleetRound.VIKHR){NavalWarhead.explode" in ent, "Vikhr: shaped warhead path, not the big anti-ship bomb")

# 3. kind 47 = laser ATGM everywhere the HUD / EO look
check("KIND_VIKHR = 47;" in scan, "kind constant")
for fn in ("isAgmKind", "isOpticalSeekerKind", "isLaserSeekerKind"):
    body = scan.split(f"public static boolean {fn}(byte kind)")[1].split("}")[0]
    check("KIND_VIKHR" in body, f"{fn} includes Vikhr")
check('case 47 -> "VKHR";' in rd("network/AirbornePylonSnap.java"), "HUD tag")
check("FleetRound.VIKHR).get();" in rd("client/hmd/StoresVisuals.java"), "HUD store icon")
check("33, 47 -> PG_STRIKE" in rd("guidance/SeekerArchetype.java"), "seeker archetype")
check(int(re.search(r'PROTOCOL_VERSION = "(\d+)"', rd("network/RadarAddonNetwork.java")).group(1)) >= 364, "main protocol bumped (new kind byte; FCR-W1 365)")
check('VERSION="8"' in rd("eo/net/EoNetwork.java") and 'VERSION="16"' in rd("fleet/FleetNetwork.java"), "EO + fleet protocols bumped")

# 4. rendering
check("if(r.meshModel()){SamModels.raw(r.id,-1,null,p,b,light,overlay);return;}" in models, "flight: mesh drawn centred in the flight frame")
mr = models.split("private static void meshRack")[1].split("private static void authoredLauncher")[0]
check("YP.rotationDegrees(180)" in mr and "XP.rotationDegrees(-90)" in mr and "apu6?-.5:FleetMountPose.center(k.round)" in mr, "rack: contract transform")
check("apu6?mask:-1,null" in mr, "APU-6 hides fired missiles and their covers")
check("r.meshModel()?SamModels.texture(r.id)" in rd("fleet/client/FleetMissileRenderer.java"), "entity texture for mesh rounds")
mount = rd("fleet/FleetMountPose.java")
for enum, cy in (("KH35U", .3215), ("KH32", .2375)):
    r = float(re.search(enum + r" -> ([\d.]+)", mount).group(1))
    check(abs(.5625 - r - .025 - cy) < 1e-3, f"{enum} hangs at the contract centre {cy}")
geo = rd("fleet/Apu6Geometry.java")
check("{{-.36, .42}, {.36, .42}, {-.54, .02}, {-.18, .02}, {.18, .02}, {.54, .02}}" in geo, "APU-6 muzzles = contract tube centres")
check("if(k==FleetLauncherKind.VIKHR_APU6)return Apu6Geometry.muzzle(cell);" in rd("fleet/FleetLaunchGeometry.java"), "per-tube launch point")

for mid, half, span in (("kh35u", 1.95, .91), ("kh32", 3.6, 2.06), ("vikhr", 1.3, .43), ("vikhr_apu6", None, None)):
    path = A / f"sam_models/{mid}.json"
    check(path.exists() and (A / f"textures/sam/{mid}.png").exists(), f"{mid}: mesh + texture")
    if not path.exists():
        continue
    data = json.loads(path.read_text(encoding="utf-8"))
    pts = [q[k:k + 3] for n in data["nodes"] for q in n["q"] for k in range(0, 32, 8)]
    check(all(len(q) == 32 for n in data["nodes"] for q in n["q"]), f"{mid}: 32-float quads")
    if half:
        ys = [p[1] for p in pts]
        check(abs(max(ys) - half) < .02 and abs(min(ys) + half) < .02, f"{mid}: centred, half length {half}")
        xs = [p[0] for p in pts]
        check(abs((max(xs) - min(xs)) - span) < .05, f"{mid}: span {span}")
        check(sum(p[2] for p in pts) / len(pts) > -0.2, f"{mid}: dorsal side +Z")
    else:
        names = [n["name"] for n in data["nodes"]]
        check(names[0] == "housing" and all(f"missile_{i}" in names for i in range(1, 7)), "APU-6: housing + six missile nodes")
        check(all(f"cover_{s}_{i}" in names for s in ("front", "rear") for i in range(1, 7)), "APU-6: twelve covers")
        cells = {n["name"]: n["cell"] for n in data["nodes"]}
        check(all(cells[f"missile_{i}"] == i - 1 and cells[f"cover_front_{i}"] == i - 1 for i in range(1, 7)), "APU-6: cells 0..5")
        check(max(p[2] for p in pts) < 1.1, "APU-6: original rack faces dropped (drawn by the real rack block)")

# 5. resources
for enum, (rid, rack, cells) in NEW.items():
    for rel in (f"blockstates/{rack}.json", f"models/block/{rack}.json", f"models/item/{rack}.json", f"models/item/{rid}.json"):
        check((A / rel).exists(), rel)
    loot = json.loads((R / f"data/radaraddon/loot_tables/blocks/{rack}.json").read_text(encoding="utf-8"))
    counts = sorted(p["entries"][0]["functions"][0]["count"] for p in loot["pools"][1:])
    check(counts == list(range(1, cells + 1)), f"{rack}: loot returns every loaded round")
    check((R / f"data/radaraddon/recipes/{rid}.json").exists(), f"{rid} recipe")
    for lang in ("zh_cn", "en_us"):
        d = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
        for key in (f"item.radaraddon.{rid}", f"entity.radaraddon.{rid}_missile", f"block.radaraddon.{rack}", f"fleet.radaraddon.{rid}_help"):
            check(key in d, f"{lang}: {key}")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} new_fleet_weapons {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
