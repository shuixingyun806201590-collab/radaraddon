#!/usr/bin/env python3
"""WP-1 blast point thrown ~2.7e7 blocks away (Radar Probe 11-03).

Probe file 11-03 (radar/probe-20261103-132710.jsonl, not committed): 5 of 30 radaraddon:antiairmissiletanshe air bursts
had explosion_start at points like (1.52e7, -1.74e7, -1.37e7) while the round stood at (-359, 288, 1504); every such
point has |p| ~= 2.68e7 = the size of a shipyard offset, i.e. a WORLD point sent through a ship's shipyard->world
transform. BlastWorldPoint.worldOrNull converted whenever VsPhysics.shipAt named a ship, and VS2ReflectionHelper's
lookup falls back to ships' WORLD boxes when the VS call does not answer: a burst beside the target aircraft is inside
its world box.

  S  real BlastWorldPoint (javac, stubbed VS): world point + world-box fallback ship -> unchanged (old: |p| ~ 2.68e7);
     real shipyard point -> converted; no ship -> unchanged; transform missing -> null (abandoned, as before).
  M  mutant: guard removed -> caught.
Run: python tools/ai/test_blast_world_point.py   (--rev REV: pre-WP-1 must FAIL)
"""
import math
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REL = "src/main/java/com/yourname/radaraddon/destruction/BlastWorldPoint.java"

STUBS = {
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double length(){return Math.sqrt(x*x+y*y+z*z);} public String toString(){return x+","+y+","+z;} }""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys;
public class AABB { public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);}
 public boolean contains(Vec3 p){return p.x>=minX&&p.x<maxX&&p.y>=minY&&p.y<maxY&&p.z>=minZ&&p.z<maxZ;} }""",
    "net/minecraft/core/BlockPos.java": """package net.minecraft.core;
public class BlockPos { public final int x,y,z; BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public static BlockPos containing(net.minecraft.world.phys.Vec3 v){return new BlockPos((int)Math.floor(v.x),(int)Math.floor(v.y),(int)Math.floor(v.z));} }""",
    "net/minecraft/world/level/Level.java": "package net.minecraft.world.level; public class Level { public boolean isClientSide(){return false;} }",
    "javax/annotation/Nullable.java": "package javax.annotation; public @interface Nullable {}",
    "com/yourname/radaraddon/RadarAddonLog.java": "package com.yourname.radaraddon; public final class RadarAddonLog { public static void warn(String s){} }",
    "com/yourname/radaraddon/destruction/TerminalDiag.java": """package com.yourname.radaraddon.destruction;
public final class TerminalDiag { public static int notes; public static void note(String k,String t){notes++;} }""",
    "com/yourname/radaraddon/vs2/ShipyardBand.java": """package com.yourname.radaraddon.vs2;
public final class ShipyardBand { public static boolean maybeShipyardBlock(int x,int z){return Math.abs(x)>1_000_000||Math.abs(z)>1_000_000;} }""",
    # A ship: shipyard box near (-2.387e7, 0..200, 1.229e7); world pose: yaw 0.9 rad, centre (-400, 260, 1500).
    # shipAt names it for its shipyard points AND (world-box fallback) for world points inside its world box.
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level;
public final class VsPhysics {
 public static final Object SHIP = new Object(); public static boolean noTransform;
 static final double YX=-23873530, YY=100, YZ=12290100, WX=-400, WY=260, WZ=1500, A=0.9;
 public static Object shipAt(Level l, BlockPos p){
   boolean yard = Math.abs(p.x-YX)<64 && Math.abs(p.z-YZ)<64;
   boolean worldBox = Math.abs(p.x-WX)<80 && Math.abs(p.y-WY)<80 && Math.abs(p.z-WZ)<80;
   return yard||worldBox ? SHIP : null; }
 public static AABB localBounds(Object s){ return new AABB(YX-30,YY-20,YZ-30,YX+30,YY+20,YZ+30); }
 public static Vec3 pointToWorld(Object s, Vec3 p, boolean direct){
   if(noTransform) return null;
   double x=p.x-YX, y=p.y-YY, z=p.z-YZ, c=Math.cos(A), sn=Math.sin(A);
   return new Vec3(WX+c*x+sn*z, WY+y, WZ-sn*x+c*z); }
 public static long shipId(Object s){ return 1574; } }""",
}

HARNESS = """import com.yourname.radaraddon.destruction.*; import net.minecraft.world.phys.Vec3; import net.minecraft.world.level.Level;
public class H { public static void main(String[] a){ Level l=new Level();
  Vec3 world = new Vec3(-358.9, 287.98, 1503.83);            // a SAM air burst beside the target, inside its world box
  Vec3 w = BlastWorldPoint.worldOrNull(l, world);
  Vec3 yardPt = new Vec3(-23873520, 104, 12290090);          // a real hull contact in the shipyard
  Vec3 y = BlastWorldPoint.worldOrNull(l, yardPt);
  Vec3 open = BlastWorldPoint.worldOrNull(l, new Vec3(50, 70, 50));
  com.yourname.radaraddon.vs2.VsPhysics.noTransform = true;
  Vec3 lost = BlastWorldPoint.worldOrNull(l, yardPt);
  System.out.println(w.x+" "+w.y+" "+w.z+" "+y.x+" "+y.y+" "+y.z+" "+open.x+" "+(lost==null)+" "+TerminalDiag.notes); } }"""


def read(rev):
    if rev is None:
        return (ROOT / REL).read_text(encoding="utf-8")
    r = subprocess.run(["git", "show", f"{rev}:{REL}"], cwd=ROOT, capture_output=True, text=True, encoding="utf-8")
    return r.stdout


def run(src):
    with tempfile.TemporaryDirectory() as td:
        t = Path(td)
        files = dict(STUBS)
        files["com/yourname/radaraddon/destruction/BlastWorldPoint.java"] = src
        files["H.java"] = HARNESS
        for rel, text in files.items():
            f = t / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text, encoding="utf-8")
        r = subprocess.run(["javac", "-nowarn", "-d", str(t / "o")] + [str(t / k) for k in files], capture_output=True, text=True)
        if r.returncode != 0:
            return [(False, "compiles: " + r.stderr[-600:])]
        out = subprocess.run(["java", "-cp", str(t / "o"), "H"], capture_output=True, text=True).stdout.split()
    wx, wy, wz, yx, yy, yz, ox = map(float, out[:7])
    lost, notes = out[7] == "true", int(out[8])
    mag = math.sqrt(wx * wx + wy * wy + wz * wz)
    return [
        (abs(wx + 358.9) < 1e-6 and abs(wy - 287.98) < 1e-6 and abs(wz - 1503.83) < 1e-6,
         f"world air-burst point kept (got |p| = {mag:.3g}; the bug gives ~2.68e7)"),
        (abs(yx - (-400 + math.cos(0.9) * 10 + math.sin(0.9) * -10)) < 1e-6 and abs(yy - 264) < 1e-6,
         "real shipyard contact still converted to world"),
        (ox == 50.0, "point with no ship unchanged"),
        (lost, "ship without a transform: abandoned (null), as before"),
        (notes >= 1, "the kept world point is logged once (throttled note)"),
    ]


def main():
    rev = sys.argv[sys.argv.index("--rev") + 1] if "--rev" in sys.argv else None
    src = read(rev)
    res = run(src)
    for ok, n in res:
        print(("PASS " if ok else "FAIL ") + n)
    failed = [n for ok, n in res if not ok]
    rc = 0 if not failed else 1
    if rev is None and not failed:
        m = src.replace("if(!storagePoint(ship,local)){", "if(false){", 1)
        caught = [n for ok, n in run(m) if not ok]
        print(("PASS" if caught else "FAIL") + " mutant caught: guard removed")
        rc |= 0 if caught else 1
    print(f"test_blast_world_point: {'PASS' if rc == 0 else 'FAIL'} ({len(failed)} failed); compile/live NOT_RUN")
    return rc


if __name__ == "__main__":
    sys.exit(main())
