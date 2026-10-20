"""Production contact/sweep/snapshot logic with finite geometry and Minecraft boundary doubles.
No claim of a live VS server test. --demo proves the former sweep chord misses a crossed hull.
"""
import argparse
import subprocess
import tempfile
from pathlib import Path
from test_weapon_destruction import STUBS as DESTRUCTION, tool
from test_fleet_flight import STUBS as FLIGHT

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
P = "com/yourname/radaraddon/"
STUBS = {k: DESTRUCTION[k] for k in (
    "net/minecraft/core/BlockPos.java", "net/minecraft/core/Direction.java",
    "net/minecraft/world/phys/AABB.java")}
STUBS["net/minecraft/world/phys/Vec3.java"] = FLIGHT["net/minecraft/world/phys/Vec3.java"].replace(
    "public double distanceTo(Vec3 v)", "public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();} public double distanceTo(Vec3 v)")
STUBS.update({
    "javax/annotation/Nullable.java": "package javax.annotation;public @interface Nullable{}",
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
public class Level {public boolean isClientSide(){return !(this instanceof net.minecraft.server.level.ServerLevel);}public net.minecraft.world.level.chunk.ChunkSource getChunkSource(){return new net.minecraft.world.level.chunk.ChunkSource();}}""",
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {public long getGameTime(){return 100;}}""",
    "net/minecraft/world/level/chunk/ChunkSource.java": """package net.minecraft.world.level.chunk;
public class ChunkSource {public Chunk getChunkNow(int x,int z){return new Chunk();}}""",
    "net/minecraft/world/level/chunk/Chunk.java": """package net.minecraft.world.level.chunk;
public class Chunk {public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return new net.minecraft.world.level.block.state.BlockState();}}""",
    "net/minecraft/world/level/block/state/BlockState.java": """package net.minecraft.world.level.block.state;
public class BlockState {public BlockState getCollisionShape(Object l,Object p){return this;}public boolean isEmpty(){return false;}}""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.Level;
public class Entity {
 public double xo,yo,zo;public boolean alive=true,armed=true,managed=false,own=false;
 public Level level=new net.minecraft.server.level.ServerLevel();public Vec3 pos=Vec3.ZERO,vel=Vec3.ZERO;
 public Level level(){return level;}public boolean isAlive(){return alive;}public Vec3 position(){return pos;}
 public Vec3 getDeltaMovement(){return vel;}public void setPos(double x,double y,double z){pos=new Vec3(x,y,z);}
 public double getX(){return pos.x;}public double getY(){return pos.y;}public double getZ(){return pos.z;}public void discard(){alive=false;}
}""",
    "net/minecraft/world/entity/projectile/AbstractArrow.java": """package net.minecraft.world.entity.projectile;
public class AbstractArrow extends net.minecraft.world.entity.Entity {public boolean inGround;
public void tick(){pos=pos.add(vel);}}""",
    "net/minecraft/world/phys/HitResult.java": """package net.minecraft.world.phys;
public class HitResult {public enum Type {MISS,BLOCK,ENTITY} public Type getType(){return Type.BLOCK;}
public Vec3 getLocation(){return Vec3.ZERO;}}""",
    "net/minecraft/world/phys/BlockHitResult.java": """package net.minecraft.world.phys;
import net.minecraft.core.*;public class BlockHitResult extends HitResult{
public BlockHitResult(Vec3 v,Direction d,BlockPos p,boolean b){} public BlockPos getBlockPos(){return new BlockPos(0,0,0);}
public static BlockHitResult miss(Vec3 v,Direction d,BlockPos p){return new BlockHitResult(v,d,p,false);}}""",
    "net/minecraft/world/phys/EntityHitResult.java": """package net.minecraft.world.phys;
public class EntityHitResult extends HitResult {public net.minecraft.world.entity.Entity getEntity(){return new net.minecraft.world.entity.Entity();}}""",
    P+"BreadMissileVsSafety.java": """package com.yourname.radaraddon;import net.minecraft.world.entity.Entity;
public class BreadMissileVsSafety {public static boolean isArmed(Entity e){return e.armed;}
public static long launchShipId(Entity e){return 99;}public static boolean isOwnShipBlast(Entity e,Object p){return e.own;}
public static boolean skipLaunchInGround(Entity e){return false;}}""",
    P+"munition/runtime/MunitionRuntime.java": """package com.yourname.radaraddon.munition.runtime;
public class MunitionRuntime {public static boolean managed(net.minecraft.world.entity.Entity e){return e.managed;}}""",
    P+"flight/MunitionKinematics.java": """package com.yourname.radaraddon.flight;
public class MunitionKinematics {public static net.minecraft.world.phys.Vec3 worldPos(net.minecraft.world.entity.Entity e){return e.position();}
public static net.minecraft.world.phys.Vec3 worldDelta(net.minecraft.world.entity.Entity e){return e.getDeltaMovement();}}""",
    P+"bread/BombFallAudio.java": "package com.yourname.radaraddon.bread;public class BombFallAudio{public static void tick(Object e){}}",
    P+"bread/procedures/CruisemissiletrailProcedure.java": """package com.yourname.radaraddon.bread.procedures;
public class CruisemissiletrailProcedure{public static int calls;public static void execute(Object l,double x,double y,double z,Object e){calls++;}}""",
    P+"bread/procedures/BombexplodeProcedure.java": """package com.yourname.radaraddon.bread.procedures;
public class BombexplodeProcedure {public static int calls;public static void execute(Object l,double x,double y,double z,net.minecraft.world.entity.Entity e){calls++;e.alive=false;}}""",
    P+"destruction/ImpactSnapshots.java": """package com.yourname.radaraddon.destruction;
public class ImpactSnapshots {public static ImpactSnapshot last;public static void putRuntime(Object e,ImpactSnapshot s){last=s;}}""",
    P+"vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;
public class VsPhysics {public static Object shipAt(Object l,net.minecraft.core.BlockPos p){return p.getX()>1000000?new Object():null;}
public static Vec3 pointToLocal(Object s,Vec3 p,boolean b){return p.add(28000000,0,0);}}""",
    P+"vs2/VS2ReflectionHelper.java": """package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.*;
public class VS2ReflectionHelper {
public static Object getLoadedShipById(Object l,long id){return new Object();}
public static Vec3 worldPosToShipyard(Object s,double x,double y,double z){return new Vec3(x+28000000,y,z);}
public static boolean isLiveMinecraftLevel(Object l){return true;}
public static Object getShipManagingPos(Object l,Object p){return null;}
public static long getShipId(Object s){return 7;}public static AABB getShipAABB(Object s){return null;}}""",
    P+"vs2/WorldShipRayClip.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*;import net.minecraft.core.*;import com.yourname.radaraddon.destruction.ImpactGeometry;
public class WorldShipRayClip {
public static int calls;public static long skip;public static int bx=2,by=0,bz=0;public static boolean empty=false,world=false;
public static WorldShipRayHit clip(Object l,Vec3 a,Vec3 b,long id){skip=id;return clipShip(l,7,a,b);}
public static WorldShipRayHit clipShip(Object l,long id,Vec3 a,Vec3 b){
 calls++;var face=empty?null:ImpactGeometry.segmentEntry(a,b,bx,by,bz);
 if(face==null)return new WorldShipRayHit(b,WorldShipRayKind.MISS,0,null);
 return new WorldShipRayHit(face.point(),world?WorldShipRayKind.BLOCK:WorldShipRayKind.SHIP,world?0:7,
 new BlockPos(world?bx:bx+28000000,by,bz));
}}""",
    P+"vs2/ShipAimAnchor.java": """package com.yourname.radaraddon.vs2;import net.minecraft.world.phys.Vec3;
public class ShipAimAnchor {public static Vec3 aim;public static ShipAimAnchor load(Object e,long id){return aim==null?null:new ShipAimAnchor();}
public Vec3 world(Object l){return aim;}public boolean isCollisionVoxel(Object l){return true;}}""",
    P+"munitions/WeaponSolids.java": "package com.yourname.radaraddon.munitions;public class WeaponSolids{public static boolean passesThrough(Object s){return false;}}",
    P+"ordnance/OrdinanceKind.java": "package com.yourname.radaraddon.ordnance;public enum OrdinanceKind {NOSE_AP}",
    P+"ordnance/OrdinanceMissileEntity.java": "package com.yourname.radaraddon.ordnance;public class OrdinanceMissileEntity extends net.minecraft.world.entity.Entity{}",
    P+"ordnance/OrdinanceWarhead.java": "package com.yourname.radaraddon.ordnance;public class OrdinanceWarhead{public static OrdinanceKind noseOf(Object e){return OrdinanceKind.NOSE_AP;}}",
})
NAMES = ["guidance/CruiseMissileContact.java", "vs2/ShipAimContact.java", "vs2/WorldShipRayHit.java",
         "vs2/WorldShipRayKind.java", "destruction/ImpactGeometry.java", "destruction/ImpactFace.java",
         "destruction/ImpactSnapshot.java", "destruction/RuntimeImpactFreeze.java"]
HARNESS = """import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.destruction.*;import com.yourname.radaraddon.bread.procedures.*;
import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.*;import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
public class CruiseContactTest {
 static int count;static void check(boolean b,String s){count++;if(!b)throw new AssertionError(s);}
 static Entity e(Vec3 to){Entity e=new Entity();e.pos=to;e.vel=new Vec3(4,0,0);return e;}
 public static void main(String[] args){
  var l=new ServerLevel();var from=new Vec3(0,.5,.5);var to=new Vec3(4,.5,.5);var v=new Vec3(4,0,0);
  // Actual traveled leg crosses a thin hull. Steering then turns the next leg upwards.
  var turn=e(to);turn.xo=0;turn.yo=.5;turn.zo=.5;turn.vel=new Vec3(0,4,0);
  check(ShipAimContact.sweep(l,turn,7)!=null,"crossed thin hull lost by old turn chord");
  WorldShipRayClip.by=2;
  check(ShipAimContact.sweep(l,turn,7)==null,"chord-only voxel is not on either real leg");
  WorldShipRayClip.by=0;ShipAimAnchor.aim=new Vec3(2.5,.5,.5);
  check(ShipAimContact.proximity(l,turn,7,.2),"proximity follows traveled leg");
  ShipAimAnchor.aim=new Vec3(2.5,3,.5);
  check(!ShipAimContact.proximity(l,turn,7,.2),"proximity must not cut across turn");
  var missile=e(to);check(CruiseMissileContact.afterMove(missile,from,v),"untracked armed cruise hits real hull");
  check(!missile.alive&&BombexplodeProcedure.calls==1,"one terminal dispatch");
  check(missile.pos.x==2,"world contact, not shipyard or endpoint");
  check(WorldShipRayClip.skip==99,"launch ship excluded");
  check(ImpactSnapshots.last.velocity().x==4&&ImpactSnapshots.last.face()==Direction.WEST,"incident and face frozen");
  check(ImpactSnapshots.last.blockPos().getX()==28000002,"shipyard block preserved");
  check(ImpactSnapshots.last.contactWorld().x==2,"world event anchor");
  check(!CruiseMissileContact.afterMove(missile,from,v)&&BombexplodeProcedure.calls==1,"dead projectile cannot repeat");
  for(int mode=0;mode<5;mode++){
   var safe=e(to);if(mode==0)safe.armed=false;if(mode==1)safe.managed=true;if(mode==2)safe.alive=false;
   if(mode==3)safe.level=new net.minecraft.world.level.Level();if(mode==4)safe.own=true;
   check(!CruiseMissileContact.afterMove(safe,from,v),"safety gate "+mode);
  }
  check(BombexplodeProcedure.calls==1,"safety gates cannot dispatch warhead");
  WorldShipRayClip.empty=true;check(!CruiseMissileContact.afterMove(e(to),from,v),"empty box does not detonate");
  WorldShipRayClip.empty=false;
  check(!CruiseMissileContact.afterMove(e(new Vec3(1,.5,.5)),from,v),"no future contact before it is traversed");
  check(!CruiseMissileContact.afterMove(e(from),from,v),"zero movement");
  check(!CruiseMissileContact.afterMove(e(to),new Vec3(28000000,0,0),v),"shipyard warp rejected");
  check(!CruiseMissileContact.afterMove(e(to),from,new Vec3(Double.NaN,0,0)),"invalid incident rejected");
  check(!CruiseMissileContact.afterMove(e(new Vec3(Double.POSITIVE_INFINITY,0,0)),from,v),"invalid position rejected");
  WorldShipRayClip.world=true;var ground=e(to);
  check(CruiseMissileContact.afterMove(ground,from,v),"terrain contact");
  check(ImpactSnapshots.last.blockPos().getX()==2&&ImpactSnapshots.last.face()==Direction.WEST,"terrain face not fake UP");
  WorldShipRayClip.world=false;WorldShipRayClip.bx=0;
  var dive=e(new Vec3(.5,-2,.5));var dv=new Vec3(0,-6,0);
  check(CruiseMissileContact.afterMove(dive,new Vec3(.5,4,.5),dv),"high speed deck crossing");
  check(ImpactSnapshots.last.face()==Direction.UP&&ImpactSnapshots.last.velocity().y==-6,"deck entry and downward incident");
  WorldShipRayClip.bx=2;int calls=BombexplodeProcedure.calls;
  var entry=new com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity();entry.pos=from;entry.vel=v;
  entry.tick();
  check(!entry.alive&&BombexplodeProcedure.calls==calls+1,"real entity tick must sweep after vanilla movement");
  check(CruisemissiletrailProcedure.calls==0,"no guidance after terminal contact");
  var fleet=new com.yourname.radaraddon.bread.entity.CruisemissiletansheEntity(){};
  fleet.pos=from;fleet.vel=v;fleet.tick();
  check(fleet.alive&&BombexplodeProcedure.calls==calls+1,"fleet subclass keeps its existing contact owner");
  System.out.println("PASS cruise contact "+count+" (production logic, geometry boundary doubles)");
 }
}"""

def run(mutant=False):
    with tempfile.TemporaryDirectory(prefix="cruise-contact-") as folder:
        dest = Path(folder)
        files = []
        entries = dict(STUBS)
        entity = (SRC/"bread/entity/CruisemissiletansheEntity.java").read_text(encoding="utf-8")
        start = entity.index("\tpublic void tick()")
        brace = entity.index("{", start)
        end, depth = brace+1, 1
        while depth:
            depth += (entity[end] == "{") - (entity[end] == "}")
            end += 1
        tick = entity[start:end]
        if mutant == "hook":
            tick = tick.replace("if (conventional && com.yourname.radaraddon.guidance.CruiseMissileContact.afterMove(this, from, incident)) return;", "")
        entries[P+"bread/entity/CruisemissiletansheEntity.java"] = (
            "package com.yourname.radaraddon.bread.entity;import com.yourname.radaraddon.bread.procedures.CruisemissiletrailProcedure;"
            "public class CruisemissiletansheEntity extends net.minecraft.world.entity.projectile.AbstractArrow {"+tick+"}")
        for name, body in entries.items():
            f = dest / name
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding="utf-8")
            files.append(f)
        for name in NAMES:
            body = (SRC / name).read_text(encoding="utf-8")
            if mutant == "chord" and name == "vs2/ShipAimContact.java":
                body = body.replace("ShipAimContact traveled = raycast(level, shipId, previous, current);\n        return traveled != null ? traveled : raycast(level, shipId, current, next);",
                                    "return raycast(level, shipId, previous, next);")
            f = dest / P / name
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(body, encoding="utf-8")
            files.append(f)
        harness = dest / "CruiseContactTest.java"
        harness.write_text(HARNESS, encoding="utf-8")
        subprocess.run([tool("javac"), "-encoding", "UTF-8", "-d", folder, *map(str, files), str(harness)], check=True)
        result = subprocess.run([tool("java"), "-cp", folder, "CruiseContactTest"], text=True, capture_output=True)
        if mutant:
            expected = "real entity tick must sweep after vanilla movement" if mutant == "hook" else "crossed thin hull lost by old turn chord"
            assert result.returncode and expected in result.stderr, result.stdout + result.stderr
            print("PASS mutant rejected: " + expected)
        else:
            print(result.stdout, end="")
            if result.returncode:
                raise AssertionError(result.stderr)

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--demo", action="store_true")
    args = p.parse_args()
    run()
    if args.demo:
        run("chord")
        run("hook")
