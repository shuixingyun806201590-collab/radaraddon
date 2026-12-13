#!/usr/bin/env python3
"""Real guard/core -> target policy -> per-shot gate with explicit engine/gun boundaries.

Minecraft Vec3/AABB/BlockPos/EntityTypeTest come from the real 1.20.1 jar.
Server/entity state, VS transforms, LOS and native gun actions are controlled fakes.
This proves controller authorization, not actual Minecraft projectile damage or gameplay.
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


def module(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


def boundaries():
    controller = module(HERE.parent / "guards_combat_20261213/controller_facades.py", "controller_boundaries")
    infantry = module(HERE.parent / "ifv8_infantry_20261213/run.py", "infantry_boundaries")
    out = dict(controller.FACADES)
    for name, body in infantry.boundary_sources().items():
        out[name.replace(".", "/") + ".java"] = "package " + name.rpartition(".")[0] + ";\n" + body
    for name in ("net/minecraft/core/BlockPos.java", "net/minecraft/core/Direction.java",
                 PREFIX + "ai/ground/ifv/GroundIfvTargets.java"):
        out.pop(name, None)

    def replace(name, old, new):
        path = name.replace(".", "/") + ".java"
        assert old in out[path], (name, old)
        out[path] = out[path].replace(old, new)

    replace("net.minecraft.world.level.Level", "public final String name;", "public boolean isClientSide; public final String name;")
    replace("net.minecraft.server.MinecraftServer", "public class MinecraftServer {", "public class MinecraftServer { public boolean sameThread=true; public boolean isSameThread(){return sameThread;}")
    replace("net.minecraft.server.level.ServerLevel", "public boolean loaded=true;", "public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> blocks=new java.util.LinkedHashMap<>(); public boolean visible=true; public boolean loaded=true;")
    replace("com.yourname.radaraddon.RadarAddonMod", "public class RadarAddonMod {", "public class RadarAddonMod { public static final String MOD_ID=\"radaraddon\";")
    replace("com.yourname.radaraddon.vs2.VsPhysics", "public static final class Hull {", "public static final class Hull { public long id; public net.minecraft.server.level.ServerLevel level;")
    replace("com.yourname.radaraddon.vs2.VsPhysics", "public class VsPhysics {", """public class VsPhysics {
public static Object shipAt(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){
 if(!(l instanceof net.minecraft.server.level.ServerLevel s))return null;
 var be=s.blocks.get(p);return be==null?null:loadedShipById(l,be.ship);
}
public static long shipId(Object ship){return ship==null?0:((Hull)ship).id;}
public static net.minecraft.world.level.Level shipLevel(net.minecraft.world.level.Level l,Object ship){return ((Hull)ship).level;}
public static net.minecraft.world.phys.Vec3 worldPos(Object ship){return ((Hull)ship).bounds.getCenter();}
""")
    replace("com.yourname.radaraddon.crew.CrewShipScan", "b.ship==(Long)ship", "b.ship==com.yourname.radaraddon.vs2.VsPhysics.shipId(ship)")
    gun = PREFIX + "ai/ground/guards/NativeGunBoundary.java"
    out[gun] = """package com.yourname.radaraddon.ai.ground.guards;
public class NativeGunBoundary implements GroundGuardGun {
 public static int fires,aims,idles,releases,finds; public static boolean found=true,manual,solved=true,ready=true,lane=true;
 public static String lastTarget; private com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget target;
 public boolean available(){return found;} public boolean manual(){return manual;}
 public void aim(com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget t){target=t;lastTarget=t.key();aims++;}
 public void idle(){idles++;} public net.minecraft.world.phys.Vec3 muzzle(){return new net.minecraft.world.phys.Vec3(0,1,0);}
 public net.minecraft.world.phys.Vec3[] path(){return !lane||target==null?null:new net.minecraft.world.phys.Vec3[]{muzzle(),target.position()};}
 public boolean hasSolution(){return solved&&target!=null;} public boolean ready(){return ready&&!manual;}
 public boolean fire(){fires++;return true;} public void release(){releases++;} public String status(){return "native gun boundary ready";}
}
"""
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-ref", help="Replace only production GroundIfvTargets with this git ref")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    reference = json.loads((HERE.parent / "ifv8_combat_20261213/evidence/api-command.json").read_text())
    javac = reference[0]
    java = str(Path(javac).with_name("java"))
    cp = reference[reference.index("-cp") + 1]
    prod = ["ai/ground/" + name + ".java" for name in (
        "core/GroundCoreBlockEntity", "guards/GroundGuardCombat", "guards/GroundGuardState",
        "guards/GroundGuardRules", "guards/GroundGuardGun", "ifv/GroundIfvFireGate",
        "ifv/GroundIfvTarget", "ifv/GroundIfvTargetRef", "ifv/GroundIfvTargetProvider",
        "ifv/GroundIfvTargetBody", "ifv/GroundIfvTargetWorld", "ifv/GroundIfvTargets", "ifv/GroundIfvInfantry")]
    prod.append("campaign/soldier/SoldierSide.java")
    report = {"scope": __doc__.strip(), "baseline_ref": args.baseline_ref, "production_sources": {}, "boundary_sources": {}}
    with tempfile.TemporaryDirectory(prefix="creative-guard-fire-") as temporary:
        work = Path(temporary)
        src = work / "src"
        classes = work / "classes"
        classes.mkdir()
        for path, content in boundaries().items():
            target = src / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(content)
            report["boundary_sources"][path] = hashlib.sha256(content.encode()).hexdigest()
        for name in prod:
            rel = "src/main/java/" + PREFIX + name
            content = (ROOT / rel).read_bytes()
            if args.baseline_ref and name == "ai/ground/ifv/GroundIfvTargets.java":
                content = subprocess.run(["git", "show", args.baseline_ref + ":" + rel], cwd=ROOT, check=True, capture_output=True).stdout
            target = src / PREFIX / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
            report["production_sources"][rel] = hashlib.sha256(content).hexdigest()
        harness = src / "GuardCreativeChecks.java"
        harness.write_bytes((HERE / harness.name).read_bytes())
        command = [javac, "--release", "17", "-proc:none", "-encoding", "UTF-8", "-sourcepath", str(src), "-cp", cp, "-d", str(classes)]
        result = subprocess.run(command + [str(p) for p in sorted(src.rglob("*.java"))], text=True, capture_output=True)
        report["compile"] = {"exit": result.returncode, "output": result.stdout + result.stderr}
        print(report["compile"]["output"], end="")
        if not result.returncode:
            result = subprocess.run([java, "-ea", "-cp", str(classes) + ":" + cp,
                                     "com.yourname.radaraddon.ai.ground.core.GuardCreativeChecks"], text=True, capture_output=True)
            report["behavior"] = {"exit": result.returncode, "output": result.stdout + result.stderr}
            print(report["behavior"]["output"], end="")
    output = args.output or HERE / "evidence" / ("baseline.json" if args.baseline_ref else "result.json")
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
