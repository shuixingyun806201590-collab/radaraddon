"""FX-03 legacy blast occlusion. Compiles the real shield, snapshot and clip callers; Minecraft is stubbed.

Acceptance 2's DDA lives in the WorldShipRayClip stub. A second run forces seen() to return 1
and must fail the full-wall assertion. This is not an in-game test.
"""
from pathlib import Path
import os
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')
PKG = Path('com/yourname/radaraddon')

def tool(name):
    for exe in (JDK / (name + '.exe'), Path(os.environ.get('JAVA_HOME', '')) / 'bin' / name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name

PRODUCTION = [
    'destruction/LegacyBlastShield.java',
    'destruction/LegacyBlastAim.java',
    'destruction/ImpactSnapshots.java',
    'destruction/RuntimeImpactFreeze.java',
    'destruction/ImpactSnapshotStore.java',
    'destruction/ImpactSnapshot.java',
    'destruction/ImpactIncident.java',
    'destruction/ImpactGeometry.java',
    'destruction/ImpactFace.java',
    'destruction/ImpactPoint.java',
    'destruction/BlastWorldPoint.java',
    'vs2/ShipyardBand.java',
]

STUBS = {
'com/yourname/radaraddon/destruction/TerminalDiag.java':'package com.yourname.radaraddon.destruction; public class TerminalDiag{public static void note(String key,String text){}}',
'com/yourname/radaraddon/observer/ReplayCombatHooks.java': 'package com.yourname.radaraddon.observer; public class ReplayCombatHooks{public static void hull(Object level,Object round,Object block,Object localFace){}}',
'javax/annotation/Nullable.java': 'package javax.annotation; import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) public @interface Nullable {}',
'com/yourname/radaraddon/RadarAddonMod.java': 'package com.yourname.radaraddon; public class RadarAddonMod {public static final String MOD_ID="radaraddon";}',
'com/yourname/radaraddon/RadarAddonLog.java': 'package com.yourname.radaraddon; public class RadarAddonLog {public static void warn(String s){}}',
'com/yourname/radaraddon/munition/runtime/MunitionRuntime.java': 'package com.yourname.radaraddon.munition.runtime; public class MunitionRuntime {public static boolean managed(Object e){return false;}}',
'net/minecraftforge/fml/common/Mod.java': 'package net.minecraftforge.fml.common; import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) public @interface Mod { @Retention(RetentionPolicy.RUNTIME) @interface EventBusSubscriber { String modid() default ""; } }',
'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api; import java.lang.annotation.*; @Retention(RetentionPolicy.RUNTIME) public @interface SubscribeEvent {}',
'net/minecraftforge/event/server/ServerStoppedEvent.java': 'package net.minecraftforge.event.server; public class ServerStoppedEvent {}',
'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction {
 DOWN(0,-1,0),UP(0,1,0),NORTH(0,0,-1),SOUTH(0,0,1),WEST(-1,0,0),EAST(1,0,0);
 private final int x,y,z; Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getStepX(){return x;} public int getStepY(){return y;} public int getStepZ(){return z;}
}''',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
import net.minecraft.world.phys.Vec3;
public class BlockPos {
 public static final BlockPos ZERO=new BlockPos(0,0,0);
 private final int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public boolean equals(Object o){return o instanceof BlockPos p && x==p.x && y==p.y && z==p.z;}
 public int hashCode(){return (x*31+y)*31+z;}
 public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}
}''',
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
import net.minecraft.core.BlockPos;
public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);}
 public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
 public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}
 public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}
 public double lengthSqr(){return dot(this);}
 public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}
 public Vec3 normalize(){double n=Math.sqrt(lengthSqr());return n<1e-12?ZERO:scale(1/n);}
 public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
}''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB inflate(double r){return new AABB(minX-r,minY-r,minZ-r,maxX+r,maxY+r,maxZ+r);} public boolean contains(Vec3 p){return p.x>=minX&&p.x<=maxX&&p.y>=minY&&p.y<=maxY&&p.z>=minZ&&p.z<=maxZ;}
 public AABB(Vec3 a,Vec3 b){this(Math.min(a.x,b.x),Math.min(a.y,b.y),Math.min(a.z,b.z),Math.max(a.x,b.x),Math.max(a.y,b.y),Math.max(a.z,b.z));}
}''',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState {private final boolean air; public BlockState(boolean air){this.air=air;} public boolean isAir(){return air;}}''',
'net/minecraft/world/level/Level.java': 'package net.minecraft.world.level; public class Level {public boolean isClientSide(){return false;}}',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.state.BlockState;
public class ServerLevel extends net.minecraft.world.level.Level {
 public long time=100; public boolean solidAtOrigin;
 public long getGameTime(){return time;}
 public Source getChunkSource(){return new Source();}
 public BlockState getBlockState(BlockPos p){return new BlockState(!(solidAtOrigin&&p.getX()==0&&p.getY()==0&&p.getZ()==0));}
 public static class Source {public Object getChunkNow(int x,int z){return this;}}
}''',
'net/minecraft/world/phys/HitResult.java': 'package net.minecraft.world.phys; public class HitResult {public enum Type {MISS,BLOCK,ENTITY} public Type getType(){return Type.MISS;}}',
'net/minecraft/world/phys/BlockHitResult.java': '''package net.minecraft.world.phys;
import net.minecraft.core.*; public class BlockHitResult extends HitResult {
 public BlockPos getBlockPos(){return BlockPos.ZERO;} public Vec3 getLocation(){return Vec3.ZERO;} public Direction getDirection(){return Direction.UP;}
}''',
'net/minecraft/world/phys/EntityHitResult.java': 'package net.minecraft.world.phys; public class EntityHitResult extends HitResult {public Vec3 getLocation(){return Vec3.ZERO;}}',
'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
import net.minecraft.world.phys.*; import net.minecraft.world.level.Level;
public class Entity {
 public Vec3 pos=Vec3.ZERO; public AABB box=new AABB(0,0,0,1,2,1);
 public Vec3 position(){return pos;} public Vec3 getDeltaMovement(){return Vec3.ZERO;}
 public AABB getBoundingBox(){return box;} public Level level(){return null;}
}''',
'net/minecraft/world/entity/projectile/Projectile.java': 'package net.minecraft.world.entity.projectile; import net.minecraft.world.entity.Entity; public class Projectile extends Entity {}',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level; import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3;
public class VsPhysics {
 public static net.minecraft.world.phys.AABB localBounds(Object ship){return null;}
 public static boolean isLiveLevel(Level level){return level!=null;}
 public static Object shipAt(Level level, BlockPos pos){return null;}
 public static Vec3 pointToLocal(Object ship, Vec3 p, boolean render){return p;}
 public static Vec3 pointToWorld(Object ship, Vec3 p, boolean render){return p;}
 public static long shipId(Object ship){return 0;}
}''',
'com/yourname/radaraddon/vs2/WorldShipRayHit.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos; import net.minecraft.world.phys.Vec3;
public record WorldShipRayHit(Vec3 location, boolean missed, BlockPos blockPos) {
 public WorldShipRayHit(Vec3 location, boolean missed){this(location, missed, null);}
 public boolean miss(){return missed;}
}''',
'com/yourname/radaraddon/vs2/WorldShipRayClip.java': '''package com.yourname.radaraddon.vs2;
import java.util.*; import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; import net.minecraft.world.phys.Vec3;
/** Test double: grid DDA. A cell in SOLID blocks the ray. The start cell is not a hit. The hit names that first cell. */
public final class WorldShipRayClip {
 public static final Set<String> SOLID=new HashSet<>();
 private WorldShipRayClip(){}
 public static void clear(){SOLID.clear();}
 public static void solid(int x,int y,int z){SOLID.add(x+","+y+","+z);}
 public static WorldShipRayHit clip(Level level, Vec3 from, Vec3 to, long skipShipId){
  if(from==null||to==null) return new WorldShipRayHit(to, true);
  BlockPos cell=firstSolid(from,to);
  return cell==null ? new WorldShipRayHit(to, true) : new WorldShipRayHit(to, false, cell);
 }
 static BlockPos firstSolid(Vec3 from, Vec3 to){
  double dx=to.x-from.x, dy=to.y-from.y, dz=to.z-from.z;
  int x=(int)Math.floor(from.x), y=(int)Math.floor(from.y), z=(int)Math.floor(from.z);
  int stepX=dx>0?1:dx<0?-1:0, stepY=dy>0?1:dy<0?-1:0, stepZ=dz>0?1:dz<0?-1:0;
  double tMaxX=next(from.x,dx,stepX), tMaxY=next(from.y,dy,stepY), tMaxZ=next(from.z,dz,stepZ);
  double tDeltaX=stepX==0?Double.POSITIVE_INFINITY:Math.abs(1.0/dx);
  double tDeltaY=stepY==0?Double.POSITIVE_INFINITY:Math.abs(1.0/dy);
  double tDeltaZ=stepZ==0?Double.POSITIVE_INFINITY:Math.abs(1.0/dz);
  for(int i=0;i<64;i++){
   if(tMaxX<tMaxY){
    if(tMaxX<tMaxZ){ if(tMaxX>1) return null; x+=stepX; tMaxX+=tDeltaX; }
    else { if(tMaxZ>1) return null; z+=stepZ; tMaxZ+=tDeltaZ; }
   }else if(tMaxY<tMaxZ){ if(tMaxY>1) return null; y+=stepY; tMaxY+=tDeltaY; }
   else { if(tMaxZ>1) return null; z+=stepZ; tMaxZ+=tDeltaZ; }
   if(SOLID.contains(x+","+y+","+z)) return new BlockPos(x,y,z);
  }
  return null;
 }
 static double next(double o,double d,int step){
  if(step==0||d==0) return Double.POSITIVE_INFINITY;
  double floor=Math.floor(o);
  double dist=step>0?(floor+1-o):(o-floor);
  if(dist==0) dist=1;
  return dist/Math.abs(d);
 }
}''',
}

HARNESS = r'''package com.yourname.radaraddon.destruction;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
public class LegacyBlastShieldTest {
 static int checks;
 static void check(boolean yes, String message){ if(!yes) throw new AssertionError(message); checks++; }
 static boolean near(Vec3 a, double x, double y, double z){
  return a!=null && Math.abs(a.x-x)<1e-6 && Math.abs(a.y-y)<1e-6 && Math.abs(a.z-z)<1e-6;
 }
 static void samples(){
  double[] a=LegacyBlastShield.samples(0,0,0, .6,1.95,.6);
  double[] b=LegacyBlastShield.samples(0,0,0, 1,1,1);
  double[] c=LegacyBlastShield.samples(0,0,0, 1.4,2.7,1.4);
  double[] big=LegacyBlastShield.samples(0,0,0, 10,10,10);
  check(a.length==12*3, "0.6x1.95x0.6 -> 12, got "+(a.length/3));
  check(b.length==8*3, "1x1x1 -> 8, got "+(b.length/3));
  check(c.length==27*3, "1.4x2.7x1.4 -> 27, got "+(c.length/3));
  check(big.length==27*3, "clamp stays at 27, got "+(big.length/3));
  assertInset(a, 0,0,0, .6,1.95,.6);
  assertInset(b, 0,0,0, 1,1,1);
  assertInset(c, 0,0,0, 1.4,2.7,1.4);
  check(LegacyBlastShield.scale(40, 0f)==0, "scale(40,0)");
  check(LegacyBlastShield.scale(40, -1f)==0, "scale(40,-1)");
  check(LegacyBlastShield.scale(40, .5f)==20, "scale(40,.5)="+LegacyBlastShield.scale(40,.5f));
  check(LegacyBlastShield.scale(40, 1f)==40, "scale(40,1)");
 }
 static void assertInset(double[] pts, double x0,double y0,double z0, double x1,double y1,double z1){
  double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
  for(int i=0;i<pts.length;i+=3){
   double x=pts[i], y=pts[i+1], z=pts[i+2];
   check(x>x0 && x<x1 && y>y0 && y<y1 && z>z0 && z<z1, "sample outside the box "+x+","+y+","+z);
   minX=Math.min(minX,x); minY=Math.min(minY,y); minZ=Math.min(minZ,z);
   maxX=Math.max(maxX,x); maxY=Math.max(maxY,y); maxZ=Math.max(maxZ,z);
  }
  check(Math.abs(minX-(x0+.05))<1e-9 && Math.abs(maxX-(x1-.05))<1e-9, "x inset "+minX+".."+maxX);
  check(Math.abs(minY-(y0+.05))<1e-9 && Math.abs(maxY-(y1-.05))<1e-9, "y inset "+minY+".."+maxY);
  check(Math.abs(minZ-(z0+.05))<1e-9 && Math.abs(maxZ-(z1-.05))<1e-9, "z inset "+minZ+".."+maxZ);
 }
 static void occlusion(){
  Entity e=new Entity(); e.box=new AABB(0,0,0, .6,1.95,.6);
  ServerLevel level=new ServerLevel();
  Vec3 center=new Vec3(4, .9, .3);
  WorldShipRayClip.clear();
  float open=LegacyBlastShield.seen(level, center, e);
  for(int y=-1;y<=4;y++) for(int z=-1;z<=2;z++) WorldShipRayClip.solid(2,y,z);
  float wall=LegacyBlastShield.seen(level, center, e);
  WorldShipRayClip.clear();
  for(int z=-1;z<=2;z++) WorldShipRayClip.solid(2,0,z);
  float half=LegacyBlastShield.seen(level, center, e);
  System.out.println("seen open="+open+" fullWall="+wall+" lowerWall="+half);
  check(open==1f, "no wall -> 1, got "+open);
  check(wall==0f, "full wall -> 0, got "+wall);
  check(half>0f && half<1f, "lower wall -> between 0 and 1, got "+half);
 }
 static void blockStillThere(){
  Entity e=new Entity(); e.box=new AABB(4,64,0, 4.6,65.95,.6);
  ServerLevel level=new ServerLevel();
  WorldShipRayClip.clear();
  WorldShipRayClip.solid(0,64,0);
  LegacyBlastAim aim=LegacyBlastShield.centerOfBlock(level, 0, 64, 0);
  check(aim!=null && near(aim.point(), .5, 64.5, .5), "block center is the world centre of the cell");
  check(aim.ignore()!=null && aim.ignore().equals(new BlockPos(0,64,0)), "ignore cell is the block itself");
  float open=LegacyBlastShield.seen(level, aim.point(), e, aim.ignore());
  float bare=LegacyBlastShield.seen(level, aim.point(), e);
  System.out.println("block still there open="+open+" withoutIgnore="+bare);
  check(open>0f, "block still there, open entity seen="+open);
  check(bare==0f, "same block without the ignore cell hides everyone, got "+bare);
  for(int y=63;y<=67;y++) for(int z=-1;z<=2;z++) WorldShipRayClip.solid(2,y,z);
  float wall=LegacyBlastShield.seen(level, aim.point(), e, aim.ignore());
  System.out.println("block still there wall="+wall);
  check(wall==0f, "wall between the block and the entity seen="+wall);
  WorldShipRayClip.clear();
 }
 static void snapshots(){
  ServerLevel level=new ServerLevel(); level.time=100; level.solidAtOrigin=false;
  Entity e=new Entity(); e.pos=new Vec3(-2,.5,.5);
  ImpactSnapshots.putRuntime(e, RuntimeImpactFreeze.freeze(level, new Vec3(1,0,0), new Vec3(-2,.5,.5), new Vec3(2,.5,.5),
   new WorldShipRayHit(new Vec3(0,.5,.5), false, new BlockPos(0,0,0)), level.getGameTime()));
  ImpactSnapshot snap=ImpactSnapshots.peek(e, 100);
  check(snap!=null && snap.face()==net.minecraft.core.Direction.WEST, "snapshot face "+(snap==null?null:snap.face()));
  Vec3 incident=ImpactIncident.center(snap, new Vec3(0,0,0));
  Vec3 got=LegacyBlastShield.center(level, e, 0,0,0);
  System.out.println("face center="+got.x+","+got.y+","+got.z+" incident="+incident.x+","+incident.y+","+incident.z);
  check(near(got, -.25,.5,.5) && near(incident, -.25,.5,.5), "face standoff 0.25 matches ImpactIncident.center");
  ImpactSnapshot peeked=ImpactSnapshots.peek(e, 100);
  ImpactSnapshot taken=ImpactSnapshots.take(e, 100);
  check(peeked!=null && taken==peeked, "peek does not remove; take still returns it");
  check(ImpactSnapshots.take(e, 100)==null, "take still returns only once");
  check(ImpactSnapshots.peek(e, 100)==taken, "same tick after take, peek still returns that snapshot");
  Vec3 after=LegacyBlastShield.center(level, e, 0,0,0);
  check(near(after, -.25,.5,.5), "center() still reads the taken snapshot this tick");
  check(ImpactSnapshots.peek(e, 103)==null, "3 ticks later peek is null");
  Entity stale=new Entity();
  level.time=100;
  ImpactSnapshots.putRuntime(stale, RuntimeImpactFreeze.freeze(level, new Vec3(0,-1,0), new Vec3(.5,3,.5), new Vec3(.5,-1,.5),
   new WorldShipRayHit(new Vec3(.5,1,.5), false, new BlockPos(0,0,0)), level.getGameTime()));
  check(ImpactSnapshots.peek(stale, 103)==null, "expired peek returns null");
  check(ImpactSnapshots.take(stale, 100)!=null, "the expired peek did not delete it");
  Entity plain=new Entity(); plain.pos=new Vec3(.5,5,.5);
  level.solidAtOrigin=true; level.time=100;
  Vec3 refined=ImpactPoint.refine(level, plain, new Vec3(0,0,0));
  Vec3 shield=LegacyBlastShield.center(level, plain, 0,0,0);
  Vec3 world=BlastWorldPoint.worldOrNull(level, refined);
  System.out.println("refine="+refined.x+","+refined.y+","+refined.z+" shield="+shield.x+","+shield.y+","+shield.z);
  check(shield!=null && world!=null && Math.abs(shield.x-world.x)<1e-9 && Math.abs(shield.y-world.y)<1e-9 && Math.abs(shield.z-world.z)<1e-9,
   "integer corner with no snapshot matches refine then worldOrNull");
  check(!(shield.x==0 && shield.y==0 && shield.z==0), "refine actually left the integer corner");
 }
 public static void main(String[] args){
  samples(); occlusion(); blockStillThere(); snapshots();
  System.out.println("PASS "+checks+" legacy blast shield assertions");
 }
}
'''

# method signature needle, worldOrNull argument, substrings that must survive
LOOPS = [
('bread/procedures/BombexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['TaovHeBlast.bombHurtRadius(he);', 'TaovHeBlast.bombHurt(he);', 'inflate(hurtR)', 'hurt * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 100']),
('bread/procedures/LittleBombexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['bombHurtRadius(he)', 'bombHurt(he)', '_setval = 60']),
('bread/procedures/MediumBombexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['inflate(hurtR)', 'scale(hurt, s)', '_setval = 100']),
('bread/procedures/GlideBombexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['inflate(10.5)', 'scale(35, s)', 'camera_shake_time = 100']),
('bread/procedures/FarMissileexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['radius = 14;', 'inflate(radius)', '55 * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 50']),
('bread/procedures/CloseMissileexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['CloseBurstProfile.of(immediatesourceentity.getPersistentData())', 'inflate(burst.radius)', 'burst.damageAt(', 'scale(damage, s)', '_setval = burst.shakeTicks']),
('bread/procedures/MissileexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['radius = 10;', 'inflate(radius)', '28 * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 60']),
('bread/procedures/Missile2explodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['radius = 10.5;', 'inflate(radius)', '24 * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 60']),
('bread/procedures/Antitankmissile1explodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['inflate(17 / 2d)', 'rcws ? 48 : 35', '_setval = 60']),
('bread/procedures/Rocket_explodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['radius = 8.5;', 'inflate(radius)', '18 * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 60']),
('bread/procedures/FarRocketexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['radius = 20.5;', 'inflate(radius)', '26 * LegacyBlastFalloff.factor(', 'scale(damage, s)', '_setval = 60']),
('bread/procedures/MortarammoexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['inflate(19 / 2d)', 'scale(25, s)', '_setval = 60']),
('bread/procedures/MortarfireammoexplodeProcedure.java', 'void execute(', 'new Vec3((x + 0.5), (y + 0.5), (z + 0.5))', ['inflate(15 / 2d)', 'scale(20, s)', 'setSecondsOnFire(15)', 'isCreative', 'swing(InteractionHand.MAIN_HAND, true)', '_setval = 60']),
('bread/procedures/MortarairbursttrailProcedure.java', 'void execute(', 'new Vec3(x, y, z)', ['inflate(24 / 2d)', 'scale(30, s)', 'MobEffects.BLINDNESS', 'MobEffects.HUNGER', 'setAirSupply(0)', 'isCreative']),
('bread/procedures/AgmexplodeProcedure.java', 'void damageNearbyLiving(', 'center', ['Math.min(AgmVsBlastHelper.MAX_RADIUS, 12.0)', 'dmg * (0.35F + 0.65F * falloff)', 'LivingEntity::isAlive', 'camera_shake_time = 40']),
('bread/procedures/GroundMissileexplodeProcedure.java', 'void damageNearbyLiving(', 'center', ['dmg * (0.35F + 0.65F * falloff)', 'LivingEntity::isAlive', 'camera_shake_time = 80']),
('bread/procedures/Agm2explodeProcedure.java', 'void damageConeEntities(', 'origin', ['CONE_LENGTH + 1.0', 'EDGE_DAMAGE + (CORE_DAMAGE - EDGE_DAMAGE) * t * (float) align', 'LivingEntity::isAlive', 'camera_shake_time = 45']),
('munitions/EarthPenetratorOps.java', 'public static void hurtLiving(', 'center', ['inflate(radius)', 'damage * (0.35F + 0.65F * falloff)', 'LivingEntity::isAlive']),
('torpedo/TorpedoOps.java', 'void hurtLiving(', 'center', ['double r = 10.0', 'dmg * (0.4F + 0.6F * falloff)', 'LivingEntity::isAlive', 'camera_shake_time = 50']),
]
EFFECTS = ('setSecondsOnFire', 'setAirSupply', 'MobEffects.BLINDNESS', 'MobEffects.HUNGER')

def method_body(text, needle):
    start = text.find(needle)
    if start < 0:
        raise AssertionError('missing ' + needle)
    brace = text.find('{', start)
    depth = 0
    for i in range(brace, len(text)):
        if text[i] == '{':
            depth += 1
        elif text[i] == '}':
            depth -= 1
            if depth == 0:
                return text[brace:i + 1], brace
    raise AssertionError('unbalanced ' + needle)

def enclosing_ifs(text, index):
    depth = 0
    found = []
    i = index
    while i >= 0:
        ch = text[i]
        if ch == '}':
            depth += 1
        elif ch == '{':
            if depth == 0:
                j = i - 1
                while j >= 0 and text[j].isspace():
                    j -= 1
                if j >= 0 and text[j] == ')':
                    k = j
                    d = 0
                    while k >= 0:
                        if text[k] == ')':
                            d += 1
                        elif text[k] == '(':
                            d -= 1
                            if d == 0:
                                break
                        k -= 1
                    found.append(text[k:j + 1])
            else:
                depth -= 1
        i -= 1
    return found

def call_args(text, open_paren):
    depth = 0
    args = []
    start = open_paren + 1
    i = start
    while i < len(text):
        ch = text[i]
        if ch == '(':
            depth += 1
        elif ch == ')':
            if depth == 0:
                args.append(text[start:i].strip())
                return args
            depth -= 1
        elif ch == ',' and depth == 0:
            args.append(text[start:i].strip())
            start = i + 1
        i += 1
    raise AssertionError('unclosed call')

def line_of(text, index):
    return text.count('\n', 0, index) + 1

def source_contract():
    rows = []
    profile = (SRC / 'com/yourname/radaraddon/bread/procedures/CloseBurstProfile.java').read_text(encoding='utf-8')
    for piece in ('STANDARD(16f, 12, 45, 60)', 'PORTABLE(2.5f, 7.5, 32, 18)', 'getBoolean(ManpadsLauncherOps.NBT_MANPADS) ? PORTABLE : STANDARD',
                  'LegacyBlastFalloff.factor(distance, radius)', 'LegacyBlastFalloff.factor(distance, radius, 0)'):
        if piece not in profile:
            raise AssertionError('burst profile lost ' + piece)
    for rel, needle, center_expr, must in LOOPS:
        path = SRC / 'com/yourname/radaraddon' / rel
        text = path.read_text(encoding='utf-8')
        body, body_at = method_body(text, needle)
        if 'LegacyBlastShield.seen' not in body:
            raise AssertionError(rel + ' does not call seen')
        seen_at = text.find('LegacyBlastShield.seen', body_at)
        calls = list(re.finditer(r'\.(?:hurt|hurtWithSource)\s*(?=\()', body))
        if not calls:
            raise AssertionError(rel + ' has no hurt')
        scale_line = None
        for call in calls:
            args = call_args(body, call.end())
            if not any('LegacyBlastShield.scale' in a for a in args):
                raise AssertionError(rel + ' hurt skips scale: ' + ' | '.join(args))
            scale_line = line_of(text, body_at + call.start())
        if rel.endswith('EarthPenetratorOps.java') and 'hurtLiving(sl, source, center, ENTITY_DAMAGE, ENTITY_RADIUS)' not in text:
            raise AssertionError('penetrator wrapper lost its damage/radius')
        wrapped = 'BlastWorldPoint.worldOrNull'
        w = body.find(wrapped)
        if w < 0:
            raise AssertionError(rel + ' missing worldOrNull')
        paren = body.find('(', w)
        args = call_args(body, paren)
        if len(args) != 2:
            raise AssertionError(rel + ' worldOrNull args ' + str(args))
        if ' '.join(args[1].split()) != center_expr:
            raise AssertionError(rel + ' box center is not the original expression: ' + args[1])
        for piece in must:
            if piece not in body:
                raise AssertionError(rel + ' lost `' + piece + '`')
        if any('LegacyBlastFalloff.factor(' in piece or 'burst.damageAt(' in piece for piece in must):
            if 'Math.sqrt(entityiterator.getBoundingBox().distanceToSqr(_center))' not in body:
                raise AssertionError(rel + ' falloff must use the nearest point on the target')
            if 'if (!(damage > 0)) continue;' not in body[:body.index('LegacyBlastShield.seen')]:
                raise AssertionError(rel + ' must skip out-of-range targets before tracing cover')
        for effect in EFFECTS:
            pos = 0
            while True:
                at = body.find(effect, pos)
                if at < 0:
                    break
                ifs = enclosing_ifs(body, at)
                if not any('s > 0' in cond for cond in ifs):
                    raise AssertionError(rel + ' ' + effect + ' is outside s>0: ' + ' / '.join(ifs))
                pos = at + len(effect)
        if 'camera_shake' in body:
            at = body.find('camera_shake')
            ifs = enclosing_ifs(body, at)
            if any('s > 0' in cond for cond in ifs):
                raise AssertionError(rel + ' camera shake was gated by seen')
        rows.append((rel, line_of(text, seen_at), scale_line))
    procedures = SRC / 'com/yourname/radaraddon/bread/procedures'
    for entry, by_hit in [('explosion', 'false'), ('hit', 'true')]:
        wrapper = (procedures / f'FireBombexplodeby{entry}Procedure.java').read_text(encoding='utf-8')
        if f'FireBombCookoff.trigger(world, x, y, z, cause, {by_hit})' not in wrapper or '.explode(' in wrapper:
            raise AssertionError('unguarded cookoff: ' + entry)
    cookoff = (procedures / 'FireBombCookoff.java').read_text(encoding='utf-8')
    if cookoff.count('WeaponDestruction.withEntityDamage(') != 1 or '.hurt(' in cookoff or '.explode(' in cookoff:
        raise AssertionError('cookoff must deal damage only once through the guarded pipeline')
    for token in ['BlastWorldPoint.worldOrNull(', 'LegacyBlastShield.seen(level, at, target, pos) > 0f',
                  'target.setSecondsOnFire(30)', 'roll < 0.3', 'camera_shake_time = 100']:
        if token not in cookoff:
            raise AssertionError('cookoff lost ' + token)
    print(f'source contract: {len(rows)} loops call seen and scale, two guarded cookoff entries')
    for rel, seen_line, hurt_line in rows:
        print(f'  {rel}:{seen_line} seen  hurt:{hurt_line}')
    return len(rows)

def compile_and_run(root, out, shield_text=None):
    for name, source in STUBS.items():
        p = root / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(source, encoding='utf-8')
    package = root / 'com/yourname/radaraddon'
    for rel in PRODUCTION:
        dest = package / rel
        dest.parent.mkdir(parents=True, exist_ok=True)
        text = (SRC / 'com/yourname/radaraddon' / rel).read_text(encoding='utf-8')
        if shield_text is not None and rel.endswith('LegacyBlastShield.java'):
            text = shield_text
        dest.write_text(text, encoding='utf-8')
    harness = package / 'destruction/LegacyBlastShieldTest.java'
    harness.write_text(HARNESS, encoding='utf-8')
    sources = [str(p) for p in root.rglob('*.java')]
    subprocess.run([tool('javac'), '-encoding', 'UTF-8', '-d', str(out), *sources], check=True)
    return subprocess.run([tool('java'), '-Xmx512m', '-cp', str(out), 'com.yourname.radaraddon.destruction.LegacyBlastShieldTest'],
                          capture_output=True, text=True, encoding='utf-8')

def main():
    n = source_contract()
    if n != 19:
        raise SystemExit('expected 19 loops, got ' + str(n))
    with tempfile.TemporaryDirectory(prefix='radar-fx03-') as tmp:
        root = Path(tmp)
        out = root / 'out'
        real = compile_and_run(root / 'real', out)
        print(real.stdout, end='' if real.stdout.endswith('\n') or not real.stdout else '\n')
        if real.returncode != 0:
            print(real.stderr)
            raise SystemExit(real.returncode)
        shield = (SRC / 'com/yourname/radaraddon/destruction/LegacyBlastShield.java').read_text(encoding='utf-8')
        needle = 'return visible / (float) n;'
        if shield.count(needle) != 1:
            raise SystemExit('demo could not find the seen return')
        forced = shield.replace(needle, 'return 1f;', 1)
        demo = compile_and_run(root / 'demo', root / 'demo-out', forced)
        print('--- demo: seen() forced to return 1 ---')
        print(demo.stdout, end='' if demo.stdout.endswith('\n') or not demo.stdout else '\n')
        print(demo.stderr, end='' if demo.stderr.endswith('\n') or not demo.stderr else '\n')
        blob = demo.stdout + demo.stderr
        if demo.returncode == 0 or 'full wall -> 0' not in blob:
            raise SystemExit('demo did not fail the full-wall assertion')
        print('DEMO failed the full-wall assertion, as required')

if __name__ == '__main__':
    main()
