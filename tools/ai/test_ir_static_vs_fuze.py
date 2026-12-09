#!/usr/bin/env python3
"""Read-only IR fuze regression: real fuze/sweep methods with Minecraft/VS boundary substitutes.

This checks Java game logic, not an actual Forge/VS runtime. Static/frozen hulls stay
loaded with zero motion. Only geometric block-ray results are supplied by the fixture.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0); public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public Vec3 add(Vec3 o){return new Vec3(x+o.x,y+o.y,z+o.z);}
 public Vec3 subtract(Vec3 o){return new Vec3(x-o.x,y-o.y,z-o.z);}
 public Vec3 scale(double k){return new Vec3(x*k,y*k,z*k);}
 public double dot(Vec3 o){return x*o.x+y*o.y+z*o.z;}
 public double lengthSqr(){return dot(this);} public double length(){return Math.sqrt(lengthSqr());}
 public double distanceTo(Vec3 o){return subtract(o).length();}
 public Vec3 normalize(){double len=length();return len<1e-4?ZERO:scale(1/len);}
}''',
    'com/yourname/radaraddon/guidance/aam/AamKind.java': '''package com.yourname.radaraddon.guidance.aam;
public enum AamKind { NONE, IR_FOX2, AA_IR_RADAR, VLS_SAM, SARH_FOX1, ARH_FOX3_MED, ARH_FOX3_FAR }''',
}


def method(text, signature):
    start = text.index(signature)
    brace = text.index('{', start)
    depth = 1
    end = brace + 1
    while depth:
        if text[end] == '{': depth += 1
        elif text[end] == '}': depth -= 1
        end += 1
    return text[start:end].replace('private static', 'public static', 1)


def add(name, code):
    STUBS[name.replace('.', '/') + '.java'] = code


vec = 'net/minecraft/world/phys/Vec3.java'
STUBS[vec] = STUBS[vec].replace('public Vec3 normalize()', '''
 public double distanceToSqr(Vec3 p){return subtract(p).lengthSqr();}
 public String toString(){return "("+x+","+y+","+z+")";}
 public Vec3 normalize()''')
add('javax.annotation.Nullable', 'package javax.annotation; public @interface Nullable {}')
add('net.minecraft.server.level.ServerLevel', 'package net.minecraft.server.level; public class ServerLevel {}')
add('net.minecraft.core.BlockPos', '''package net.minecraft.core;
import net.minecraft.world.phys.Vec3;
public class BlockPos { public static BlockPos containing(Vec3 p){return new BlockPos();} }''')
add('net.minecraft.world.phys.AABB', '''package net.minecraft.world.phys;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public Vec3 ray(Vec3 a,Vec3 b){
  double lo=0,hi=1;
  double[] start={a.x,a.y,a.z},delta={b.x-a.x,b.y-a.y,b.z-a.z},min={minX,minY,minZ},max={maxX,maxY,maxZ};
  for(int i=0;i<3;i++){
   if(Math.abs(delta[i])<1e-12){if(start[i]<min[i]||start[i]>max[i])return null;continue;}
   double p=(min[i]-start[i])/delta[i],q=(max[i]-start[i])/delta[i];
   lo=Math.max(lo,Math.min(p,q));hi=Math.min(hi,Math.max(p,q));if(lo>hi)return null;
  }
  return a.add(b.subtract(a).scale(lo));
 }
}''')
add('net.minecraft.world.entity.Entity', '''package net.minecraft.world.entity;
import net.minecraft.world.phys.Vec3;
public class Entity {
 public double xo,yo,zo; public Vec3 pos,vel; public boolean exploded,own;
 public Entity(Vec3 old,Vec3 now,Vec3 velocity){xo=old.x;yo=old.y;zo=old.z;pos=now;vel=velocity;}
 public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return vel;}
 public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
}''')
add('com.yourname.radaraddon.vs2.VsPhysics', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.*;
public class VsPhysics {
 public static final class Hull { public boolean frozen=true,loaded=true; public Vec3 centre=new Vec3(0,400,0);
  public AABB solid=new AABB(-2,398,-2,2,402,2); }
 public static Hull target=new Hull();
 public static Object shipById(ServerLevel l,long id){return id==7&&target.loaded?target:null;}
 public static Vec3 worldPos(Object s){return ((Hull)s).centre;}
 public static AABB worldBounds(Object s){return ((Hull)s).solid;}
}''')
add('com.yourname.radaraddon.vs2.VS2ReflectionHelper', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class VS2ReflectionHelper {
 public static Object getLoadedShipById(ServerLevel l,long id){return VsPhysics.shipById(l,id);}
 public static Vec3 worldPosToShipyard(Object s,double x,double y,double z){return new Vec3(x,y,z).subtract(VsPhysics.worldPos(s));}
}''')
add('com.yourname.radaraddon.vs2.WorldShipRayKind', 'package com.yourname.radaraddon.vs2; public enum WorldShipRayKind {SHIP,MISS}')
add('com.yourname.radaraddon.vs2.WorldShipRayHit', '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;
public record WorldShipRayHit(Vec3 location,WorldShipRayKind kind){public boolean miss(){return kind==WorldShipRayKind.MISS;}}''')
add('com.yourname.radaraddon.vs2.WorldShipRayClip', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.phys.Vec3;
public class WorldShipRayClip {
 public static int queries;
 public static WorldShipRayHit clipShip(ServerLevel l,long id,Vec3 a,Vec3 b){
  queries++; Object s=VsPhysics.shipById(l,id); if(s==null)return null;
  Vec3 hit=((VsPhysics.Hull)s).solid.ray(a,b); return hit==null?null:new WorldShipRayHit(hit,WorldShipRayKind.SHIP);
 }
}''')
add('com.yourname.radaraddon.BreadMissileVsSafety', '''package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity;
public class BreadMissileVsSafety { public static boolean fuzeTargetOk(Entity m,long id){return !m.own;} }''')
add('com.yourname.radaraddon.MissileGuidanceSystem', '''package com.yourname.radaraddon;
import net.minecraft.world.entity.Entity; import net.minecraft.server.level.ServerLevel;
public class MissileGuidanceSystem { public static void explodeNow(Entity m,ServerLevel l){m.exploded=true;} }''')
add('com.yourname.radaraddon.guidance.ir.IrFlightDiagnostics', '''package com.yourname.radaraddon.guidance.ir;
import net.minecraft.world.entity.Entity;
public class IrFlightDiagnostics {
 public static void result(Entity m,String reason,IrSeekerState s,long ship,double hullDistance){}
}''')

flight = (SRC / 'guidance/ir/IrSeekerFlight.java').read_text(encoding='utf-8')
fuze_methods = [method(flight, sig) for sig in (
    'private static boolean fuzeShip(',
    'static Vec3 sweptClosest(',
    'private static double boxDistance(',
)]
add('com.yourname.radaraddon.guidance.ir.StaticFuze', '''package com.yourname.radaraddon.guidance.ir;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*; import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.MissileGuidanceSystem;
public class StaticFuze {
''' + '\n'.join(fuze_methods) + '\n}')
contact = (SRC / 'vs2/ShipAimContact.java').read_text(encoding='utf-8')
header = contact[contact.index('public final class ShipAimContact {'):contact.index('    @Nullable')]
contact_methods = [method(contact, sig) for sig in (
    'public static ShipAimContact raycast(',
    'public static ShipAimContact sweep(',
    'public static boolean placeAtDirectContact(',
)]
add('com.yourname.radaraddon.vs2.ShipAimContact', '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel; import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3; import net.minecraft.core.BlockPos;
''' + header + '\n'.join(contact_methods) + '\n}')
add('StaticFuzeChecks', '''import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3; import net.minecraft.world.entity.Entity;
import com.yourname.radaraddon.vs2.*; import com.yourname.radaraddon.guidance.ir.*;
public class StaticFuzeChecks {
 static final ServerLevel LEVEL=new ServerLevel(); static int count;
 static Entity missile(double oldX,double x,double height,double speed){return new Entity(new Vec3(oldX,height,0),new Vec3(x,height,0),new Vec3(speed,0,0));}
 static boolean fire(Entity m,IrSeekerState s){return StaticFuze.fuzeShip(LEVEL,m,s,7,m.position(),IrSeekerSpec.AAM);}
 static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);System.out.println("PASS "+reason);count++;}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}
 public static void main(String[] args){
  Entity m=missile(-15,15,400,30); IrSeekerState s=new IrSeekerState();
  check(fire(m,s)&&m.exploded&&near(m.position().x,-2),"frozen hull: 30 blocks/tick direct crossing bursts at first voxel");
  VsPhysics.target.frozen=false; m=missile(-15,15,400,30); s=new IrSeekerState();
  check(fire(m,s)&&m.exploded&&near(m.position().x,-2),"unfrozen hull has identical crossing result"); VsPhysics.target.frozen=true;
  m=missile(-10,0,406,10); s=new IrSeekerState();
  check(fire(m,s)&&m.exploded&&near(m.position().y,406),"frozen hull: near miss 4 blocks above real surface still fuzes");
  m=missile(20,30,406,10); s=new IrSeekerState();s.fuzePrev=new Vec3(-30,406,0);s.fuzeShipAt=new Vec3(0,400,0);
  check(fire(m,s)&&m.exploded&&near(m.position().x,0),"frozen hull: gap between seeker samples sweeps closest approach");
  m=missile(20,30,406,10);s=new IrSeekerState();s.outcome=IrSeekerStep.MEMORY;s.fuzeShip=7;
  s.fuzePrev=new Vec3(-30,406,0);s.fuzeShipAt=new Vec3(0,400,0);
  check(fire(m,s)&&m.exploded&&near(m.position().x,0),"memory-mode fuze entry accepts retained frozen target");
  m=missile(-10,0,420,10);s=new IrSeekerState();
  check(!fire(m,s)&&!m.exploded,"18 blocks from real hull does not spuriously burst");
  m=missile(-15,15,400,30);m.own=true;s=new IrSeekerState();int q=WorldShipRayClip.queries;
  check(!fire(m,s)&&!m.exploded&&WorldShipRayClip.queries==q,"own-ship safety rejects before all hull collision queries");
  VsPhysics.target.loaded=false;m=missile(-15,15,400,30);s=new IrSeekerState();
  check(!fire(m,s)&&!m.exploded,"unloaded hull has no fabricated contact");
  System.out.println("PASS "+count+" static VS IR fuze checks; Minecraft/VS boundaries substituted, no Forge runtime claim");
 }
}''')

with tempfile.TemporaryDirectory(prefix='static-ir-fuze-') as tmp:
    base = Path(tmp)
    sources = []
    for rel, content in STUBS.items():
        p = base / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content, encoding='utf-8')
        sources.append(str(p))
    sources += [str(SRC / 'guidance/ir' / n) for n in (
        'IrSeekerSpec.java', 'IrSeekerState.java', 'IrSeekerStep.java', 'IrHeatSource.java',
    )]
    sources.append(str(SRC / 'vs2/ShipHullRange.java'))
    compiler = ['javac'] if shutil.which('javac') else ['java', '-m', 'jdk.compiler/com.sun.tools.javac.Main']
    compile_result = subprocess.run(compiler + ['-encoding', 'UTF-8', '-d', str(base/'out')] + sources, text=True, capture_output=True)
    if compile_result.returncode:
        print(compile_result.stdout + compile_result.stderr)
        raise SystemExit(compile_result.returncode)
    subprocess.run(['java', '-cp', str(base/'out'), 'StaticFuzeChecks'], check=True)
