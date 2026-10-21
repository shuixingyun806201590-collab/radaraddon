"""Rocket pod fixes (10-21).

Bugs: the light pod model has 14 tubes but the code counted 15 and, when empty, swapped the block to the
generic pylon (model became a rack, drop became a rack, HUD kind 31 -> 2 so rapid fire could jump to a
missile/bomb pylon, empty missile racks got converted into rocket pods by the auto-reloader); every
inserted rocket restarted the 10 s arming (hopper top-up kept a medium pod from ever firing); right-click
reload also ran on the client (ghost blocks/items); the medium pod always looked full.
Source + resource contracts (needs a running game for the real thing).
Run: python tools/ai/test_rocketpod_fixes.py
"""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
A = ROOT / "src/main/resources/assets/radaraddon"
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


ops = rd("bread/cannon/RocketpodOps.java")
blocks = rd("bread/init/MianbaosModernwarfareModBlocks.java")
light = rd("bread/block/RocketpodBlock.java")
medium = rd("bread/block/MediumrocketpodBlock.java")
mbe = rd("bread/block/entity/MediumrocketpodBlockEntity.java")
mwr = rd("bread/cannon/MountableWeaponRack.java")
ml = rd("munition/MunitionLoad.java")

# 1. 14 rounds, rocketpod_14 = empty pod
check("LIGHT_FULL = 14;" in ops, "light pod holds 14 (model has 14 tubes)")
ammo = {m.group(1) or "": int(m.group(2)) for m in re.finditer(r'register\("rocketpod(_\d+)?", \(\) -> new RocketpodBlock\((\d+)\)\)', blocks)}
check(ammo.get("") == 14 and ammo.get("_14") == 0 and all(ammo.get(f"_{i}") == 14 - i for i in range(1, 15)), f"rocketpod_N holds 14-N ({ammo})")
check("Math.max(0, ammo)" in light, "block can represent 0 rounds")
models = A / "models/custom"
holes = []
for i in range(1, 15):
    m = json.loads((models / f"huo_jian_chao_{i}.json").read_text(encoding="utf-8"))
    holes.append(sum(1 for e in m["elements"] if [round(e["to"][k] - e["from"][k], 2) for k in range(3)] == [0.8, 0.8, 1.0]))
check(holes == list(range(1, 15)), "model huo_jian_chao_N shows N spent tubes, so _14 is the empty pod")

# 2. never becomes the generic rack
lb = ops.split("static Block lightBlock")[1].split("public static void consumeMedium")[0]
check('"rack"' not in lb and "RACK" not in lb, "empty -> empty pod, never the generic rack")
nl = ops.split("public static BlockState nextLight")[1].split("public static BlockState prevLight")[0]
check("RACK" not in nl and "return current;" in nl, "nextLight never falls back to the rack")
check("public static boolean isLight(Block block)" in ops and "return isLight(block) || isMedium(block);" in ops, "empty pod is still a rocket pod")
cl = ops.split("public static LaserPodRackScan.Slot classify")[1].split("public static boolean fire")[0]
check("new LaserPodRackScan.Slot(pos, light > 0, light, KIND_LIGHT)" in cl, "empty pod keeps kind 31 (HUD rapid fire stays on rockets)")
check("RocketpodOps.isLight(b)" in mwr, "rack fire bookkeeping uses isLight")
check(ml.count("RocketpodOps.isLight(") >= 2 and "if (light > 0) return light;" not in ml, "physicalAmmo reports 0 for an empty pod, not falling through")

# 3. reload
nlo = ops.split("public static BlockState nextLoaded")[1]
check("RACK" not in nlo, "auto-reloader no longer converts empty racks into rocket pods")
rl = ops.split("public static boolean reload(")[1].split("private static boolean reloadMedium")[0]
check("bareRack && !heldRocketAmmo(player)" in rl and 'lightBlock("radaraddon", 1)' in rl, "player can still convert a bare rack (1 round)")
check("ROCKETPOD_14" not in rl, "bare rack no longer becomes the (now empty) rocketpod_14")
oi = ml.split("public static void onInserted")[1].split("public static void onAaInserted")[0]
check("RocketpodOps.isRocketKind(slot.kind()) && slot.count() > 1) return;" in oi and oi.index("slot.count() > 1") < oi.index("beginArm(data, now, RACK_ARM_TICKS)"),
      "topping up does not restart the arming timer")
for name, src in (("light", light), ("medium", medium)):
    use = src.split("public InteractionResult use(")[1]
    check(use.index("if (world.isClientSide)") < use.index("RocketpodOps.reload("), f"{name}: reload is server-only")

# 4. medium pod model follows ammo
check('BooleanProperty.create("loaded")' in medium and "builder.add(FACING, LOADED);" in medium, "medium pod has a loaded state")
sync = ops.split("public static void syncMediumModel")[1].split("public static")[0]
check("lv.getBlockState(pos)" in sync and "instanceof MediumrocketpodBlock" in sync, "sync reads the live block (safe during onRemove)")
check("lv.getBlockEntity(pos) != be" in sync, "contraption BEs are left alone")
check(ops.count("syncMediumModel(be);") >= 4 and mbe.count("RocketpodOps.syncMediumModel(this);") == 3, "every ammo change syncs the model")
bs = json.loads((A / "blockstates/mediumrocketpod.json").read_text(encoding="utf-8"))["variants"]
check(len(bs) == 8 and all(f"facing={f},loaded={l}" in bs for f in ("north", "east", "south", "west") for l in ("true", "false")), "blockstate has all facing x loaded variants")
check(bs["facing=east,loaded=false"]["model"] == "radaraddon:block/mediumrocketpod_empty" and bs["facing=east,loaded=false"].get("y") == 90, "empty variant rotates like the full one")
full = json.loads((models / "zhong_xing_huo_jian_chao_2.json").read_text(encoding="utf-8"))
empty = json.loads((models / "zhong_xing_huo_jian_chao_2_empty.json").read_text(encoding="utf-8"))
check(len(full["elements"]) - len(empty["elements"]) == 36, "empty medium model drops exactly the 36 rocket noses")
check((A / "models/block/mediumrocketpod_empty.json").exists(), "block model for the empty medium pod")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} rocketpod_fixes {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
