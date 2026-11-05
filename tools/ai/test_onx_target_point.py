#!/usr/bin/env python3
"""ONX-1 (user 11-04 "开会话修 ONIKS 目标点的问题"). Offline, no Minecraft.

Probe 11-03 (radarprobe aim_watch TARGET_POINT_RESET): ONIKS rounds 5314 / 9340 had target_x/y/z become (6, -64, 0)
mid-flight, flew 1094 ticks towards the world origin, climbed to y=2466 and burst there.

  G  real FleetAimPoint (javac, CompoundTag/Entity stubs): floor / NaN point -> last valid point restored, none -> coordinate
     mode dropped (round holds course); normal, superflat-ground and shipyard-converted far points untouched.
  F  flight model: bread-style steering at the stored point every tick, point reset to (6,-64,0) at t=200
     -> unguarded round turns to the origin (miss by > 1000), guarded round still reaches its target.
  R  real RejoinAim: a round re-joining mid-flight (fadongji>0) with its own ship / GPS keeps it; a fresh launch (fadongji 0)
     still takes the nearby radar lock as before.
  W  wiring: ServerEvents join path checks RejoinAim before assignFromRadarNear and re-registers its own ship;
     updateMissileTarget refuses a floor point; MGS fleet branch refuses a floor aim; FleetCruisemissileEntity guards before
     the bread trail; P-800 dive (SpikeAttack / FleetTerrainAvoidance) untouched.
  M  mutants (each must be killed).

Run: python tools/ai/test_onx_target_point.py             (must PASS)
     python tools/ai/test_onx_target_point.py --rev REV   (pre-fix tree: must FAIL)
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = "src/main/java/com/yourname/radaraddon/"
FILES = {"ap": "fleet/FleetAimPoint.java", "rj": "guidance/RejoinAim.java", "se": "ServerEvents.java",
         "mgs": "MissileGuidanceSystem.java", "fe": "fleet/FleetCruisemissileEntity.java"}


def read(rev, rel):
    if rev is None:
        f = ROOT / J / rel
        return f.read_text(encoding="utf-8") if f.exists() else ""
    r = subprocess.run(["git", "show", f"{rev}:{J}{rel}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout if r.returncode == 0 else ""


STUBS = {
    "net/minecraft/nbt/CompoundTag.java": """package net.minecraft.nbt;
import java.util.*;
public class CompoundTag { final Map<String,Object> m=new HashMap<>();
 public boolean contains(String k){return m.containsKey(k);}
 public double getDouble(String k){Object o=m.get(k);return o instanceof Double d?d:0;}
 public long getLong(String k){Object o=m.get(k);return o instanceof Long d?d:0L;}
 public int getInt(String k){Object o=m.get(k);return o instanceof Integer d?d:0;}
 public boolean getBoolean(String k){Object o=m.get(k);return o instanceof Boolean d&&d;}
 public void putDouble(String k,double v){m.put(k,v);} public void putLong(String k,long v){m.put(k,v);}
 public void putInt(String k,int v){m.put(k,v);} public void putBoolean(String k,boolean v){m.put(k,v);}
 public void remove(String k){m.remove(k);} }
""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
public class Entity { public final net.minecraft.nbt.CompoundTag d=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return d;} public int getId(){return 5314;} }
""",
    "com/yourname/radaraddon/fleet/FleetRound.java": """package com.yourname.radaraddon.fleet;
public enum FleetRound { ONIKS; public static FleetRound of(net.minecraft.world.entity.Entity e){return ONIKS;} }
""",
    "com/yourname/radaraddon/RadarAddonMod.java": """package com.yourname.radaraddon;
public class RadarAddonMod { public static final L LOGGER=new L();
 public static class L { public int n; public void warn(String s){n++;} } }
""",
}

HARNESS = r"""
import com.yourname.radaraddon.fleet.FleetAimPoint;
import com.yourname.radaraddon.guidance.RejoinAim;
import net.minecraft.world.entity.Entity;
import net.minecraft.nbt.CompoundTag;
public class H {
 static final double FLOOR=-64;
 static String C="坐标模式";
 static void pt(CompoundTag n,double x,double y,double z){n.putDouble("target_x",x);n.putDouble("target_y",y);n.putDouble("target_z",z);n.putBoolean(C,true);}
 static String s(CompoundTag n){return String.format(java.util.Locale.ROOT,"%.1f,%.1f,%.1f,%b",n.getDouble("target_x"),n.getDouble("target_y"),n.getDouble("target_z"),n.getBoolean(C));}
 // flight: 2-D-ish point mass, 10 b/t, max 3 deg/tick turn toward stored point; guard toggled
 static double fly(boolean guard,double tx,double tz,int resetAt){
  Entity e=new Entity();CompoundTag n=e.getPersistentData();pt(n,tx,64,tz);
  double x=0+4000,y=80,z=4000,vx=-1,vy=0,vz=0; // start 4000,4000; heading -x
  double best=1e18;
  for(int t=0;t<1600;t++){
   if(t==resetAt)pt(n,6,-64,0);
   if(guard)FleetAimPoint.guard(e,FLOOR);
   if(n.getBoolean(C)){double dx=n.getDouble("target_x")-x,dy=n.getDouble("target_y")-y,dz=n.getDouble("target_z")-z;
    double l=Math.sqrt(dx*dx+dy*dy+dz*dz);if(l>1e-6){dx/=l;dy/=l;dz/=l;
     double dot=Math.max(-1,Math.min(1,dx*vx+dy*vy+dz*vz));double a=Math.acos(dot),mx=Math.toRadians(3);
     double k=a<=mx?1:mx/a;vx=vx+(dx-vx)*k;vy=vy+(dy-vy)*k;vz=vz+(dz-vz)*k;double vl=Math.sqrt(vx*vx+vy*vy+vz*vz);vx/=vl;vy/=vl;vz/=vl;}}
   x+=vx*10;y+=vy*10;z+=vz*10;if(y<62){y=62;vy=Math.max(vy,0);}
   double d=Math.sqrt((x-tx)*(x-tx)+(y-64)*(y-64)+(z-tz)*(z-tz));best=Math.min(best,d);
  }
  return best;
 }
 public static void main(String[] a){
  StringBuilder o=new StringBuilder();
  // G1 normal point kept and remembered
  Entity e=new Entity();CompoundTag n=e.getPersistentData();pt(n,1200,64,-800);
  o.append("G1 ").append(FleetAimPoint.guard(e,FLOOR)).append(' ').append(s(n)).append('\n');
  // G2 reset to (6,-64,0) -> restore last
  pt(n,6,-64,0);o.append("G2 ").append(FleetAimPoint.guard(e,FLOOR)).append(' ').append(s(n)).append(' ').append(n.getDouble("y_target")).append('\n');
  // G3 never valid (loaded from disk with default floor point) -> drop coordinate mode
  Entity f=new Entity();CompoundTag m=f.getPersistentData();pt(m,6,-64,0);
  o.append("G3 ").append(FleetAimPoint.guard(f,FLOOR)).append(' ').append(s(m)).append('\n');
  // G4 NaN
  Entity g=new Entity();CompoundTag q=g.getPersistentData();pt(q,Double.NaN,70,0);
  o.append("G4 ").append(FleetAimPoint.guard(g,FLOOR)).append(' ').append(q.getBoolean(C)).append('\n');
  // G5 superflat ground target (-60) kept; far TAOV/VS world point kept
  Entity h=new Entity();CompoundTag r=h.getPersistentData();pt(r,300,-60,300);
  o.append("G5 ").append(FleetAimPoint.guard(h,FLOOR)).append(' ').append(s(r)).append('\n');
  Entity k=new Entity();CompoundTag u=k.getPersistentData();pt(k.getPersistentData(),-28559374.5,99,12290040.5);
  o.append("G6 ").append(FleetAimPoint.guard(k,FLOOR)).append(' ').append(s(u)).append('\n');
  // G7 no coordinate mode (ARM rounds remove keys) -> idle, nothing written
  Entity w=new Entity();CompoundTag v=w.getPersistentData();
  o.append("G7 ").append(FleetAimPoint.guard(w,FLOOR)).append(' ').append(v.contains("target_x")).append('\n');
  // G9 floor keys present but coordinate mode off (lost lock already cleared it) -> idle, untouched
  Entity z9=new Entity();CompoundTag q9=z9.getPersistentData();pt(q9,6,-64,0);q9.putBoolean(C,false);
  o.append("G9 ").append(FleetAimPoint.guard(z9,FLOOR)).append(' ').append(s(q9)).append(' ').append(q9.getBoolean("radaraddon_fleet_aim_ok")).append('\n');
  // G8 floor in another dimension (min 0): y=0 rejected, y=5 kept
  o.append("G8 ").append(FleetAimPoint.plausible(6,0,0,0)).append(' ').append(FleetAimPoint.plausible(6,5,0,0)).append('\n');
  // F flight
  o.append("F ").append(Math.round(fly(false,-3000,4000,200))).append(' ').append(Math.round(fly(true,-3000,4000,200)))
   .append(' ').append(Math.round(fly(true,-3000,4000,-1))).append(' ').append(Math.round(fly(false,-3000,4000,-1))).append('\n');
  // R rejoin
  o.append("R ").append(RejoinAim.keepsOwnAim(120,7,0,false,false)).append(' ').append(RejoinAim.keepsOwnAim(0,7,0,true,false))
   .append(' ').append(RejoinAim.keepsOwnAim(55,0,0,true,false)).append(' ').append(RejoinAim.keepsOwnAim(55,0,0,false,true))
   .append(' ').append(RejoinAim.keepsOwnAim(55,0,0,false,false)).append(' ').append(RejoinAim.ownShip(0,9)).append(' ').append(RejoinAim.ownShip(7,9)).append('\n');
  System.out.print(o);
 }
}
"""


def run_java(src):
    if not src["ap"] or not src["rj"]:
        return None, "FleetAimPoint / RejoinAim missing"
    with tempfile.TemporaryDirectory() as td:
        d = Path(td)
        for rel, body in STUBS.items():
            p = d / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding="utf-8")
        for key, rel in (("ap", "com/yourname/radaraddon/fleet/FleetAimPoint.java"),
                         ("rj", "com/yourname/radaraddon/guidance/RejoinAim.java")):
            p = d / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src[key], encoding="utf-8")
        (d / "H.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run(["javac", "-encoding", "UTF-8", "-d", td] + [str(x) for x in d.rglob("*.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return None, "compile: " + r.stderr[-600:]
        out = subprocess.run(["java", "-cp", td, "H"], capture_output=True, text=True)
        if out.returncode != 0:
            return None, "run: " + out.stderr[-600:]
        return dict(line.split(" ", 1) for line in out.stdout.strip().splitlines()), ""


def behaviour(src):
    res, err = run_java(src)
    if res is None:
        return [(False, "G/F/R real classes: " + err)]
    c = []
    c.append((res["G1"] == "0 1200.0,64.0,-800.0,true", f"G1 normal ship point kept untouched: {res['G1']}"))
    c.append((res["G2"] == "1 1200.0,64.0,-800.0,true 64.0", f"G2 reset to (6,-64,0) -> last valid point restored (x/y/z_target too): {res['G2']}"))
    c.append((res["G3"].startswith("2 ") and res["G3"].endswith(",false"), f"G3 floor point never valid (read from disk) -> coordinate mode dropped, holds course: {res['G3']}"))
    c.append((res["G4"] == "2 false", f"G4 NaN point -> dropped: {res['G4']}"))
    c.append((res["G5"] == "0 300.0,-60.0,300.0,true", f"G5 superflat ground target y=-60 still valid: {res['G5']}"))
    c.append((res["G6"].startswith("0 ") and res["G6"].endswith(",true"), f"G6 far world point (VS/TAOV converted) untouched: {res['G6']}"))
    c.append((res["G7"] == "3 false", f"G7 no coordinate mode (ARM keys removed) -> idle, nothing written: {res['G7']}"))
    c.append((res["G8"] == "false true", f"G8 floor follows min build height of the level: {res['G8']}"))
    c.append((res["G9"] == "3 6.0,-64.0,0.0,false false", f"G9 coordinate mode off -> guard idle, nothing restored: {res['G9']}"))
    old, new, ctrl, ctrl_old = (int(x) for x in res["F"].split())
    c.append((old > 1000, f"F reproduces bug: unguarded round after reset at t=200 misses by {old} (flies to origin)"))
    c.append((new <= 15, f"F guarded round still reaches its target after the reset (closest {new})"))
    c.append((ctrl <= 15 and ctrl == ctrl_old, f"F normal path (no reset) identical with/without guard ({ctrl} / {ctrl_old})"))
    r = res["R"].split()
    c.append((r == ["true", "false", "true", "true", "false", "9", "7"],
              f"R re-join mid-flight keeps own ship/GPS/coords, fresh launch still assignable, no aim -> assignable: {r}"))
    return c


def wiring(src):
    se, mgs, fe = src["se"], src["mgs"], src["fe"]
    c = []
    i_keep = se.find("RejoinAim.keepsOwnAim(")
    i_assign = se.find("long shipId = com.yourname.radaraddon.guidance.WeaponAssignment.assignFromRadarNear(level, entity);\n        if (shipId == 0) return;")
    c.append(('double flown = Math.max(nbt.getDouble("fadongji")' in se and 'RejoinAim.keepsOwnAim(flown, nbt.getLong("target_ship")' in se,
              "W join guard fed by the persisted flight counter (fadongji / fleet flight age)"))
    c.append((0 <= i_keep < i_assign, "W ServerEvents join: RejoinAim check before the generic assignFromRadarNear"))
    blk = se[i_keep:i_assign] if 0 <= i_keep < i_assign else ""
    c.append(("MissileGuidanceSystem.register(entity, own)" in blk and "TRACKED.put(entity.getUUID(), new ServerMissileJoinSnap(level, own" in blk
              and "isSameAsLaunchShip(entity, own)" in blk and "return;" in blk,
              "W kept re-join re-registers its OWN ship (own-ship guard kept) and returns before assign"))
    um = se[se.find("private static void updateMissileTarget"):]
    c.append((re.search(r"FleetAimPoint\.plausible\(aim\.x, aim\.y, aim\.z, level\.getMinBuildHeight\(\)\)\) return;\s*CompoundTag nbt = missile\.getPersistentData\(\);\s*nbt\.putLong\(\"target_ship\"", um) is not None,
              "W updateMissileTarget refuses a floor/NaN aim before writing target_x/y/z"))
    c.append((re.search(r"FleetAimPoint\.plausible\(impactAim\.x, impactAim\.y, impactAim\.z,\s*missile\.level\(\)\.getMinBuildHeight\(\)\)\) \{\s*com\.yourname\.radaraddon\.fleet\.FleetRadarGuidance\.continueCommand\(missile\);\s*return null;\s*\}\s*com\.yourname\.radaraddon\.fleet\.FleetRadarGuidance\.steer\(missile, impactAim", mgs) is not None,
              "W MGS fleet branch: floor aim -> continueCommand (fresh command or hold), never steer to it"))
    c.append((re.search(r"FleetAimPoint\.guard\(this,level\(\)\.getMinBuildHeight\(\)\);[^\n]*\n\s*super\.tick\(\);", fe) is not None,
              "W FleetCruisemissileEntity guards the point before super.tick (bread trail)"))
    return c


def untouched(rev_files):
    """P-800 near dive / terrain course must not change on this branch (user: P-800 近距俯冲保持不动)."""
    c = []
    for rel in ("fleet/SpikeAttack.java", "fleet/SpikeAttackPath.java", "fleet/FleetTerrainAvoidance.java",
                "fleet/FleetTerrainCourse.java", "fleet/FleetRadarGuidance.java", "campaign/CampaignCombat.java"):
        r = subprocess.run(["git", "diff", "--quiet", "origin/integrate-20261014", "--", J + rel], cwd=ROOT)
        c.append((r.returncode == 0, f"W unchanged vs integrate-20261014: {rel}"))
    return c


def mutants(src):
    ms = [
        ("ap", "&&y>minBuildY+FLOOR_MARGIN", "", "floor check removed"),
        ("ap", "FLOOR_MARGIN=1.0", "FLOOR_MARGIN=-1.0", "margin below floor"),
        ("ap", "FLOOR_MARGIN=1.0", "FLOOR_MARGIN=8.0", "margin rejects superflat ground"),
        ("ap", "return haveLast?RESTORE:DROP;", "return DROP;", "never restores last point"),
        ("ap", "else if(d==DROP){n.putBoolean(COORD,false);", "else if(d==DROP){", "drop keeps coordinate mode"),
        ("ap", "if(d==KEEP){n.putDouble(LAST_X,x);", "if(d==KEEP&&false){n.putDouble(LAST_X,x);", "never remembers"),
        ("ap", "if(!coordMode||!hasPoint)return IDLE;", "if(!hasPoint)return IDLE;", "acts without coordinate mode"),
        ("rj", "return flown>0&&", "return flown>=0&&", "fresh launch can no longer take radar lock"),
        ("rj", "(targetShip!=0L||aiTargetShip!=0L||coordMode||gpsOnly)", "(targetShip!=0L||aiTargetShip!=0L)", "GPS/coord re-join stolen"),
        ("se", "RejoinAim.keepsOwnAim(flown", "RejoinAim.keepsOwnAim(0", "join guard disabled"),
        ("fe", "if(!level().isClientSide)FleetAimPoint.guard(this,level().getMinBuildHeight());", "", "entity guard removed"),
        ("mgs", "com.yourname.radaraddon.fleet.FleetRadarGuidance.continueCommand(missile);\n                return null;\n            }\n            com.yourname.radaraddon.fleet.FleetRadarGuidance.steer",
         "}\n            com.yourname.radaraddon.fleet.FleetRadarGuidance.steer", "MGS steers at floor aim"),
    ]
    out = []
    for key, old, new, name in ms:
        if old not in src[key]:
            out.append((False, f"M mutant anchor missing: {name}"))
            continue
        m = dict(src)
        m[key] = src[key].replace(old, new, 1)
        killed = not all(ok for ok, _ in behaviour(m) + wiring(m))
        out.append((killed, f"M killed: {name}"))
    return out


def main():
    rev = None
    if "--rev" in sys.argv:
        rev = sys.argv[sys.argv.index("--rev") + 1]
    src = {k: read(rev, v) for k, v in FILES.items()}
    checks = behaviour(src) + wiring(src)
    if rev is None:
        checks += untouched(src) + mutants(src)
    bad = 0
    for ok, msg in checks:
        print(("PASS " if ok else "FAIL ") + msg)
        bad += 0 if ok else 1
    print(f"test_onx_target_point: {'PASS' if bad == 0 else 'FAIL'} ({bad} failed); compile/live NOT_RUN")
    return 0 if bad == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
