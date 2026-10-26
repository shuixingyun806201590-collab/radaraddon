"""Pod-fired fleet rounds burst 3e7 blocks away; structure racks turn RGM-84 into a bread cruise missile (user 10-21).

Server log: "[LaserPod] fire ... kind=5 lock=4 gps=true" then "[fleet-burst] KH32 ... DETONATE at=-7970974,11523964,
-27876473" (also HARPOON, KH35U); a radar-fired Harpoon burst on ship 4 at 3568,86,-3434. GPS rounds carry no
target_ship, so the raw hit reaches burst(); an entity hit's location is the struck entity's origin, which for an
entity carried by the target ship was pushed through that ship's transform.
Source contracts + the logged numbers. Run: python tools/ai/test_pod_gps_frame.py
"""
from pathlib import Path
import math
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
ENT = (J / "fleet/FleetCruisemissileEntity.java").read_text(encoding="utf-8")
SPIKE = (J / "fleet/SpikeTvguidedEntity.java").read_text(encoding="utf-8")
DIAG = (J / "fleet/FleetBurstDiag.java").read_text(encoding="utf-8")
POD = (J / "block/entity/LaserTargetingPodBlockEntity.java").read_text(encoding="utf-8")
SCAN = (J / "LaserPodRackScan.java").read_text(encoding="utf-8")
CRA = (J / "bread/cannon/ContraptionRackAccess.java").read_text(encoding="utf-8")
RML = (J / "bread/cannon/RackMunitionLaunch.java").read_text(encoding="utf-8")
FLB = (J / "fleet/FleetLauncherBlockEntity.java").read_text(encoding="utf-8")
SWAP = (J / "contraption/ContraptionBlockEntitySwap.java").read_text(encoding="utf-8")
MIX = (J / "mixin/create/MixinContraptionBlockChangeBe.java").read_text(encoding="utf-8")
CFG = (J.parents[3] / "resources/mixins.radaraddon.json").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# burst point
hit = ENT.split("public void onHitEntity(EntityHitResult h){")[1].split("\n")[0]
check("Vec3 at=com.yourname.radaraddon.flight.MunitionKinematics.worldPos(this)" in hit and "burst(at);stopDud(at);" in hit
      and "burst(h.getLocation())" not in hit, "entity hit bursts at the round")
check("FleetBurstDiag.nearRound(this,com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level(),hit))" in ENT
      and "FleetBurstDiag.nearRound(this," in SPIKE, "every burst point checked against the round")
near = DIAG.split("public static Vec3 nearRound(Entity e,Vec3 p){")[1].split("\n    }\n")[0]
check("e.getDeltaMovement().length()*2+16" in near and '"hit_point_far"' in near and "return self;" in near, "far point -> own position, logged")


def near_round(p, self, speed):
    gate = speed * 2 + 16
    return p if math.dist(p, self) <= gate else self


logged = (-7970974.4, 11523964.5, -27876473.8)
round_at = (3560.0, 90.0, -3430.0)
check(near_round(logged, round_at, 8.0) == round_at, "the logged KH-32 point is rejected, burst at the round")
check(near_round((3568.4, 86.2, -3434.5), round_at, 8.0) == (3568.4, 86.2, -3434.5), "a real hull hit stays")

# pod list
check(POD.count("cachedRacks.removeIf(r -> LaserPodRackScan.isFleetRadarRound(sl, r.pos()));") == 2, "both rack lists filtered")
fr = SCAN.split("public static boolean isFleetRadarRound(")[1].split("\n    }\n")[0]
# FCR-W1: fleet rounds report their own kind; isFleetRadarKind == "base kind 5" (tools/ai/test_fcr_weapon_split.py)
check("FleetRackKinds.isFleetRadarKind(f.kind.round.rackKind())" in fr and "ContraptionRackAccess.stateAt(sl, p)" in fr, "kind-5 fleet rounds, world and structure racks")

# structure racks
ins = CRA.split("ace.setBlock(local, new StructureBlockInfo(local, next, nbt));")[1][:400]
check("ContraptionBlockEntitySwap.sync(ace.getContraption(), ace.level(), local, next, nbt)" in ins, "load swaps the block entity")
fire = CRA.split("private static boolean fireHitNow(ServerLevel sl, ContraptionRackHit hit) {")[1].split("LaserPodRackScan.Slot slot")[0]
check("ContraptionBlockEntitySwap.sync(hit.contraption(), sl, hit.local()" in fire and "return false;" in fire
      and "fleet.request(hit.ace(), hit.local(), hit.original())" in fire, "fire rebuilds a stale BE; a fleet rack never falls through")
check("if (state.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {\n\t\t\treturn false;" in RML, "bread spawn refuses fleet racks")
check("ContraptionBlockEntitySwap.sync(ace.getContraption(),ace.level(),local,empty,null)" in FLB, "emptied rack goes back to a bread BE")
check("current.getType().isValid(state)" in SWAP and "BlockEntity.loadStatic(local, state, nbt.copy())" in SWAP
      and "specialRenderedBlockEntities.add(fresh)" in SWAP and "fresh.setLevel(level)" in SWAP, "swap mirrors Create's readBlocksCompound")
check('@Inject(method = "handleBlockChange", at = @At("TAIL"), require = 0)' in MIX and '"create.MixinContraptionBlockChangeBe"' in CFG,
      "client rebuilds on the block-changed packet")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} pod_gps_frame {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
