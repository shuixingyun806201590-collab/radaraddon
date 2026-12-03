"""Exercise the actual teleport method with observable physics and pool fixtures; not a VS runtime test."""
from pathlib import Path
import subprocess,tempfile,shutil,argparse
ROOT=Path(__file__).resolve().parents[2]
REL='src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java'
STUBS={
'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level; public class ServerLevel { public String id;public ServerLevel(String id){this.id=id;} public Key dimension(){return new Key(id);}public record Key(String value){public String location(){return value;}}}',
'net/minecraft/world/phys/Vec3.java': 'package net.minecraft.world.phys; public class Vec3 {public double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}',
'org/joml/Quaterniondc.java':'package org.joml;public interface Quaterniondc{}',
'org/joml/Vector3dc.java':'package org.joml;public interface Vector3dc{}',
'org/joml/Quaterniond.java':'package org.joml;public class Quaterniond implements Quaterniondc {public double x,y,z,w=1;}',
'org/joml/Vector3d.java':'package org.joml;public class Vector3d implements Vector3dc {public Vector3d(){}public Vector3d(double x,double y,double z){}}',
'com/yourname/radaraddon/RadarAddonMod.java': 'package com.yourname.radaraddon;public class RadarAddonMod {public static final Log LOGGER=new Log();public static class Log {public int warnings;public Throwable failure;public void warn(String s,Object... args){warnings++;for(Object a:args)if(a instanceof Throwable t)failure=t;}}}',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import org.joml.Quaterniondc;
public class VsPhysics {public static int calls;public static ServerLevel level;public static Object ship;public static Vec3 pos;public static Quaterniondc rot;public static boolean reject,fail;
public static boolean teleportPose(ServerLevel l,Object s,Vec3 p,Quaterniondc r){calls++;level=l;ship=s;pos=p;rot=r;if(fail)throw new IllegalStateException("fixture failure");return !reject;}}
''',
'com/yourname/radaraddon/vs2/VS2ShipOps.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class VS2ShipOps {public static int bypass;public static Object getShipObjectWorld(ServerLevel l){return null;}public static boolean teleportShip(ServerLevel l,Object s,Vec3 p){bypass++;return true;}}
''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;public class VS2ReflectionHelper{public static Object getShipById(ServerLevel l,long id){return new Object();}}',
}
PREFIX='''package com.yourname.radaraddon.arena;
import java.lang.reflect.*;import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import org.joml.*;import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.RadarAddonMod;
public class Probe {static boolean present=true;static Field managerField;static Method getShipOf;public static Manager MANAGER=new Manager();static void ensure(){}
public static class Manager {public Object ship=new Object();public boolean fail;public Optional<?> get(long id){if(fail)throw new IllegalStateException("pool lookup failure");return Optional.ofNullable(ship);}}
'''
MAIN='''
static int n;static void ck(boolean value,String why){n++;if(!value)throw new AssertionError(why);}
static void reset(){VsPhysics.calls=0;VsPhysics.reject=VsPhysics.fail=false;VS2ShipOps.bypass=0;RadarAddonMod.LOGGER.warnings=0;RadarAddonMod.LOGGER.failure=null;}
public static void main(String[] args)throws Exception{
managerField=Probe.class.getField("MANAGER");getShipOf=Manager.class.getMethod("get",long.class);
Vec3 pos=new Vec3(10,200,-50);Quaterniond rot=new Quaterniond();rot.x=.2;rot.y=.3;rot.z=.4;rot.w=.5;
for(String dim:new String[]{"minecraft:overworld","minecraft:the_nether","test:custom"}){
reset();ServerLevel l=new ServerLevel(dim);forceTeleportTo(l,7,pos,rot);
ck(VsPhysics.calls==1&&VS2ShipOps.bypass==0,"must use one canonical VS facade call without raw fallback");
ck(VsPhysics.level==l&&VsPhysics.ship==MANAGER.ship&&VsPhysics.pos==pos,"level, pooled ship and requested position preserved");
ck(VsPhysics.rot==rot,"full requested quaternion preserved");ck(RadarAddonMod.LOGGER.warnings==0,"successful teleport must not warn");}
ServerLevel l=new ServerLevel("minecraft:overworld");reset();forceTeleportTo(l,7,pos,null);ck(VsPhysics.calls==1&&((Quaterniond)VsPhysics.rot).w==1,"null rotation becomes identity");
reset();forceTeleportTo(null,7,pos,rot);forceTeleportTo(l,0,pos,rot);forceTeleportTo(l,-1,pos,rot);forceTeleportTo(l,7,null,rot);present=false;forceTeleportTo(l,7,pos,rot);present=true;ck(VsPhysics.calls==0,"invalid inputs do not teleport");
reset();Object ship=MANAGER.ship;MANAGER.ship=null;forceTeleportTo(l,7,pos,rot);MANAGER.ship=ship;ck(VsPhysics.calls==0,"missing pool entry is left alone");
reset();VsPhysics.reject=true;forceTeleportTo(l,7,pos,rot);ck(VsPhysics.calls==1&&VS2ShipOps.bypass==0&&RadarAddonMod.LOGGER.warnings==1,"rejected teleport is not retried through another path");
reset();VsPhysics.fail=true;forceTeleportTo(l,7,pos,rot);ck(VsPhysics.calls==1&&VS2ShipOps.bypass==0&&RadarAddonMod.LOGGER.failure!=null,"exception records stack without a second pose write");
reset();MANAGER.fail=true;forceTeleportTo(l,7,pos,rot);MANAGER.fail=false;ck(VsPhysics.calls==0&&RadarAddonMod.LOGGER.failure!=null,"pool lookup failure keeps its stack");
System.out.println("PASS actual forceTeleportTo: "+n+" checks; VS runtime remains pending");}}
'''
def extract(s):
 a=s.index('    public static void forceTeleportTo(');b=s.index('\n    public static void setShipStatic',a);return s[a:b]
def run(s):
 with tempfile.TemporaryDirectory(prefix='taov-teleport-') as tmp:
  p=Path(tmp);entries=dict(STUBS);entries['com/yourname/radaraddon/arena/Probe.java']=PREFIX+extract(s)+MAIN;files=[]
  for name,body in entries.items():
   f=p/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(body,encoding='utf-8');files.append(str(f))
  c=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(p/'out'),*files],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  return subprocess.run([shutil.which('java'),'-cp',str(p/'out'),'com.yourname.radaraddon.arena.Probe'],capture_output=True,text=True)
if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('--baseline',action='store_true');args=parser.parse_args()
 s=(ROOT/REL).read_text(encoding='utf-8')
 if args.baseline:s=subprocess.check_output(['git','show','c34668f01:'+REL],cwd=ROOT).decode('utf-8')
 r=run(s)
 if args.baseline:
  if r.returncode==0:raise RuntimeError('Baseline unexpectedly passed')
  if 'must use one canonical VS facade' not in r.stderr:raise RuntimeError('Unexpected baseline failure: '+r.stderr)
  print('Baseline reproduced raw fallback instead of canonical pose facade')
 else:
  print(r.stdout,end='');print(r.stderr,end='');raise SystemExit(r.returncode)
