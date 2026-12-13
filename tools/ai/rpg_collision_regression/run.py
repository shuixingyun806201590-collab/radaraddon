#!/usr/bin/env python3
"""Compile actual RPG sources and execute deterministic boundary tests.

This is NOT a Forge/VS game, full-mod Gradle build or deployment verification.
No production sources are modified. javac is invoked through the installed JDK module.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile

from stubs import STUBS

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
PREFIX = "src/main/java/com/yourname/radaraddon/"
REAL = [
    "bread/entity/PortableantitankrockettansheEntity.java",
    "bread/entity/Portableantitankrockettanshe2Entity.java",
    "bread/rpg/BreadRpgFire.java", "bread/rpg/BreadRpgRocketOps.java",
    "bread/rpg/BreadRpgTerminal.java", "bread/rpg/BreadRpgBlockBreak.java",
    "bread/rpg/BreadRpgRules.java", "bread/rpg/BreadRpgLoad.java", "bread/rpg/BreadRpgCell.java",
    "bread/procedures/PortableRpgHeatExplode.java", "bread/procedures/PortableRpgHeExplode.java",
    "destruction/BlastWorldPoint.java", "OwnShipGuard.java",
]
NEW = ["bread/rpg/BreadRpgCollision.java", "bread/rpg/BreadRpgFlight.java"]
SAFETY_METHODS = ["markLaunchNoclip", "onClientJoin", "skipLaunchHit", "shouldIgnoreImpact",
                  "isArmed", "isOwnShipHit", "isOwnShipBlast", "ownShipBlastWindow", "launchShipId"]
CLIP_METHODS = ["clipWorldBlock", "clipShipBlock", "clipOneShipBlock", "clipSegmentToBox", "yardLevel"]


def method(source: str, name: str) -> str:
    start = re.search(r"(?m)^\s*(?:public|private|protected|static)[^;{}\n]*\b" + re.escape(name) + r"\s*\(", source)
    if not start:
        raise ValueError(f"Cannot find method {name}")
    brace = source.index("{", start.end())
    depth, state, i = 1, "code", brace + 1
    while depth:
        ch = source[i]
        nxt = source[i:i+2]
        if state == "line":
            if ch == "\n": state = "code"
        elif state == "block":
            if nxt == "*/": state = "code"; i += 1
        elif state in ("str", "char"):
            if ch == "\\": i += 1
            elif ch == ('"' if state == "str" else "'"): state = "code"
        elif nxt == "//": state = "line"; i += 1
        elif nxt == "/*": state = "block"; i += 1
        elif ch == '"': state = "str"
        elif ch == "'": state = "char"
        elif ch == "{": depth += 1
        elif ch == "}": depth -= 1
        i += 1
    return source[start.start():i].strip()


def sha(text):
    return hashlib.sha256(text.encode()).hexdigest()


SAFETY_SHELL = '''package com.yourname.radaraddon;
import java.util.*;import net.minecraft.nbt.CompoundTag;import net.minecraft.core.BlockPos;import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;import net.minecraft.world.phys.*;
@FLIGHT_IMPORT@
public final class BreadMissileVsSafety {
@CONSTANTS@
private static final Map<UUID,ResourceKey<Level>> LAUNCH_NOCLIP=new HashMap<>();
private static final Map<UUID,Entity> CLIENT_NOCLIP=new HashMap<>();
public static final Map<Long,long[]> GROUPS=new HashMap<>();
public static long[] launchGroup(ServerLevel l,long id){return GROUPS.getOrDefault(id,new long[0]);}
// Boundary adapters below are not the shared safety implementation. The named methods inserted after them are exact.
public static void rememberLaunchContext(Entity e){var n=e.getPersistentData();if(!n.contains(NBT_SPAWN_X)){n.putDouble(NBT_SPAWN_X,e.getX());n.putDouble(NBT_SPAWN_Y,e.getY());n.putDouble(NBT_SPAWN_Z,e.getZ());}}
public static void noteIgnoredHit(Entity e,HitResult h){}
public static void unstickLaunchCollision(Entity e){if(e instanceof AbstractArrow a)a.setNoPhysics(true);}
public static void clearInGround(AbstractArrow a){}
public static boolean skipLaunchInGround(AbstractArrow a){return false;}
public static boolean isFlameProjectile(Entity e){return false;}public static boolean isDecoyProjectile(Entity e){return false;}
public static boolean isMunition(Entity e){return e instanceof AbstractArrow;}
public static boolean isPodRocket(Entity e){return false;}public static boolean stillInVlsTube(Entity e){return false;}
public static boolean hitsOwnRackBlock(Entity e,HitResult h){return false;}
public static boolean occupyingLaunchShip(Entity e){return false;}
public static boolean stillInsideLaunchShip(Entity e){return false;}public static boolean stillInsideShipId(Entity e,long id){return false;}
public static int armingTicks(Entity e){return e.getPersistentData().contains(NBT_ARM_TICKS)?e.getPersistentData().getInt(NBT_ARM_TICKS):25;}
public static long shipAt(Level l,Vec3 p){return com.yourname.radaraddon.vs2.VsPhysics.shipId(test.Fixture.localShip(l,BlockPos.containing(p)));}
public static long shipIdFromHit(Level l,HitResult h){return h instanceof BlockHitResult b?com.yourname.radaraddon.vs2.VsPhysics.shipId(test.Fixture.localShip(l,b.getBlockPos())):0;}
public static long spawnShipId(Entity e){return launchShipId(e);}
public static boolean shouldIgnoreLaunchEntity(Entity e,Entity target,ServerLevel l,long id){return e instanceof AbstractArrow a&&a.getOwner()==target;}
public static boolean isVsCollider(Entity e){return e instanceof test.Fixture.VsProxy;}
public static boolean dudOnForeignHull(Entity e,HitResult h,long ship,long launch){return false;}
public static boolean voxelNear(ServerLevel l,long id,Vec3 p){var s=test.Fixture.ship(l,id);if(s==null||s.missingTransform)return false;Vec3 local=s.toLocal(p);for(var entry:l.blocks.entrySet())if(test.Fixture.localShip(l,entry.getKey())==s&&!entry.getValue().isAir()){var box=entry.getValue().shape.move(entry.getKey().getX(),entry.getKey().getY(),entry.getKey().getZ());if(box.distanceToSqr(local)<=4)return true;}return false;}
@METHODS@
}
'''


def safety(source, baseline, manifest):
    names = ["NBT_LAUNCH_SHIP", "NBT_SPAWN_X", "NBT_SPAWN_Y", "NBT_SPAWN_Z", "NBT_CTX_LATE", "NBT_INERTIA",
             "NBT_VS_SPD", "NBT_MUZZLE_DX", "NBT_MUZZLE_DY", "NBT_MUZZLE_DZ", "NBT_ARM_TICKS", "MIN_ARM_DISTANCE", "NBT_NOCLIP"]
    fields = []
    for name in names:
        match = re.search(r"(?:public|private) static final [^;\n]*\b" + name + r"\s*=[^;]+;", source)
        if not match: raise ValueError(name)
        fields.append(match.group().replace("private static", "public static"))
    fields.append("public static final int EJECT_NOCLIP_TICKS=8;")
    methods = []
    for name in SAFETY_METHODS:
        code = method(source, name)
        manifest.append({"source": PREFIX+"BreadMissileVsSafety.java", "method": name, "sha256": sha(code)})
        methods.append(code)
    return SAFETY_SHELL.replace("@FLIGHT_IMPORT@", "" if baseline else "import com.yourname.radaraddon.bread.rpg.BreadRpgFlight;").replace("@CONSTANTS@", "\n".join(fields)).replace("@METHODS@", "\n".join(methods))


def clip(source, manifest):
    methods = []
    for name in CLIP_METHODS:
        code = method(source, name)
        manifest.append({"source": PREFIX+"vs2/WorldShipRayClip.java", "method": name, "sha256": sha(code)})
        methods.append(code)
    return '''package com.yourname.radaraddon.vs2;
import java.util.Optional;import net.minecraft.world.phys.*;import net.minecraft.world.level.Level;import net.minecraft.server.level.ServerLevel;
public final class WorldShipRayClip {
// Existing loaded-voxel DDA boundary double: tests its callers and frame conversion, not DDA internals or chunk loading.
private static BlockHitResult clipBlocks(Level l,Vec3 a,Vec3 b){return test.Fixture.rawClip(l,a,b);}
''' + "\n".join(methods) + "\n}\n"


def read_source(relative, ref, support):
    path = ROOT / PREFIX / relative
    if ref:
        result = subprocess.run(["git", "show", f"{ref}:{PREFIX}{relative}"], cwd=ROOT, text=True, capture_output=True)
        if result.returncode == 0: return result.stdout
        if relative not in ("bread/rpg/BreadRpgLoad.java", "bread/rpg/BreadRpgCell.java", "OwnShipGuard.java"):
            raise RuntimeError(result.stderr)
    if path.exists(): return path.read_text()
    alternate = support / PREFIX / relative
    if alternate.exists(): return alternate.read_text()
    raise FileNotFoundError(path)


def run_one(ref, support, output):
    baseline = bool(ref)
    manifest, extracted = [], []
    with tempfile.TemporaryDirectory(prefix="rpg-collision-") as tmp:
        tmp = Path(tmp); src = tmp/"src"; classes = tmp/"classes"
        def write(path, text):
            dest = src/path; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_text(text)
        mounted = method(read_source("vs2/VsPhysics.java",None,support), "mountedShip")
        extracted.append({"source":PREFIX+"vs2/VsPhysics.java","method":"mountedShip","sha256":sha(mounted)})
        for path, text in STUBS.items(): write(path,text.replace("/* MOUNTED_SHIP_METHOD */", mounted))
        for relative in REAL + ([] if baseline else NEW):
            text = read_source(relative, ref, support)
            manifest.append({"source": PREFIX+relative, "sha256": sha(text)})
            write("com/yourname/radaraddon/"+relative,text)
        actual_safety = read_source("BreadMissileVsSafety.java",ref,support)
        write("com/yourname/radaraddon/BreadMissileVsSafety.java",safety(actual_safety,baseline,extracted))
        write("com/yourname/radaraddon/vs2/WorldShipRayClip.java",clip(read_source("vs2/WorldShipRayClip.java",None,support),extracted))
        write("com/yourname/radaraddon/bread/procedures/RackVsLaunch.java",'''package com.yourname.radaraddon.bread.procedures;
public final class RackVsLaunch{public static void stampShipVelocityBeforeSpawn(net.minecraft.world.entity.Entity e,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContext(e);com.yourname.radaraddon.BreadMissileVsSafety.markLaunchNoclip(e);}}''')
        test = "BaselineProbe" if baseline else "RpgCollisionTest"
        write("com/yourname/radaraddon/bread/rpg/"+test+".java", (HERE/(test+".java.txt")).read_text())
        files = sorted(str(p) for p in src.rglob("*.java"))
        argfile = tmp/"sources.txt";argfile.write_text("\n".join(files))
        result = subprocess.run(["java","--module","jdk.compiler/com.sun.tools.javac.Main","-source","17","-target","17","-encoding","UTF-8","-d",str(classes),"@"+str(argfile)],text=True,capture_output=True)
        if result.returncode:
            print(result.stderr)
            raise RuntimeError("Production-source boundary compilation failed")
        result = subprocess.run(["java","-cp",str(classes),"com.yourname.radaraddon.bread.rpg."+test],text=True,capture_output=True)
        print(result.stdout, end="")
        if result.stderr: print(result.stderr)
        summary = json.loads(next(line[5:] for line in result.stdout.splitlines() if line.startswith("JSON ")))
        summary.update({"baseline_ref":ref,"production_sources":manifest,"extracted_production_methods":extracted,
            "assertions":[line for line in result.stdout.splitlines() if not line.startswith("JSON ")],
            "evidence_level":"actual Java RPG sources with deterministic Minecraft/Forge/VS boundary doubles",
            "not_run":["full Forge/VS DDA and chunk loading", "full shared safety class", "full mod Gradle/reobf/seal", "real game", "Windows deployment"],
            "boundaries":sorted(STUBS),"jvm":"Java 21 compiler module, -source 17 -target 17; ct.sym absent, no Java 17 standard-library ABI verification"})
        output.parent.mkdir(parents=True,exist_ok=True);output.write_text(json.dumps(summary,ensure_ascii=False,indent=2)+"\n")
        if result.returncode: raise RuntimeError("RPG regression assertions failed")
        return summary


def main():
    p=argparse.ArgumentParser();p.add_argument("--support-root",type=Path,default=ROOT);p.add_argument("--baseline-ref");p.add_argument("--output",type=Path,default=ROOT/"docs/ai/evidence/rpg-collision-20261203/candidate.json")
    args=p.parse_args()
    run_one(None,args.support_root,args.output)
    if args.baseline_ref: run_one(args.baseline_ref,args.support_root,args.output.with_name("baseline.json"))


if __name__=="__main__":main()
