"""Crane phase 2: hook grabs / releases glued cargo (docs/ai/tasks/2026-10-21-cranes.md).
Source / resource contracts + numeric check of the heading kept through pick-up, slewing and release (no game here).
Run: python tools/ai/test_crane_cargo.py
"""
from pathlib import Path
import json
import math
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
A = ROOT / "src/main/resources/assets/radaraddon"
D = ROOT / "src/main/resources/data/radaraddon"
CARGO = (J / "ordnance/OrdinanceTelCargoOps.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
CTRL = (J / "ordnance/OrdinanceTelNestControl.java").read_text(encoding="utf-8")
GUN = (J / "ordnance/OrdinanceTelGunner.java").read_text(encoding="utf-8")
CLI = (J / "client/TelGunnerClient.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def method(src, head, end="\n    }\n"):
    return src.split(head)[1].split(end)[0]


# 1. hook block + resources
mod = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
check('"crane_hook", com.yourname.radaraddon.crane.CraneHookBlock::new' in mod and "CRANE_HOOK_ITEM" in mod, "hook registered")
check(len(json.loads((A / "blockstates/crane_hook.json").read_text())["variants"]) == 4, "hook four facings")
check(json.loads((D / "loot_tables/blocks/crane_hook.json").read_text())["pools"][0]["entries"][0]["name"] == "radaraddon:crane_hook", "hook drops itself")
check("registerBehaviour(RadarAddonMod.CRANE_HOOK.get()" in OPS, "right click on a hook inside a structure is handled")
keys = ["picked", "released", "no_hook", "nothing", "too_big", "too_deep", "tilted", "blocked", "protected", "ship"]
used = {k for k in keys if f'"{k}"' in CARGO}
check(used == set(keys), f"every refusal has a message key ({sorted(set(keys) - used)})")
for lang in ("zh_cn", "en_us"):
    d = json.loads((A / f"lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(f"message.radaraddon.crane_hook.{k}" in d for k in keys) and "block.radaraddon.crane_hook" in d, f"{lang} strings")

# 2. pick-up rules
pu = method(CARGO, "static void pickUp(AbstractContraptionEntity node, BlockPos hook, ServerPlayer p) {")
check("levelOf(node) + 1 > OrdinanceTelNestOps.MAX_LEVELS" in pu, "cargo needs a free level (five max)")
check("up.y < LEVEL_COS" in pu, "hook must hang level")
check("new OrdinanceTelNestContraption(Direction.DOWN)" in pu and "load.assemble(world, hookWorld)" in pu, "Create's own attach / glue rules pick what moves")
check("MAX_CARGO_BLOCKS" in pu and "e.component" in pu, "size cap; Create's assembly refusals shown")
check("new BlockEvent.BreakEvent(world, w, world.getBlockState(w), p)" in pu and "w.equals(tel.getBlockPos())" in pu,
      "every grabbed block is a player break (claims, campaign); never the crane's own base")
check(pu.index("BreakEvent") < pu.index("removeBlocksFromWorld"), "checks happen before anything leaves the world")
check("OrdinanceTelNestControl.cargo(" in pu and "-yaw" in pu and "setRotationAxis(Direction.Axis.Y)" in pu, "cargo turned to cancel the crane's yaw (keeps its heading)")
check("peelHost" not in CARGO, "cargo is never split into further levels")
ad = OPS.split("static void adoptCargo(")[1].split("\n\t}\n")[0]
check("TEL.put(cargo, ctrl);" in ad and "bindNest(host.getContraption(), cargo," in ad and "Direction.DOWN" in ad, "cargo hangs on the block below the hook as a tree level")

# 3. release rules
rl = method(CARGO, "static void release(ControlledContraptionEntity cargo, ServerPlayer p) {")
check("cargo.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO), 1.0F)" in rl, "released where it hangs now (crane not snapped)")
check("OrdinanceTelNestOps.snap90(" in rl and "Direction.Axis.Y" in rl, "turned to the nearest quarter")
check(rl.index("landing(") < rl.index("dropLevel("), "landing checked before anything is placed")
la = method(CARGO, "static String landing(Level world, List<BlockPos> cells, ServerPlayer p) {")
check("canBeReplaced()" in la and "isOutsideBuildHeight" in la and "EntityPlaceEvent" in la and "VsPhysics.worldBounds(ship)" in la,
      "free cells only, in the world, off VS ships (phase 3), player may place")
dl = OPS.split("static void dropLevel(")[1].split("\n\t}\n")[0]
check("FLATTENING.add(n);" in dl and "park(n, r, anchor);" in dl and "FLATTENING.remove(n);" in dl, "drop reuses park, outer flatten skipped")

# 4. controller + control paths
check("NBT_CARGO" in CTRL and "this.yawAxis = travel == null && !cargo && yawAxis;" in CTRL and 't.putFloat("TelMin", a);' in CTRL and 't.putFloat("TelMax", a);' in CTRL,
      "cargo controller pinned at its angle, persisted, never a yaw servo")
check("ctrl.cargo() ||" in OPS.split("private static List<ControlledContraptionEntity> aimNodes(")[1][:700], "aim never turns the cargo")
check("HOOK = 4" in GUN and "OrdinanceTelCargoOps.toggle(root, p);" in GUN and "crane(root)" in GUN.split("if (action == HOOK) {")[1][:300], "operator attack grabs / releases on a crane")
check("attack && !attackWasDown" in CLI and "OrdinanceTelGunner.HOOK" in CLI, "one grab / release per press")


# 5. numeric: heading through pick-up, slewing, release
def rot_y(deg, v):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return (v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c)


def snap90(d):
    return round(d / 90) * 90


rnd = random.Random(9)
ok_keep = ok_snap = True
for _ in range(500):
    pick = rnd.uniform(-180, 180)          # crane yaw when grabbing
    cargo_angle = -pick                    # OrdinanceTelNestControl.cargo(-yaw)
    p = (rnd.randint(-3, 3), rnd.randint(0, 3), rnd.randint(-3, 3))
    # right after pick-up the cargo shows no turn at all
    shown = rot_y(pick, rot_y(cargo_angle, p))
    ok_keep &= all(abs(a - b) < 1e-9 for a, b in zip(shown, p))
    # after slewing by s the visible heading is s; release turns it by snap90(s)
    slew = rnd.uniform(-180, 180)
    total = (pick + slew) + cargo_angle
    ok_snap &= snap90(total) == snap90(slew)
check(ok_keep, "grabbed cargo keeps its world heading at pick-up")
check(ok_snap, "released cargo is turned by the slew since pick-up, to the nearest quarter")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} crane_cargo {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
