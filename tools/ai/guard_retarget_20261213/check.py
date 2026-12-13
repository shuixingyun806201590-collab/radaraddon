#!/usr/bin/env python3
"""Actual guard retarget/controller policy with real Minecraft geometry and observable gun boundaries.

Uses production core, guard combat/state, fire gate, target policy and infantry feed.
World/VS/LOS/native gun operations are controlled boundaries. This validates target
transitions and controller authorization, not a running game or physical turret motion.
--baseline-ref replaces all listed production sources with the exact older version.
"""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PREFIX = "com/yourname/radaraddon/"


def load_module(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


def boundaries():
    prior = load_module(HERE.parent / "creative_guard_fire_20261213/check.py", "creative_guard_boundaries")
    out = prior.boundaries()
    world = "net/minecraft/server/level/ServerLevel.java"
    needle = "public boolean visible=true;"
    assert needle in out[world]
    out[world] = out[world].replace(needle, """public boolean visible=true;
public int rays; public final java.util.Set<Integer> blockedEnds=new java.util.HashSet<>();
public final java.util.List<Integer> rayEnds=new java.util.ArrayList<>();
""")
    out[PREFIX + "ai/ground/GroundOpticalSight.java"] = """package com.yourname.radaraddon.ai.ground;
public class GroundOpticalSight {
 final net.minecraft.server.level.ServerLevel level;
 public GroundOpticalSight(net.minecraft.server.level.ServerLevel l,GroundTacSight ignored){level=l;}
 public boolean rayClear(double ax,double ay,double az,double bx,double by,double bz){
  level.rays++;int endpoint=(int)Math.round(bx);level.rayEnds.add(endpoint);
  return level.visible&&!level.blockedEnds.contains(endpoint);
 }
}
"""
    out[PREFIX + "ai/ground/guards/NativeGunBoundary.java"] = """package com.yourname.radaraddon.ai.ground.guards;
import com.yourname.radaraddon.ai.ground.ifv.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
public class NativeGunBoundary implements GroundGuardGun {
 public static ServerLevel level;public static long sourceId;
 public static int fires,aims,idles,releases,finds,instances,illegalFires,cooldownTicks;
 public static boolean found=true,manual,solved=true,ready=true,lane=true;
 public static String lastTarget;public static long lastShotAt=Long.MIN_VALUE;
 public static double heading;public static Runnable onReady;
 public static final java.util.Set<String> unsolvable=new java.util.HashSet<>();
 public static final java.util.List<String> actions=new java.util.ArrayList<>(),shotTargets=new java.util.ArrayList<>();
 private GroundIfvTarget target;private long readyAt=Long.MIN_VALUE;
 public NativeGunBoundary(){instances++;heading=0;}
 public boolean available(){return found;}public boolean manual(){return manual;}
 public void aim(GroundIfvTarget t){target=t;lastTarget=t.key();aims++;heading=Math.atan2(t.position().x,t.position().z);actions.add("AIM:"+t.key());}
 // The existing idle interface is a hold-angle boundary after the native adapter fix.
 // Its physical implementation is checked separately; here we observe controller calls.
 public void idle(){idles++;actions.add("IDLE");}
 public Vec3 muzzle(){return new Vec3(0,1,0);}
 public Vec3[] path(){return !lane||target==null?null:new Vec3[]{muzzle(),target.position()};}
 public boolean hasSolution(){return solved&&target!=null&&!unsolvable.contains(target.key());}
 public boolean ready(){if(onReady!=null){Runnable run=onReady;onReady=null;run.run();}return ready&&!manual&&level.getGameTime()>=readyAt;}
 public boolean fire(){
  if(target==null||GroundIfvTargets.refresh(level,sourceId,new Vec3(0,1,0),250,target)==null)illegalFires++;
  fires++;lastShotAt=level.getGameTime();readyAt=lastShotAt+cooldownTicks;
  shotTargets.add(target==null?"null":target.key());actions.add("FIRE:"+(target==null?"null":target.key()));return true;
 }
 public void release(){releases++;actions.add("RELEASE");}public String status(){return "native boundary";}
}
"""
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-ref")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    reference = json.loads((HERE.parent / "ifv8_combat_20261213/evidence/api-command.json").read_text())
    javac = reference[0]
    java = str(Path(javac).with_name("java"))
    cp = reference[reference.index("-cp") + 1]
    production = ["ai/ground/" + name + ".java" for name in (
        "core/GroundCoreBlockEntity", "guards/GroundGuardCombat", "guards/GroundGuardState",
        "guards/GroundGuardRules", "guards/GroundGuardGun", "ifv/GroundIfvFireGate",
        "ifv/GroundIfvTarget", "ifv/GroundIfvTargetRef", "ifv/GroundIfvTargetProvider",
        "ifv/GroundIfvTargetBody", "ifv/GroundIfvTargetWorld", "ifv/GroundIfvTargets", "ifv/GroundIfvInfantry")]
    production.append("campaign/soldier/SoldierSide.java")
    report = {"scope": __doc__.strip(), "baseline_ref": args.baseline_ref,
              "production_sources": {}, "boundary_sources": {},
              "harness_sha256": hashlib.sha256((HERE / "GuardRetargetChecks.java").read_bytes()).hexdigest()}
    with tempfile.TemporaryDirectory(prefix="guard-retarget-") as temporary:
        work = Path(temporary)
        src, classes = work / "src", work / "classes"
        classes.mkdir()
        for path, content in boundaries().items():
            target = src / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content)
            report["boundary_sources"][path] = hashlib.sha256(content.encode()).hexdigest()
        for name in production:
            rel = "src/main/java/" + PREFIX + name
            if args.baseline_ref:
                content = subprocess.run(["git", "show", args.baseline_ref + ":" + rel], cwd=ROOT, check=True, capture_output=True).stdout
            else:
                content = (ROOT / rel).read_bytes()
            target = src / PREFIX / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
            report["production_sources"][rel] = hashlib.sha256(content).hexdigest()
        harness = src / "GuardRetargetChecks.java"
        harness.write_bytes((HERE / harness.name).read_bytes())
        command = [javac, "--release", "17", "-proc:none", "-encoding", "UTF-8", "-sourcepath", str(src), "-cp", cp, "-d", str(classes)]
        result = subprocess.run(command + [str(p) for p in sorted(src.rglob("*.java"))], text=True, capture_output=True)
        report["compile"] = {"exit": result.returncode, "output": result.stdout + result.stderr}
        print(report["compile"]["output"], end="")
        if not result.returncode:
            result = subprocess.run([java, "-ea", "-cp", str(classes) + ":" + cp,
                                     "com.yourname.radaraddon.ai.ground.core.GuardRetargetChecks"], text=True, capture_output=True)
            report["behavior"] = {"exit": result.returncode, "output": result.stdout + result.stderr}
            print(report["behavior"]["output"], end="")
    output = args.output or HERE / "evidence" / ("baseline.json" if args.baseline_ref else "result.json")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
