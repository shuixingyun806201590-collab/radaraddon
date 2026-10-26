"""MF-1 (user 10-25): "ai的导弹总是提前引爆 导致伤害不了玩家载具".

Three causes, each against a player's VS hull:
1. IR FOX2 (TacPilot, AcePilot, HeliPilot, legacy fighters -> IrSeekerFlight.fuze): distance to the ship's world AABB and a "pass"
   rule armed within 3 fuse radii (15 blocks) of it -> bursts far off the real blocks (a banking hull's AABB re-shapes every step).
2. Campaign rounds (R-37M, S-400/PAC/Tor -> CampaignCombat): burst on the 6-block shell round the AABB, power 5-10 there.
3. TacPilot FOX3 never illuminated -> AamSeekerLogic flew it inertially with an 18-58 block aim jitter into the terminal phase.
Source contracts on the current tree; --old checks the same contracts on 626e40f2 and must fail.
Run: python tools/ai/test_ai_missile_fuze.py [--old]
"""
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
OLD = "--old" in sys.argv
PASS = FAIL = 0


def rd(rel):
    if OLD:
        return subprocess.run(["git", "show", "626e40f2:" + SRC + rel], cwd=ROOT, capture_output=True, text=True).stdout
    p = ROOT / SRC / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


hr = rd("vs2/ShipHullRange.java")
check("public static Vec3 contactToward(ServerLevel l, long shipId, Vec3 p, double reach)" in hr
      and "ShipAimContact.raycast(l, shipId, p, to)" in hr and "VsPhysics.worldPos(ship)" in hr,
      "ShipHullRange: first real voxel on the line toward the hull centre (not the world AABB)")
check("class ShipHullRange" in hr and hr.count("class ") == 1, "ShipHullRange is top-level, no nested types")

ir = rd("guidance/ir/IrSeekerFlight.java")
fz = ir[ir.find("private static boolean fuzeShip("):]
fz = fz[:fz.find("static Vec3 sweptClosest(")]  # IR-1 added the swept closest approach after it
check("if(h.kind==IrHeatSource.SHIP)return fuzeShip(l,m,s,h.shipId,pos,spec);" in ir, "IR fuze: ships go through fuzeShip")
check("ShipAimContact.placeAtDirectContact(l,m,shipId)" in fz, "IR fuze: direct voxel contact bursts on the hull")
check("ShipHullRange.toHull(l,shipId,pos," in fz and "if(d<=spec.fuseRadius)" in fz, "IR fuze: proximity measured to the real hull")
check("s.minDist<=spec.fuseRadius*1.6" in fz and "spec.fuseRadius*3&&d>s.minDist" not in fz,
      "IR fuze on ships: a pass counts only after coming within 1.6 fuse radii of the blocks (was 3 radii of the AABB; people / campaign units keep the old rule)")
check("m.setPos(s.minAt.x,s.minAt.y,s.minAt.z)" in fz, "IR fuze: a passing burst goes off at the closest point")
st, store = rd("guidance/ir/IrSeekerState.java"), rd("guidance/ir/IrSeekerStore.java")
check("public Vec3 minAt;" in st and 'put(t,"mp",s.minAt)' in store and 's.minAt=vec(t,"mp")' in store, "closest point persists with the seeker state")

cc = rd("campaign/CampaignCombat.java")
check("ShipAimContact.raycast(l,s.target,s.pos,next)" in cc and "ShipHullRange.contactToward(l,s.target,q,SHIP_FUSE)" in cc,
      "campaign rounds: inside the AABB shell, burst only with the real hull in reach")
check("Vec3 burst=hullAt!=null?hullAt:" in cc and "if(hullAt==null)tHit=-1;" in cc,
      "campaign rounds: burst on the plating; no hull in reach -> keep flying")

tp = rd("ai/tac/TacPilot.java")
check("SensorIlluminateIndex.publish(l, guideTarget, shipId," in tp and "IlluminateKind.TRACK" in tp
      and "guideUntil = l.getGameTime() + GUIDE_TICKS;" in tp, "TacPilot illuminates its FOX3 target while the missile flies")

print(("PASS" if FAIL == 0 else "FAIL") + f" ai_missile_fuze {PASS} passed, {FAIL} failed" + (" (old code)" if OLD else ""))
raise SystemExit(1 if FAIL else 0)
