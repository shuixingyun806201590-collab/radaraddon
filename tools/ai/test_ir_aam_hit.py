"""IR-1 (user 10-26 "有玩家反红外弹很弱": 老打不中、射程太近; same rule for player and AI rounds).

Causes found (see 工作经验/lessons/ir-aam-weak.md):
- the 10-25 preset (MissileFlightScale.WORLD_DEFAULT speed 2.5 / accel 2) left turn G unscaled: turn rate g/v fell to 1/2.5;
- MF-1's ship fuze sampled every seeker step (2 ticks = 26-33 blocks at that speed) with no closest approach in between, and
  MEMORY skipped the fuze, wiped it, and flew straight (FlightPublisher.hold);
- the seeker head tracked 1.5 deg/tick, so the endgame line-of-sight rate pushed the lock out of its 2.5 deg gate;
- CLOSE_AAM_FLY 1500 from the launch point; IrSeekerFlight.cue drops target_ship, so MissileBurnout treated a locked round as
  aimless (8 s coast self-destruct, heavier coast drag).
Source contracts + the real sweptClosest compiled against a Vec3 stub. --old checks 3cb61481 and must fail.
Run: python tools/ai/test_ir_aam_hit.py [--old]
"""
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
OLD = "--old" in sys.argv
PASS = FAIL = 0


def rd(rel):
    if OLD:
        return subprocess.run(["git", "show", "3cb61481:" + SRC + rel], cwd=ROOT, capture_output=True, text=True).stdout
    return (ROOT / SRC / rel).read_text(encoding="utf-8")


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


tune = rd("flight/MissileTuning.java")
check("public static double irGScale(Entity e)" in tune and ".isIr()" in tune and "return k > 1.0 && Double.isFinite(k) ? k : 1.0;" in tune,
      "IR rounds get max(1, speed scale) times the G; other missiles 1")
check("s.structG = profile.structG(terminal) * MissileTuning.irGScale(missile);" in rd("flight/FlightPublisher.java"),
      "flight kernel sample: IR structural G scaled (turn rate g/v back to the authored one)")
check("MissileTuning.irGScale(missile)" in rd("MissileDynamics.java"), "guidance G clamp scaled the same way")
check("s.structG = profile.structG(terminal);" not in rd("flight/FlightPublisher.java")
      and "near(b.structG,200,0,\"turn G unchanged\")" in (ROOT / "tools/ai/test_missile_tuning.py").read_text(encoding="utf-8"),
      "the generic MissileFlightScale.apply still leaves G alone (test_missile_tuning contract)")

spec = rd("guidance/ir/IrSeekerSpec.java")
check("public IrSeekerSpec trackScaled(double k)" in spec and "trackRateDegPerTick*k" in spec, "seeker track rate scales with missile speed")
fl = rd("guidance/ir/IrSeekerFlight.java")
check(".trackScaled(com.yourname.radaraddon.flight.MissileTuning.get(m).speed());" in fl, "in-flight seeker uses the scaled spec")
check("}else if(step.outcome==IrSeekerStep.MEMORY){" in fl and "Vec3 guess=memoryPoint(s,now);" in fl
      and "s.axis=IrSeekerLogic.rotateToward(s.axis,guess.subtract(pos).normalize()" in fl,
      "MEMORY: the head slews to the dead-reckoned target so the lock can come back")
check("if(s.fuzeShip!=0&&fuzeShip(l,m,s,s.fuzeShip,pos,spec))" in fl, "MEMORY keeps the fuze on the ship it tracked (was: wiped)")
check("else if(memory!=null)steer(l,m,pos,vel,memory,s.aimVel);" in fl, "MEMORY keeps guiding on the extrapolated track (was: fly straight)")
check("s.trackPoint=pos.add(step.aimDir.scale(step.range));s.trackAt=now;" in fl, "TRACK records the target point for MEMORY")
fz = fl[fl.find("private static boolean fuzeShip("):fl.find("static Vec3 sweptClosest(")]
check("Vec3 at=sweptClosest(prev.subtract(prevShip),pos.subtract(shipNow));" in fz and "s.fuzePrev=pos;s.fuzeShipAt=shipNow;" in fz,
      "fuze sweeps the closest approach between seeker steps in the ship's frame")
check("if(d<=spec.fuseRadius){m.setPos(p.x,p.y,p.z);MissileGuidanceSystem.explodeNow(m,l);returntrue;}" in "".join(fz.split())
      and "if(d<s.minDist){s.minDist=d;s.minAt=p;}" in fz, "a swept pass inside the fuse radius bursts there; a near pass feeds the pass rule")
check("s.minDist<=spec.fuseRadius*1.6" in fz and "ShipHullRange.toHull(l,shipId,p,spec.fuseRadius*4)" in fz,
      "MF-1 kept: measured to the real hull, pass only within 1.6 fuse radii")
st, store = rd("guidance/ir/IrSeekerState.java"), rd("guidance/ir/IrSeekerStore.java")
check("public long fuzeShip;" in st and "public Vec3 trackPoint;" in st and 't.putLong(P+"fsh",s.fuzeShip)' in store
      and 'put(t,"tp",s.trackPoint)' in store, "new seeker fields persist as optional NBT keys")
check("public static boolean locked(CompoundTag t)" in store
      and "com.yourname.radaraddon.guidance.ir.IrSeekerStore.locked(t)) return true;" in rd("munition/MissileBurnout.java"),
      "a locked IR round counts as aimed: no 8 s aimless coast self-destruct")
check("public static final float CLOSE_AAM_FLY = 2500f;" in rd("combat/CombatRangeConfig.java")
      and "CLOSE_AAM_1_FLY = 1600f;" in rd("combat/CombatRangeConfig.java")
      and "CLOSE_AAM_2_FLY = 2200f;" in rd("combat/CombatRangeConfig.java")
      and "CLOSE_AAM_3_FLY = 2400f;" in rd("combat/CombatRangeConfig.java")
      and "1600.0, 0.0, false, 1000.0, 24.0)" in rd("ai/acm/AcmMissileSpec.java"), "IR fallback and three rack envelopes (ACM copy in sync)")

# The real sweptClosest against a Vec3 stub: a 30-block step passing 5 blocks off the centre is caught between samples.
m = re.search(r"    static Vec3 sweptClosest\(Vec3 a,Vec3 b\)\{.*?\n    \}\n", fl, re.S)
check(m is not None, "sweptClosest present")
javac = shutil.which("javac")
if m and javac:
    work = Path(tempfile.mkdtemp(prefix="ir-sweep-"))
    try:
        (work / "net/minecraft/world/phys").mkdir(parents=True)
        (work / "net/minecraft/world/phys/Vec3.java").write_text("""package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);} public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);} public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;}
 public double lengthSqr(){return x*x+y*y+z*z;} public double length(){return Math.sqrt(lengthSqr());} }
""", encoding="utf-8")
        (work / "Sweep.java").write_text("import net.minecraft.world.phys.Vec3;\npublic class Sweep {\n" + m.group(0) + """
 public static void main(String[] a){
  // ship frame: previous sample 15 blocks before the ship, next 15 past it, 5 blocks to the side (a 30-block seeker step)
  Vec3 c=sweptClosest(new Vec3(-15,5,0),new Vec3(15,5,0)); System.out.println(c==null?"null":String.valueOf(c.length()));
  Vec3 f=sweptClosest(new Vec3(-15,15,0),new Vec3(15,15,0)); System.out.println(f==null?"null":String.valueOf(f.length()));
  Vec3 e=sweptClosest(new Vec3(-40,5,0),new Vec3(-10,5,0)); System.out.println(e==null?"null":String.valueOf(e.length()));
  // the ship moves with the missile (tail chase): relative endpoints are what matters
  Vec3 t=sweptClosest(new Vec3(0,6,-20),new Vec3(0,6,8)); System.out.println(t==null?"null":String.valueOf(t.length()));
 } }
""", encoding="utf-8")
        r = subprocess.run([javac, "-d", str(work / "out"), str(work / "net/minecraft/world/phys/Vec3.java"), str(work / "Sweep.java")],
                           capture_output=True, text=True)
        check(r.returncode == 0, "sweptClosest compiles: " + r.stderr[-300:])
        if r.returncode == 0:
            out = subprocess.run(["java", "-cp", str(work / "out"), "Sweep"], capture_output=True, text=True).stdout.split()
            check(len(out) == 4 and out[0] != "null" and abs(float(out[0]) - 5.0) < 1e-6,
                  "a 5-block pass between two samples 30 blocks apart is found (fuse radius 5 -> bursts)")
            check(len(out) == 4 and out[1] != "null" and float(out[1]) > 5.0 * 1.6, "a 15-block pass stays outside the pass rule (no early burst)")
            check(len(out) == 4 and out[2] == "null", "a segment still closing has no interior closest point (the sample itself is measured)")
            check(len(out) == 4 and out[3] != "null" and abs(float(out[3]) - 6.0) < 1e-6, "relative motion: closest approach in the ship's frame")
    finally:
        shutil.rmtree(work, ignore_errors=True)
elif m:
    print("SKIP sweptClosest numeric check (no javac)")

print(("PASS" if FAIL == 0 else "FAIL") + f" ir_aam_hit {PASS} passed, {FAIL} failed" + (" (old code)" if OLD else ""))
raise SystemExit(1 if FAIL else 0)
