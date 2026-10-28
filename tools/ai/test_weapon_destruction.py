"""Run the actual Java ray job and NBT checkpoint codec against finite voxel-world doubles.
This does NOT certify Forge/CBC/VS integration or game performance.
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
from test_munition_runtime import STUBS as BASE

ROOT = Path(__file__).resolve().parents[2]
JDK = Path('C:/Program Files/BellSoft/LibericaJDK-17/bin')

def tool(name):
    """Windows dev box keeps its pinned JDK; elsewhere use JAVA_HOME or PATH."""
    for exe in (JDK/(name+'.exe'), Path(os.environ.get('JAVA_HOME',''))/'bin'/name):
        if exe.is_file():
            return str(exe)
    return shutil.which(name) or name
STUBS = {k: v for k, v in BASE.items() if k.startswith('net/minecraft/nbt/')}
STUBS.update({
'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
import net.minecraft.core.BlockPos;
public class Vec3 {
 public final double x,y,z; public static final Vec3 ZERO=new Vec3(0,0,0);
 public Vec3(double a,double b,double c){x=a;y=b;z=c;}
 public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);} public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}
 public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);} public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;} public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
 public double lengthSqr(){return dot(this);} public Vec3 normalize(){double n=Math.sqrt(lengthSqr());return n<1e-10?ZERO:scale(1/n);}
 public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.getX()+.5,p.getY()+.5,p.getZ()+.5);}
}''',
'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
import net.minecraft.world.phys.Vec3;
public record BlockPos(int x,int y,int z){
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));}
 public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public long asLong(){return ((long)x&0x3ffffff)<<38|((long)z&0x3ffffff)<<12|((long)y&0xfff);}
 public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
}''',
'com/yourname/radaraddon/vs2/WorldShipRayHit.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;
public record WorldShipRayHit(Vec3 location, WorldShipRayKind kind, long shipId, BlockPos blockPos) {
 public boolean miss(){return kind==WorldShipRayKind.MISS;}
}''',
'com/yourname/radaraddon/vs2/WorldShipRayKind.java': '''package com.yourname.radaraddon.vs2;
public enum WorldShipRayKind {MISS,BLOCK,SHIP}''',
'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction {
 DOWN(0,-1,0),UP(0,1,0),NORTH(0,0,-1),SOUTH(0,0,1),WEST(-1,0,0),EAST(1,0,0);
 private final int x,y,z; Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getStepX(){return x;} public int getStepY(){return y;} public int getStepZ(){return z;}
}''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
import net.minecraft.core.BlockPos;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
 public AABB inflate(double d){return new AABB(minX-d,minY-d,minZ-d,maxX+d,maxY+d,maxZ+d);}
 public boolean contains(Vec3 v){return v.x>=minX&&v.x<maxX&&v.y>=minY&&v.y<maxY&&v.z>=minZ&&v.z<maxZ;}
 public AABB move(BlockPos p){return new AABB(minX+p.getX(),minY+p.getY(),minZ+p.getZ(),maxX+p.getX(),maxY+p.getY(),maxZ+p.getZ());}
}''',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public record BlockState(boolean air){public boolean isAir(){return air;}}''',
'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;
import net.minecraft.world.level.block.state.BlockState;
public class NbtUtils {public static CompoundTag writeBlockState(BlockState s){CompoundTag n=new CompoundTag();n.putBoolean("air",s.isAir());return n;}public static BlockState readBlockState(Object r,CompoundTag n){return new BlockState(n.getBoolean("air"));}}''',
'net/minecraft/core/registries/Registries.java': 'package net.minecraft.core.registries; public class Registries {public static final Object BLOCK=new Object();}',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel {public ServerLevel dimension(){return this;}public String location(){return "test:world";} public ServerLevel registryAccess(){return this;}public Object lookupOrThrow(Object o){return o;}}''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*;import net.minecraft.server.level.ServerLevel;
public class VsPhysics {
 /** Ship drift along local z since the impact (FX-02 moving-ship tests); 0 for every older test. */
 public static double shiftZ;
 public static Vec3 pointToLocal(Object ship,Vec3 p,boolean render){return new Vec3(100+p.y,200-p.x,300+p.z+shiftZ);}
 /** Blocks with x in [80,120) are this test's shipyard. */
 public static Object shipAt(ServerLevel l,net.minecraft.core.BlockPos p){return p.getX()>=80&&p.getX()<120?SHIP:null;}
 static final Object SHIP=new Object();
 public static AABB localBounds(Object s){return new AABB(80,180,280,120,220,320);}
 public static long shipId(Object s){return 1;} public static ServerLevel shipLevel(ServerLevel l,Object s){return l;}
}''',
'it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap.java': '''package it.unimi.dsi.fastutil.longs;
import java.util.HashMap;
public class Long2ObjectOpenHashMap<V> extends HashMap<Long,V> {
 public V get(long k){return super.get(Long.valueOf(k));}
 public V put(long k,V v){return super.put(Long.valueOf(k),v);}
 public V remove(long k){return super.remove(Long.valueOf(k));}
}''',
'com/yourname/radaraddon/destruction/WeaponDestructionService.java': '''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.state.BlockState;
public class WeaponDestructionService {
 private static final DestructionCell EMPTY=new DestructionCell(new DamageCellRef("test:world",0,0),new BlockState(true),0,0,List.of(),false);
 public boolean unknown,layer,rawHardness;public int axis;public double hardness=1,toughness=0;public int depth=7;
 public final Map<DamageCellRef,Integer> damage=new HashMap<>();
 /** Cells committed through the absolute zone (destroyed outright in production). */
 public final Set<DamageCellRef> absolute=new HashSet<>();
 boolean loadedNow(ServerLevel l,DestructionDomain d,BlockPos p){return !unknown;}
 /** OP-01 scenes: explicit voxels, everything else air. {toughness, hardness (<0 = unbreakable), fluid, pre-bored}. */
 public Map<Long,double[]> world;
 DestructionCell sample(ServerLevel level,DestructionJob job,DestructionDomain d,BlockPos p){
  if(unknown)return null;
  var ref=new DamageCellRef(d.dimension,d.shipId,p.asLong());var old=job.cells.get(ref);if(old!=null)return old;
  if(job.wasAir(d,p))return EMPTY;
  if(world!=null){
   double[] v=world.get(p.asLong());
   if(v==null){job.rememberAir(d,p);return EMPTY;}
   var cell=new DestructionCell(ref,new BlockState(false),0,v[1]<0?Double.MAX_VALUE:v[1],List.of(new AABB(0,0,0,1,1,1)),v[2]>0,v[0]);
   cell.bored=v[3]>0;job.cells.put(ref,cell);return cell;
  }
  int front=axis==0?p.getX():axis==1?p.getY():p.getZ();
  int side=axis==0?p.getY():p.getX(); int side2=axis==2?p.getY():p.getZ();
  boolean solid=front>=0&&front<depth&&Math.abs(side)<13&&Math.abs(side2)<13;
  if(!solid){job.rememberAir(d,p);return EMPTY;}
  var cell=new DestructionCell(ref,new BlockState(!solid),0,solid?hardness:0,solid?List.of(layer?new AABB(0,0,0,.125,1,1):new AABB(0,0,0,1,1,1)):List.of(),false,solid?toughness:0);
  if(solid&&toughness>0&&!rawHardness)cell=new DestructionCell(ref,cell.state,0,DestructionMath.blastHardness(hardness,toughness),cell.shape,false,toughness);
  job.cells.put(ref,cell);return cell;
 }
 boolean filterEvents(ServerLevel l,DestructionJob j){return true;}
 /** BLAST-5 air sections: these scenes read every cell through sample(). */
 boolean emptySection(ServerLevel l,DestructionDomain d,int x,int y,int z){return false;}
 /** BLAST-6 edge pass: these scenes have no neighbours to tell. */
 Map<String,Set<Long>> brokenCells(ServerLevel l,DestructionJob j){return Map.of();}
 void settle(ServerLevel l,DestructionCell c,Map<String,Set<Long>> broken){}
 void secondary(ServerLevel l,DestructionJob j){}
 boolean prepareCookoff(ServerLevel l,DestructionJob j){throw new AssertionError("cookoff preparation belongs to live-level integration");}
 boolean resolveDomains(ServerLevel l,DestructionJob j){return false;}
 boolean commit(ServerLevel l,DestructionJob j,DestructionCell c){if(unknown)return false;if(!c.stale){damage.merge(c.ref,(int)c.dose,Integer::sum);if(c.absolute)absolute.add(c.ref);}return true;}
}''',
})

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.world.phys.*;import net.minecraft.server.level.ServerLevel;
public class DestructionTest {
 static int checks;static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static ServerLevel level=new ServerLevel();
 static DestructionJob job(int rays,int axis){
  Vec3 p=axis==0?new Vec3(-.05,.5,.5):axis==1?new Vec3(.5,-.05,.5):new Vec3(.5,.5,-.05);
  var j=new DestructionJob(new DestructionRequest(new UUID(1,2),null,null,17,p,Vec3.ZERO,new WarheadDestructionProfile(10,16,rays,0)),0);
  j.domains.add(DestructionDomain.terrain(level,p));return j;
 }
 static DestructionJob jetJob(double power,double jet){
  Vec3 p=new Vec3(-.25,.5,.5);
  var j=new DestructionJob(new DestructionRequest(new UUID(7,8),null,null,17,p,new Vec3(1,0,0),new WarheadDestructionProfile(power,Math.min(48,power*1.6),1536,0,jet)),0);
  j.domains.add(DestructionDomain.terrain(level,p));return j;
 }
 static DestructionJob coreJetJob(double power,double jet){
  Vec3 p=new Vec3(-.25,.5,.5);
  var j=new DestructionJob(new DestructionRequest(new UUID(9,7),new UUID(5,5),null,17,p,new Vec3(1,0,0),new WarheadDestructionProfile(power,Math.min(48,power*1.6),1536,0,jet)),0);
  j.domains.add(DestructionDomain.terrain(level,p));return j;
 }
 static DestructionJob coreJob(double power,boolean weapon,Vec3 shot){
  Vec3 p=new Vec3(-.25,.5,.5);
  // FX-02: a fixture with a shot line is a projectile travelling along it, so the line is also its incident.
  Vec3 incident=shot==null||shot.lengthSqr()<1e-12?null:shot.normalize();
  var j=new DestructionJob(new DestructionRequest(new UUID(9,9),weapon?new UUID(5,5):null,null,17,p,shot,new WarheadDestructionProfile(power,Math.min(48,power*1.6),1536,0),incident),0);
  j.domains.add(DestructionDomain.terrain(level,p));return j;
 }
 // OP-01 scene: a stack of block layers x=0..n-1 across |y|,|z|<=6, hit from -x at (-.25,.5,.5); air behind.
 static Map<Long,double[]> stack(int layers,double t,int bored){
  Map<Long,double[]> w=new HashMap<>();
  for(int x=0;x<layers;x++)for(int y=-6;y<=6;y++)for(int z=-6;z<=6;z++)w.put(new net.minecraft.core.BlockPos(x,y,z).asLong(),new double[]{t,40,0,x<bored?1:0});
  return w;
 }
 static void put(Map<Long,double[]> w,int x,int y,int z,double t,double hardness,boolean fluid){w.put(new net.minecraft.core.BlockPos(x,y,z).asLong(),new double[]{t,hardness,fluid?1:0,0});}
 static DestructionJob bfJob(double power,boolean source,Vec3 shot,boolean core){
  Vec3 p=new Vec3(-.25,.5,.5);
  // FX-02: a fixture with a shot line is a projectile travelling along it, so the line is also its incident.
  Vec3 incident=shot==null||shot.lengthSqr()<1e-12?null:shot.normalize();
  var j=new DestructionJob(new DestructionRequest(new UUID(11,(long)(power*100)),source?new UUID(5,5):null,null,17,p,shot,new WarheadDestructionProfile(power,Math.min(48,power*1.6),1536,0),incident),0);
  j.domains.add(DestructionDomain.terrain(level,p));if(!core)j.corePending=false;return j;
 }
 /** Step through core and backface only (rays not started). Returns how often the service would have fired the effect. */
 static int runBf(DestructionJob j,WeaponDestructionService s,int maxSteps){
  int fired=0;
  for(int i=0;i<maxSteps&&(j.corePending||j.bfPending);i++){j.step(s,level);if(j.bfFire){j.bfFire=false;fired++;}}
  check(!j.corePending&&!j.bfPending,"backface phase finished");
  return fired;
 }
 /** EW-08 F1 fixture: a power-10 ground blast at (x,0,z) created in the given tick. */
 static DestructionJob blastAt(long id,long tick,double x,double z){
  return new DestructionJob(new DestructionRequest(new UUID(50,id),null,null,id,new Vec3(x,0,z),Vec3.ZERO,WarheadDestructionProfile.he(10)),tick);
 }
 /** The 93fb45e rule, kept only to show R1: it looks at the jobs ahead in the queue and nothing else. */
 static boolean heldBack93(ArrayDeque<DestructionJob> queue,DestructionJob job){
  if(DestructionSchedule.started(job.ray,job.t,job.commits!=null))return false;
  double ar=job.request.profile().radius();Vec3 a=job.request.center();
  for(DestructionJob earlier:queue){
   if(earlier==job)return false;
   double br=earlier.request.profile().radius();Vec3 b=earlier.request.center();
   if(DestructionSchedule.boxesOverlap(a.x,a.y,a.z,ar,b.x,b.y,b.z,br))return true;
  }
  return false;
 }
 /** EW-08 F3: one production blast on the test wall ({total dose, cells with damage >= 10 x hardness}). */
 static double[] f3(double power,int rays,boolean layer){
  var p=WarheadDestructionProfile.he(power);var c=new Vec3(-.05,.5,.5);
  var j=new DestructionJob(new DestructionRequest(new UUID(80,(long)(power*10)),null,null,17,c,Vec3.ZERO,new WarheadDestructionProfile(p.power(),p.radius(),rays,p.directional())),0);
  j.domains.add(DestructionDomain.terrain(level,c));
  var s=new WeaponDestructionService();s.layer=layer;finish(j,s,512,false);
  double dose=j.cells.values().stream().mapToDouble(x->x.dose).sum();
  long broken=s.damage.values().stream().filter(d->d>=10*s.hardness).count();
  return new double[]{dose,broken};
 }
 static double doseAt(DestructionJob j,int x,int y,int z){var c=j.cells.get(new DamageCellRef("test:world",0,new net.minecraft.core.BlockPos(x,y,z).asLong()));return c==null?0:c.dose;}
 static double layerDose(DestructionJob j,int x){double d=0;for(var c:j.cells.values())if(c.ref.pos().getX()==x)d+=c.dose;return d;}
 /** ABS fixture: a sourced p blast at (-.25,.5,.5) with the absolute zone armed, 128 rays. */
 static DestructionJob absJob(double power,DestructionDomain frame){
  Vec3 p=new Vec3(-.25,.5,.5);
  var j=new DestructionJob(new DestructionRequest(new UUID(21,(long)(power*100)),new UUID(5,5),null,17,p,new Vec3(1,0,0),new WarheadDestructionProfile(power,Math.min(48,power*1.6),128,0),new Vec3(1,0,0)),0);
  j.domains.add(frame==null?DestructionDomain.terrain(level,p):frame);j.armAbsolute(DestructionMath.absoluteRadius(power));return j;
 }
 /** Every breakable, non-fluid voxel whose world centre is within r is absolute and committed; nothing else is. */
 static int checkAbsolute(DestructionJob j,WeaponDestructionService s,DestructionDomain frame,long ship,String tag){
  double r=j.absoluteRadius;int inside=0;
  for(var e:s.world.entrySet()){
   var pos=net.minecraft.core.BlockPos.of(e.getKey());
   boolean in=frame.worldOffset(Vec3.atCenterOf(pos)).lengthSqr()<=r*r,breakable=e.getValue()[1]>=0&&e.getValue()[2]==0;
   var cell=j.cells.get(new DamageCellRef("test:world",ship,e.getKey()));
   if(in&&breakable){inside++;check(cell!=null&&cell.absolute&&s.absolute.contains(cell.ref),tag+" every breakable cell inside r is destroyed "+pos);}
   else check(cell==null||!cell.absolute,tag+" nothing outside r, no unbreakable or fluid "+pos);
  }
  return inside;
 }
 static DestructionJob finish(DestructionJob j,WeaponDestructionService s,int quantum,boolean reboot){
  int steps=0;boolean restored=false;
  while(true){for(int i=0;i<quantum;i++){
    if(j.step(s,level))return j;
    if(++steps>3000000)throw new AssertionError("job stuck");
    if(reboot&&!restored&&j.ray>131&&j.t>0){j=DestructionJob.load(j.save(),level);restored=true;}
  }}
 }
 public static void main(String[] args){
  double[] a=new double[3],b=new double[3];double[] moments=new double[3];
  for(int i=0;i<1536;i+=2){DestructionMath.direction(i,1536,17,a);DestructionMath.direction(i+1,1536,17,b);
   check(Math.abs(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]-1)<1e-12,"unit ray");
   for(int k=0;k<3;k++){check(a[k]==-b[k],"paired hemispheres");moments[k]+=a[k]*a[k];}}
  check(Arrays.stream(moments).max().getAsDouble()/Arrays.stream(moments).min().getAsDouble()<1.02,"isotropic second moments");
  check(DestructionMath.deposition(8,1,4,.7,1536)==2*DestructionMath.deposition(8,1,4,.7,3072),"sample energy normalized");
  check(DestructionMath.remaining(8,1,5,1)<DestructionMath.remaining(8,1,1,1),"armor absorbs more");
  check(DestructionMath.deposition(1,1,1,1,1536)==0,"threshold no chip damage");
  var baseline=new WeaponDestructionService();var original=finish(job(1536,0),baseline,512,false);
  check(!original.airSections.isEmpty(),"empty snapshots use compressed section bitsets");
  for(int q:new int[]{1,17,2000}){var s=new WeaponDestructionService();finish(job(1536,0),s,q,false);check(s.damage.equals(baseline.damage),"budget invariant "+q);}
  var saved=new WeaponDestructionService();finish(job(1536,0),saved,31,true);check(saved.damage.equals(baseline.damage),"mid-ray restart invariant");
  var waiting=new WeaponDestructionService();var j=job(1536,0);waiting.unknown=true;
  for(int i=0;i<50;i++)j.step(waiting,level);check(j.ray==0&&j.cells.isEmpty(),"unknown blocks wait without consuming ray");
  waiting.unknown=false;finish(j,waiting,9,false);check(waiting.damage.equals(baseline.damage),"wait then resume invariant");
  var s=new WeaponDestructionService();j=job(1536,0);while(j.commit<10)j.step(s,level);
  j=DestructionJob.load(j.save(),level);finish(j,s,33,false);check(s.damage.equals(baseline.damage),"committed CBC dose never repeated after reload");
  double upper=0,lower=0,front=0,back=0;
  for(var c:original.cells.values()){if(c.ref.pos().getY()>0)upper+=c.dose;if(c.ref.pos().getY()<0)lower+=c.dose;if(c.ref.pos().getX()==0)front+=c.dose;if(c.ref.pos().getX()==6)back+=c.dose;}
  check(upper/lower>.9&&upper/lower<1.1,"no lower hemisphere truncation");check(front>back*2,"front wall shields back wall");
  check(baseline.damage.size()>0,"actual positive wall damage");
  System.out.println("wall dose max="+baseline.damage.values().stream().mapToInt(i->i).max().orElse(0)+" total="+baseline.damage.values().stream().mapToInt(i->i).sum());
  check(baseline.damage.values().stream().filter(d->d>=90).count()>0,"power 10 can breach CBC iron toughness 9, not just paint cracks");
  var finer=new WeaponDestructionService();var fine=finish(job(3072,0),finer,33,false);
  double totalDose=original.cells.values().stream().mapToDouble(c->c.dose).sum(),fineDose=fine.cells.values().stream().mapToDouble(c->c.dose).sum();
  check(fineDose/totalDose>.95&&fineDose/totalDose<1.05,"actual doubled samples do not double blast power");
  for(int axis=1;axis<=2;axis++){var rotated=new WeaponDestructionService();rotated.axis=axis;var r=finish(job(1536,axis),rotated,71,false);
   double total=r.cells.values().stream().mapToDouble(c->c.dose).sum(),base=original.cells.values().stream().mapToDouble(c->c.dose).sum();
   check(total/base>.9&&total/base<1.1,"rotation has no systematic power bias axis "+axis);}
  var hard=new WeaponDestructionService();hard.hardness=5;var h=finish(job(1536,0),hard,128,false);
  check(h.cells.values().stream().mapToDouble(c->c.dose).sum()<original.cells.values().stream().mapToDouble(c->c.dose).sum(),"harder wall not easier to damage");
  // AI hulls are copycat layers (1/8 thick). A block counts as its whole cell, as in vanilla: same dose, same shielding.
  var thin=new WeaponDestructionService();thin.layer=true;var lj=finish(job(1536,0),thin,64,false);
  check(thin.damage.equals(baseline.damage),"thin copycat hull layer damaged and shields like a full block");
  long holes=thin.damage.entrySet().stream().filter(e->e.getKey().pos().getX()==0&&e.getValue()>=60).count();
  check(holes>=9,"blast breaches a toughness-6 copycat hull, not one cell "+holes);
  // Blast trace: silent for an ordinary ground crater, one line naming the stage when a ship is involved.
  check(DestructionTrace.line("a",0,0,0,10,1536,"","",50,0,0,0,30,0,3)==null,"ground blast that broke blocks stays silent");
  check(DestructionTrace.line("a",0,0,0,10,1536,"","",0,0,0,0,0,0,3)==null,"empty air blast stays silent");
  check(DestructionTrace.line("a",0,0,0,10,1536,"","",50,0,0,0,0,0,3).endsWith("below-break"),"dosed but unbroken ground is reported");
  check(DestructionTrace.line("a",0,0,0,10,1536,"","7",0,0,0,0,0,0,101).endsWith("ship-dropped"),"ship that never got a domain");
  check(DestructionTrace.line("a",0,0,0,10,1536,"7","",40,30,40,0,0,0,3).endsWith("all-filtered"),"protection listener removed every cell");
  check(DestructionTrace.line("a",0,0,0,10,1536,"7","",40,30,0,0,10,0,3).endsWith("ship-unbroken"),"ground broke, the ship did not");
  check(DestructionTrace.line("a",0,0,0,10,1536,"7","",40,30,0,0,10,4,3).endsWith("ok"),"ship hit that broke hull");
  var frame=DestructionDomain.ship(level,new Object(),new Vec3(2,3,4));
  Vec3 local=frame.origin.add(frame.vector(new Vec3(5,-2,7))),backVec=frame.worldOffset(local);
  check(backVec.subtract(new Vec3(5,-2,7)).lengthSqr()<1e-12,"frozen rotated ship transform round trip");
  // VS shipyard storage sits near +-2.8e7: a position-derived DDA cell stalled there and threw.
  java.util.Random far=new java.util.Random(5);
  for(int k=0;k<40;k++){
   Vec3 c=new Vec3(-28672000+far.nextDouble()*200,64+far.nextDouble()*10,12288000+far.nextDouble()*200);
   var fj=new DestructionJob(new DestructionRequest(new UUID(3,k),null,null,far.nextLong(),c,Vec3.ZERO,new WarheadDestructionProfile(10,16,1536,0)),0);
   fj.domains.add(DestructionDomain.terrain(level,c));finish(fj,new WeaponDestructionService(),4096,false);check(fj.ray==1536,"far shipyard ray finished "+k);}
  // Impact point: an integer block corner is moved to just outside the face the munition came through.
  Vec3 top=ImpactGeometry.entry(new Vec3(.5,5,.5),0,0,0);
  check(Math.abs(top.x-.5)<1e-9&&Math.abs(top.y-1.25)<1e-9&&Math.abs(top.z-.5)<1e-9,"deck hit blasts above the deck "+top.y);
  Vec3 side=ImpactGeometry.entry(new Vec3(-3,.5,.5),0,0,0);
  check(Math.abs(side.x+.25)<1e-9,"side hit blasts outside the wall "+side.x);
  Vec3 inside=ImpactGeometry.entry(new Vec3(.4,.6,.5),0,0,0);
  check(Math.abs(inside.x-.5)<1e-9&&Math.abs(inside.y-.5)<1e-9,"munition already inside: block centre");
  Vec3 far2=ImpactGeometry.entry(new Vec3(-28672000.5+3,70,12288000.5),-28672000,64,12288000);
  check(far2.y>65&&far2.y<65.3&&far2.x>-28672000&&far2.x<-28671998,"shipyard-scale coordinates: just above the top face "+far2.y);
  // Armour shielding: an intact tough front wall holds the blast; a weak one lets it through as before.
  var open=new WeaponDestructionService();open.toughness=0;var oj=finish(job(1536,0),open,512,false);
  var armour=new WeaponDestructionService();armour.toughness=30;var aj=finish(job(1536,0),armour,512,false);
  check(layerDose(aj,6)<layerDose(oj,6)*.5,"unbroken armour shields the far layer "+layerDose(aj,6)+" vs "+layerDose(oj,6));
  check(aj.cells.values().stream().anyMatch(c->c.ref.pos().getX()==0&&c.dose>0),"the armour face itself still takes the blast");
  // Same attenuation, only toughness differs: the shield rule alone must cut what reaches the back layers.
  var held=new WeaponDestructionService();held.toughness=30;held.rawHardness=true;var hj=finish(job(1536,0),held,512,false);
  check(layerDose(hj,4)<layerDose(oj,4)*.5,"shield rule: intact plates hold the blast "+layerDose(hj,4)+" vs "+layerDose(oj,4));
  var soft=new WeaponDestructionService();soft.toughness=.5;var sj=finish(job(1536,0),soft,512,false);
  check(!DestructionMath.holds(2,DestructionMath.blastHardness(1,.5),.5)&&layerDose(sj,2)>layerDose(aj,2)*3,"breakable soft blocks do not shield "+layerDose(sj,2)+" vs "+layerDose(aj,2));
  check(DestructionMath.holds(2.8,1,9)&&!DestructionMath.holds(2.95,1,9),"iron holds where 48(E-h) is under its break line 90");
  check(!DestructionMath.worthCommit(2,9,false)&&DestructionMath.worthCommit(5,9,false)&&DestructionMath.worthCommit(2,9,true),"sub half-stage blast dose skipped, contact kept");
  // Shaped charge: a 28-point jet holes four toughness-6 cells on its line and the blast reaches past them.
  var plates=new WeaponDestructionService();plates.toughness=6;var pj=finish(jetJob(6,28),plates,512,false);
  long holed=pj.cells.values().stream().filter(c->c.bored).count();
  check(holed==4,"jet holes four plates "+holed);
  for(int x=0;x<4;x++){final int fx=x;check(pj.cells.values().stream().anyMatch(c->c.bored&&c.ref.pos().getX()==fx&&c.ref.pos().getY()==0&&c.ref.pos().getZ()==0&&c.dose>=60),"holed plate breaks at 10T x="+x);}
  var plain=new WeaponDestructionService();plain.toughness=6;var nj=finish(jetJob(6,0),plain,512,false);
  check(nj.cells.values().stream().noneMatch(c->c.bored),"plain HE bores nothing");
  double behindJet=pj.cells.values().stream().filter(c->!c.bored&&c.ref.pos().getX()>=1).mapToDouble(c->c.dose).sum();
  double behindPlain=nj.cells.values().stream().filter(c->c.ref.pos().getX()>=1).mapToDouble(c->c.dose).sum();
  check(behindJet>behindPlain*1.2,"blast goes through the jet hole into the plates behind "+behindJet+" vs "+behindPlain);
  int plainDepth=plain.damage.entrySet().stream().filter(e->e.getValue()>=60).mapToInt(e->e.getKey().pos().getX()).max().orElse(-1);
  int jetDepth=plates.damage.entrySet().stream().filter(e->e.getValue()>=60).mapToInt(e->e.getKey().pos().getX()).max().orElse(-1);
  check(plainDepth<=1,"power-6 plain HE only scabs the face of toughness-6 plating, depth "+plainDepth);
  check(jetDepth>=3,"the jet holes through four plates, depth "+jetDepth);
  // User 2026-10-15: crater radius grows with power (per-ray cap 5T*max(1,(p/18)^2)); budget = rest of a 45 ms tick.
  check(DestructionMath.capRay(1000,9,18)==45,"cap at power 18 is 5T");
  check(DestructionMath.capRay(1000,9,36)==180,"cap at power 36 is 4x");
  check(DestructionMath.capRay(1000,9,6)==45,"small warheads keep the 5T cap");
  var iron18=new WeaponDestructionService();iron18.toughness=9;finish(jetJob(18,0),iron18,512,false);
  var iron36=new WeaponDestructionService();iron36.toughness=9;finish(jetJob(36,0),iron36,512,false);
  double r18=iron18.damage.entrySet().stream().filter(e->e.getValue()>=90&&e.getKey().pos().getX()==0).mapToDouble(e->Math.hypot(e.getKey().pos().getY(),e.getKey().pos().getZ())).max().orElse(0);
  double r36=iron36.damage.entrySet().stream().filter(e->e.getValue()>=90&&e.getKey().pos().getX()==0).mapToDouble(e->Math.hypot(e.getKey().pos().getY(),e.getKey().pos().getZ())).max().orElse(0);
  int x18=iron18.damage.entrySet().stream().filter(e->e.getValue()>=90).mapToInt(e->e.getKey().pos().getX()).max().orElse(-1);
  int x36=iron36.damage.entrySet().stream().filter(e->e.getValue()>=90).mapToInt(e->e.getKey().pos().getX()).max().orElse(-1);
  System.out.println("iron crater power18 r="+r18+" depth="+x18+"  power36 r="+r36+" depth="+x36);
  check(x36>x18,"power-36 iron crater reaches further than power 18 ("+x36+" vs "+x18+")");
  check(r36>r18,"power-36 iron crater is wider than power 18 ("+r36+" vs "+r18+")");
  check(DestructionMath.budgetNanos(10_000_000L)==15_000_000L,"10 ms used -> 15 ms");
  check(DestructionMath.budgetNanos(35_000_000L)==10_000_000L,"35 ms used -> 10 ms");
  check(DestructionMath.budgetNanos(44_000_000L)==2_000_000L,"44 ms used -> 2 ms");
  check(DestructionMath.budgetNanos(-1)==4_000_000L,"no tick start -> 4 ms");
  // Trace: an all-faint ground blast is still reported with its peak and the count of uncommitted cells.
  String faint=DestructionTrace.line("a",0,0,0,18,1536,"","",0,0,0,0,0,0,3,4.2,9,0,37);
  check(faint!=null&&faint.contains("peak=4/T9.0")&&faint.contains("sub=37")&&faint.endsWith("no-dose"),"all-faint ground blast reported: "+faint);
  check(DestructionTrace.line("a",0,0,0,18,1536,"","",0,0,0,0,0,0,3,0,0,0,0)==null,"truly empty ground blast stays silent");
  // Direct-hit core (user 2026-10-16): every breakable cell within coreRadius of a weapon impact goes.
  check(Math.abs(DestructionMath.coreRadius(6)-2.7)<1e-9&&Math.abs(DestructionMath.coreRadius(18)-5.1)<1e-9&&DestructionMath.coreRadius(40)==6&&DestructionMath.coreRadius(2)==2,"core radius 1.5+0.2p in 2..6");
  check(DestructionMath.coreDose(6,0,2.7)==120&&DestructionMath.coreDose(6,2.7,2.7)==60&&DestructionMath.coreDose(6,2.8,2.7)==0,"core dose 20p at the impact, 10p at the edge, none outside");
  check(DestructionMath.coreLayerDose(6,0,2.7,0,60)==601&&DestructionMath.coreLayerDose(6,0,2.7,90,9)==30&&DestructionMath.coreLayerDose(6,0,2.7,Double.POSITIVE_INFINITY,9)==0,"exposed face always pitted; armour in front subtracts; unbreakable in front stops");
  Vec3 hit=new Vec3(-.25,.5,.5);Vec3 shot=new Vec3(1,0,0);
  var light=new WeaponDestructionService();light.toughness=9;light.rawHardness=true;light.hardness=40;var lj2=finish(coreJob(6,true,shot),light,512,false);
  boolean face0=lj2.cells.values().stream().filter(c->!c.state.isAir()&&c.ref.pos().getX()==0&&Vec3.atCenterOf(c.ref.pos()).subtract(hit).lengthSqr()<=2.7*2.7).allMatch(c->c.dose>=91);
  check(face0&&light.damage.entrySet().stream().filter(e->e.getKey().pos().getX()==0).anyMatch(e->e.getValue()>=90),"a light missile pits the iron face across its core");
  check(light.damage.entrySet().stream().filter(e->e.getKey().pos().getX()>=1).noneMatch(e->e.getValue()>=90),"one iron layer stops a light missile's core (second layer only cracks)");
  var heavy=new WeaponDestructionService();heavy.toughness=9;heavy.rawHardness=true;heavy.hardness=40;var coreHeavy=finish(coreJob(18,true,shot),heavy,512,false);
  java.util.function.IntPredicate brokeAt=x->heavy.damage.entrySet().stream().anyMatch(e->e.getKey().pos().getX()==x&&e.getKey().pos().getY()==0&&e.getKey().pos().getZ()==0&&e.getValue()>=90);
  check(brokeAt.test(0)&&brokeAt.test(1)&&brokeAt.test(2)&&!brokeAt.test(3),"a bomb's core goes three iron layers deep on its axis, not four");
  java.util.function.IntPredicate boredAt=x->coreHeavy.cells.values().stream().anyMatch(c->c.bored&&c.ref.pos().getX()==x&&c.ref.pos().getY()==0&&c.ref.pos().getZ()==0);
  check(boredAt.test(0)&&boredAt.test(1)&&boredAt.test(2)&&!boredAt.test(3),"the core marks its holes (rays pass through them): axis x=0..2 bored, x=3 not");
  var tough=new WeaponDestructionService();tough.toughness=60;tough.rawHardness=true;tough.hardness=40;finish(coreJob(6,true,shot),tough,512,false);
  check(tough.damage.entrySet().stream().anyMatch(e->e.getKey().pos().getX()==0&&e.getValue()>=600)&&tough.damage.entrySet().stream().filter(e->e.getKey().pos().getX()>=1).noneMatch(e->e.getValue()>=600),"very tough armour: the face is pitted, the layer behind holds");
  var los=new WeaponDestructionService();los.toughness=9;los.rawHardness=true;los.hardness=40;finish(coreJob(6,true,Vec3.ZERO),los,512,false);
  check(los.damage.entrySet().stream().anyMatch(e->e.getKey().pos().getX()==0&&e.getValue()>=90)&&los.damage.entrySet().stream().filter(e->e.getKey().pos().getX()>=1).noneMatch(e->e.getValue()>=90),"without a shot line the armour is counted towards the impact point");
  var noSource=new WeaponDestructionService();noSource.toughness=9;noSource.rawHardness=true;noSource.hardness=40;finish(coreJob(6,false,shot),noSource,512,false);
  check(noSource.damage.values().stream().noneMatch(d->d>=90),"no core without a weapon source (cook-off, scripted blasts)");
  var bedrock=new WeaponDestructionService();bedrock.toughness=60;bedrock.rawHardness=true;bedrock.hardness=Double.MAX_VALUE;var bj=finish(coreJob(6,true,new Vec3(1,0,0)),bedrock,512,false);
  check(bj.cells.values().stream().noneMatch(c->c.bored),"unbreakable blocks are never cored");
  var both=new WeaponDestructionService();both.toughness=9;both.rawHardness=true;both.hardness=40;var cj=finish(coreJetJob(6,28),both,512,false);
  java.util.function.IntPredicate jetBored=x->cj.cells.values().stream().anyMatch(c->c.bored&&c.ref.pos().getX()==x&&c.ref.pos().getY()==0&&c.ref.pos().getZ()==0);
  check(jetBored.test(0)&&jetBored.test(1)&&jetBored.test(2)&&jetBored.test(3)&&!jetBored.test(4),"the jet does not pay again for the face the core already holed: 28 on iron bores x=1..3 behind it");
  var coreSave=coreJob(6,true,new Vec3(1,0,0));var coreBack=DestructionJob.load(coreSave.save(),level);
  check(coreBack.corePending&&coreBack.coreIndex==0,"core survives a checkpoint");
  var saveJet=jetJob(6,28);var reloaded=DestructionJob.load(saveJet.save(),level);
  check(reloaded.jetPending&&reloaded.request.profile().penetration()==28,"jet survives a checkpoint");
  // ---- OP-01 backface effect ----
  Vec3 px=new Vec3(1,0,0);
  // 1 pure numbers
  check(BackfaceMath.k(0,13)==1&&Math.abs(BackfaceMath.k(18,18)-.5)<1e-12&&BackfaceMath.k(1000,18)==.3,"op01-1 k");
  check(Math.abs(BackfaceMath.radius(18,.5)-2.7)<1e-12&&BackfaceMath.radius(30,1)==6,"op01-1 radius");
  check(Math.abs(BackfaceMath.entityAmount(18,0,4,.75)-13.8)<1e-9&&BackfaceMath.entityAmount(18,4.01,4,.75)==0,"op01-1 entity amount");
  check(BackfaceMath.softDose(0,3,1)==40&&BackfaceMath.softDose(3.1,3,1)==0,"op01-1 soft dose");
  check(BackfaceMath.particles(13)==92&&BackfaceMath.particles(30)==120,"op01-1 particles");
  // 2 threshold (pre-bored stub, core off): power 12 never, power 13 triggers
  var s12=new WeaponDestructionService();s12.world=stack(4,9,2);var j12=bfJob(12,true,px,false);
  check(!j12.bfPending&&runBf(j12,s12,10000)==0&&!j12.bfFound,"op01-2 power 12 does not trigger");
  check(j12.bfWhy.isEmpty(),"op01 trace: power 12 is not a backface candidate");
  var s13=new WeaponDestructionService();s13.world=stack(4,9,2);var j13=bfJob(13,true,px,false);
  check(runBf(j13,s13,10000)==1&&j13.bfFound&&j13.bfR>0,"op01-2 power 13 not through triggers, R="+j13.bfR);
  check(Math.abs(j13.bfRem-18)<1e-9&&Math.abs(j13.bfR-1.2)<.01,"op01-2 power 13, two intact layers: remT 18, R 1.2 ("+j13.bfRem+","+j13.bfR+")");
  // 3 through: every solid cell on the axis holed -> nothing; a liquid on the axis -> nothing
  var sThrough=new WeaponDestructionService();sThrough.world=stack(4,9,4);put(sThrough.world,5,0,0,.3,.3,false);
  var jThrough=bfJob(18,true,px,false);
  check(runBf(jThrough,sThrough,10000)==0&&!jThrough.bfFound&&jThrough.bfR==0&&doseAt(jThrough,5,0,0)==0,"op01-3 through: no backface, no soft dose, no entity part");
  check(jThrough.bfWhy.equals("through"),"op01 trace: through recorded "+jThrough.bfWhy);
  var sWet=new WeaponDestructionService();sWet.world=stack(4,9,2);put(sWet.world,2,0,0,0,100,true);
  var jWet=bfJob(18,true,px,false);
  check(runBf(jWet,sWet,10000)==0&&!jWet.bfFound&&jWet.bfWhy.equals("liquid"),"op01-3 liquid on the axis blocks "+jWet.bfWhy);
  // 4 real core: 4 iron layers, power 18 -> 3 holed, B behind layer 4, remT 9, k .75, R 4.05
  var sCore=new WeaponDestructionService();sCore.world=stack(4,9,0);var jCore=bfJob(18,true,px,true);
  check(runBf(jCore,sCore,200000)==1&&jCore.bfFound,"op01-4 power 18 on four iron layers triggers");
  check(jCore.bfCenter.x==4.5&&jCore.bfCenter.y==.5&&jCore.bfCenter.z==.5,"op01-4 back point is the first air cell behind layer 4 "+jCore.bfCenter.x);
  check(Math.abs(jCore.bfRem-9)<1e-9&&Math.abs(jCore.bfK-.75)<1e-9&&Math.abs(jCore.bfR-4.05)<.01,"op01-4 remT 9 k .75 R 4.05 ("+jCore.bfRem+","+jCore.bfK+","+jCore.bfR+")");
  var sCore3=new WeaponDestructionService();sCore3.world=stack(3,9,0);var jCore3=bfJob(18,true,px,true);
  check(runBf(jCore3,sCore3,200000)==0&&!jCore3.bfFound,"op01-4 three layers are holed by the core: no backface");
  // 5 no source / no direction / contact / unbreakable in front
  var s5=new WeaponDestructionService();s5.world=stack(4,9,2);
  check(!bfJob(18,false,px,false).bfPending,"op01-5 no source");
  check(!bfJob(18,true,Vec3.ZERO,false).bfPending&&!bfJob(18,true,null,false).bfPending&&bfJob(18,true,Vec3.ZERO,false).bfWhy.equals("noincident"),"op01-5 no direction");
  // FX-02 hand-over: a cone direction without a known incident never triggers (Astra OP01-B1); the incident decides the axis.
  Vec3 hit5=new Vec3(-.25,.5,.5);
  var noInc=new DestructionJob(new DestructionRequest(new UUID(11,99),new UUID(5,5),null,17,hit5,px,new WarheadDestructionProfile(18,28.8,1536,0)),0);
  check(!noInc.bfPending&&noInc.bfWhy.equals("noincident"),"op01 fx02: direction without incident does not trigger "+noInc.bfWhy);
  var sCone=new WeaponDestructionService();sCone.world=stack(4,9,3);
  var coneBf=new DestructionJob(new DestructionRequest(new UUID(11,98),new UUID(5,5),null,17,hit5,new Vec3(0,0,1),new WarheadDestructionProfile(18,28.8,1536,0),px),0);
  coneBf.domains.add(DestructionDomain.terrain(level,hit5));coneBf.corePending=false;
  check(runBf(coneBf,sCone,100000)==1&&coneBf.bfCenter.x==4.5&&coneBf.bfCenter.z==.5,"op01 fx02: the backface walks the incident (x), not the cone direction (z)");
  check(bfJob(18,false,px,false).bfWhy.isEmpty(),"op01 trace: no source is not a candidate");
  var jContact=bfJob(18,true,px,false);jContact.contact=true;jContact.ray=jContact.request.profile().rays();
  for(int i=0;i<1000&&!jContact.step(s5,level);i++)check(!jContact.bfFire,"op01-5 contact never fires");
  check(!jContact.bfFound,"op01-5 contact job never walks the stack");
  var sRock=new WeaponDestructionService();sRock.world=stack(4,9,0);for(int y=-6;y<=6;y++)for(int z=-6;z<=6;z++)put(sRock.world,0,y,z,60,-1,false);
  var jRock=bfJob(18,true,px,false);check(runBf(jRock,sRock,10000)==0&&!jRock.bfFound&&jRock.bfWhy.equals("unbreakable"),"op01-5 unbreakable in front");
  var sThick=new WeaponDestructionService();sThick.world=stack(9,9,0);var jThick=bfJob(18,true,px,false);
  check(runBf(jThick,sThick,10000)==0&&jThick.bfWhy.equals("thick"),"op01 trace: nine layers are too thick "+jThick.bfWhy);
  var sAir=new WeaponDestructionService();sAir.world=new HashMap<>();var jAir=bfJob(18,true,px,false);
  check(runBf(jAir,sAir,10000)==0&&jAir.bfWhy.equals("nostack"),"op01 trace: air burst meets no stack "+jAir.bfWhy);
  check(DestructionJob.load(jRock.save(),level).bfWhy.equals("unbreakable"),"op01 trace: reason survives a checkpoint");
  // 6 connectivity: a whole T=9 wall between B and a glass block keeps it out; the same distance without a wall is dosed
  var s6=new WeaponDestructionService();s6.world=stack(4,9,3);
  for(int x=4;x<=12;x++)for(int y=-6;y<=6;y++)put(s6.world,x,y,2,9,40,false);
  put(s6.world,5,0,3,.3,.3,false);put(s6.world,5,0,-3,.3,.3,false);
  var j6=bfJob(18,true,px,false);runBf(j6,s6,100000);
  check(j6.bfFound&&doseAt(j6,5,0,3)==0,"op01-6 glass behind a wall gets nothing "+doseAt(j6,5,0,3));
  check(doseAt(j6,5,0,-3)>0,"op01-6 glass at the same distance without a wall is dosed "+doseAt(j6,5,0,-3));
  // 7 only low-toughness cells: T 9 and T 6 unchanged, T <= 3 gets exactly softDose
  var s7=new WeaponDestructionService();s7.world=stack(4,9,3);put(s7.world,6,0,0,6,6,false);put(s7.world,5,1,1,3,3,false);put(s7.world,4,-2,0,1,1,false);
  var j7=bfJob(18,true,px,false);
  double backFace=doseAt(j7,3,0,0);runBf(j7,s7,100000);
  Vec3 b7=j7.bfCenter;
  check(doseAt(j7,3,0,0)==backFace&&doseAt(j7,3,1,0)==0&&doseAt(j7,6,0,0)==0,"op01-7 T 9 / T 6 cells inside R unchanged");
  double d71=Math.sqrt(Vec3.atCenterOf(new net.minecraft.core.BlockPos(5,1,1)).subtract(b7).lengthSqr()),d72=Math.sqrt(Vec3.atCenterOf(new net.minecraft.core.BlockPos(4,-2,0)).subtract(b7).lengthSqr());
  check(Math.abs(doseAt(j7,5,1,1)-BackfaceMath.softDose(d71,j7.bfR,j7.bfK))<1e-9&&Math.abs(doseAt(j7,4,-2,0)-BackfaceMath.softDose(d72,j7.bfR,j7.bfK))<1e-9&&doseAt(j7,5,1,1)>0,"op01-7 T<=3 cells get softDose once");
  // 8 checkpoint in the middle of the BFS: same doses, nothing twice
  java.util.function.Supplier<WeaponDestructionService> scene=()->{var w=new WeaponDestructionService();w.world=stack(4,9,3);
   int[][] glass={{4,0,2},{5,2,0},{6,-1,1},{4,3,-1},{5,-2,-2},{7,0,0},{4,1,3},{6,2,-2}};for(int[] g:glass)put(w.world,g[0],g[1],g[2],.3,.3,false);return w;};
  var s8a=scene.get();var j8a=bfJob(18,true,px,false);runBf(j8a,s8a,100000);
  var s8b=scene.get();var j8b=bfJob(18,true,px,false);
  int mid=0;while(!(j8b.bfFound&&!j8b.bfSoft.isEmpty()&&j8b.bfAirCells().size()>40)){j8b.step(s8b,level);if(++mid>100000)throw new AssertionError("no mid point");}
  check(j8b.bfPending&&!j8b.bfDone,"op01-8 checkpoint is mid-BFS");
  var j8c=DestructionJob.load(j8b.save(),level);
  check(j8c.bfFound&&!j8c.bfDone&&j8c.bfSoft.equals(j8b.bfSoft)&&j8c.bfAirCells().isEmpty(),"op01-8 bfSoft persisted, visited set not");
  int fired8=runBf(j8c,s8b,100000);
  int glassDosed=0;for(var c:j8a.cells.values())if(c.toughness>0&&c.toughness<=3&&c.dose>0){glassDosed++;
   var other=j8c.cells.get(c.ref);check(other!=null&&Math.abs(other.dose-c.dose)<1e-12,"op01-8 same dose after reload "+c.ref.pos());}
  check(glassDosed>=6&&fired8==1,"op01-8 several soft cells dosed ("+glassDosed+"), effect fired once after reload");
  // 9 payload codec
  var payload=new BackfaceFxPayload("minecraft:overworld",42,-28672000.5,64.5,12288000.5,0,-.6,.8,4.05f,18f,-7L);
  var buf=java.nio.ByteBuffer.allocate(payload.size());payload.write(buf);
  check(buf.position()==payload.size(),"op01-9 size is exact");
  buf.flip();check(BackfaceFxPayload.read(buf).equals(payload)&&!buf.hasRemaining(),"op01-9 payload round trip");
  check(payload.finite()&&!new BackfaceFxPayload("x",0,Double.NaN,0,0,0,0,0,1f,13f,0).finite(),"op01-9 non-finite payload rejected");
  // trace field
  check(DestructionTrace.line("a",0,0,0,18,1536,"7","",40,30,0,0,10,4,3,95,9,0,2,4.05,.75).contains(" bf=4.05/0.75 ")
   &&DestructionTrace.line("a",0,0,0,18,1536,"7","",40,30,0,0,10,4,3,95,9,0,2).contains(" bf=- "),"op01 trace bf=R/k, untriggered bf=-");
  // A ground hit that broke blocks is normally silent; a backface candidate that met a stack always reports.
  String groundBf=DestructionTrace.line("a",0,0,0,18,1536,"","",50,0,0,0,30,0,3,95,9,0,2,4.05,.75,"");
  check(groundBf!=null&&groundBf.contains(" bf=4.05/0.75 "),"op01 trace: triggered ground hit is logged "+groundBf);
  String groundThrough=DestructionTrace.line("a",0,0,0,18,1536,"","",50,0,0,0,30,0,3,95,9,0,2,0,0,"through");
  check(groundThrough!=null&&groundThrough.contains(" bf=-:through "),"op01 trace: untriggered ground hit names the reason "+groundThrough);
  check(DestructionTrace.line("a",0,0,0,18,1536,"","",50,0,0,0,30,0,3,95,9,0,2,0,0,"nostack")==null
   &&DestructionTrace.line("a",0,0,0,10,1536,"","",50,0,0,0,30,0,3,95,9,0,2,0,0,"")==null,"op01 trace: air bursts and non-candidates stay silent");
  // ---- FX-02 impact snapshot ----
  // 1 oblique graze (Astra's counter-example): the motion segment enters through the top, not the left side.
  var graze=ImpactGeometry.segmentEntry(new Vec3(-2,2,.5),new Vec3(1,.9,.5),0,0,0);
  check(graze!=null&&graze.face()==net.minecraft.core.Direction.UP&&Math.abs(graze.point().x-8.0/11)<1e-6&&Math.abs(graze.point().y-1)<1e-9&&Math.abs(graze.point().z-.5)<1e-9,"fx02-1 oblique graze enters the top face at (.72727,1,.5)");
  Vec3 stand=ImpactGeometry.standoff(graze.point(),graze.face());
  check(Math.abs(stand.x-8.0/11)<1e-6&&Math.abs(stand.y-1.25)<1e-9&&Math.abs(stand.z-.5)<1e-9,"fx02-1 standoff 0.25 along the face normal");
  Vec3 oldGuess=ImpactGeometry.entry(new Vec3(-2,2,.5),0,0,0);
  System.out.println("fx02 oblique: segmentEntry="+graze.face()+" "+graze.point().x+","+graze.point().y+" old entry="+oldGuess.x+","+oldGuess.y+","+oldGuess.z);
  check(oldGuess.x<0,"fx02-1 the old guess lands outside the left face (for the record)");
  var straight=ImpactGeometry.segmentEntry(new Vec3(.5,3,.5),new Vec3(.5,-1,.5),0,0,0);
  check(straight!=null&&straight.face()==net.minecraft.core.Direction.UP&&Math.abs(straight.point().y-1)<1e-9,"fx02-1 square top hit");
  var sideHit=ImpactGeometry.segmentEntry(new Vec3(3,.5,.5),new Vec3(-1,.5,.5),0,0,0);
  check(sideHit!=null&&sideHit.face()==net.minecraft.core.Direction.EAST&&Math.abs(sideHit.point().x-1)<1e-9,"fx02-1 square side hit from +x");
  var corner=ImpactGeometry.segmentEntry(new Vec3(-1,2,.5),new Vec3(1,0,.5),0,0,0);
  check(corner!=null&&corner.face()==net.minecraft.core.Direction.WEST&&Math.abs(corner.point().x)<1e-9&&Math.abs(corner.point().y-1)<1e-9,"fx02-1 edge tie takes x first");
  var corner3=ImpactGeometry.segmentEntry(new Vec3(-1,2,-1),new Vec3(1,0,1),0,0,0);
  check(corner3!=null&&corner3.face()==net.minecraft.core.Direction.WEST,"fx02-1 corner tie takes x first");
  check(ImpactGeometry.segmentEntry(new Vec3(.5,.5,.5),new Vec3(.5,-2,.5),0,0,0)==null,"fx02-1 start inside the block: null");
  check(ImpactGeometry.segmentEntry(new Vec3(-2,5,.5),new Vec3(1,4,.5),0,0,0)==null,"fx02-1 segment misses: null");
  check(ImpactGeometry.segmentEntry(new Vec3(-3,.5,.5),new Vec3(-2,.5,.5),0,0,0)==null,"fx02-1 segment stops short: null");
  check(ImpactGeometry.segmentEntry(new Vec3(-28672000.5,70,12288000.5),new Vec3(-28672000.5,60,12288000.5),-28672001,64,12288000)!=null,"fx02-1 shipyard-scale coordinates");
  // 2 incident choice
  var snapV=new ImpactSnapshot(new Vec3(3,-1.1,0),null,null,null,100);
  Vec3 inc=ImpactIncident.resolve(snapV,new Vec3(-.3,.11,0),100);
  check(inc!=null&&inc.x>0&&Math.abs(inc.y/inc.x+1.1/3)<1e-9,"fx02-2 the snapshot beats the parent-reversed velocity");
  Vec3 stale=ImpactIncident.resolve(snapV,new Vec3(-.3,.11,0),103);
  check(stale!=null&&stale.x<0,"fx02-2 a stale snapshot (3 ticks) falls back to the current velocity");
  Vec3 tiny=ImpactIncident.resolve(new ImpactSnapshot(new Vec3(1e-5,0,0),null,null,null,100),new Vec3(0,-2,0),100);
  check(tiny!=null&&tiny.y<-.99,"fx02-2 a near-zero snapshot velocity falls back to the current velocity");
  check(ImpactIncident.resolve(new ImpactSnapshot(new Vec3(1e-5,0,0),null,null,null,100),new Vec3(1e-5,0,0),100)==null&&ImpactIncident.resolve(null,null,100)==null,"fx02-2 both near zero: null");
  // 3 cone direction != flight direction: the core counts layers along the incident, not along direction
  var coneSvc=new WeaponDestructionService();coneSvc.toughness=9;coneSvc.rawHardness=true;coneSvc.hardness=40;
  Vec3 hitP=new Vec3(-.25,.5,.5);
  var coneJob=new DestructionJob(new DestructionRequest(new UUID(9,10),new UUID(5,5),null,17,hitP,new Vec3(0,0,1),
   new WarheadDestructionProfile(18,Math.min(48,18*1.6),1536,0),new Vec3(1,0,0)),0);
  coneJob.domains.add(DestructionDomain.terrain(level,hitP));finish(coneJob,coneSvc,512,false);
  java.util.function.IntPredicate coneAt=x->coneSvc.damage.entrySet().stream().anyMatch(e->e.getKey().pos().getX()==x&&e.getKey().pos().getY()==0&&e.getKey().pos().getZ()==0&&e.getValue()>=90);
  System.out.println("fx02 cone!=flight: axis broken x0..3="+coneAt.test(0)+","+coneAt.test(1)+","+coneAt.test(2)+","+coneAt.test(3));
  check(coneAt.test(0)&&coneAt.test(1)&&coneAt.test(2)&&!coneAt.test(3),"fx02-3 core goes three layers deep along the flight (x), cone direction (z) ignored");
  // 4 centre choice
  var snapHit=new ImpactSnapshot(new Vec3(3,-1.1,0),new Vec3(8.0/11,1,.5),net.minecraft.core.Direction.UP,new net.minecraft.core.BlockPos(0,0,0),100);
  Vec3 c4=ImpactIncident.center(snapHit,new Vec3(0,0,0));
  check(c4!=null&&Math.abs(c4.y-1.25)<1e-9&&Math.abs(c4.x-8.0/11)<1e-9,"fx02-4 hit near the submitted corner: standoff centre");
  check(ImpactIncident.center(snapHit,new Vec3(5,0,0))==null,"fx02-4 hit 4+ blocks away: another event, null");
  check(ImpactIncident.center(new ImpactSnapshot(new Vec3(1,0,0),new Vec3(0,.5,.5),null,null,100),new Vec3(0,0,0))==null,"fx02-4 no face: null");
  // Review must-fix 1: a world entry gets a world centre back, never the snapshot's shipyard point.
  java.util.function.UnaryOperator<Vec3> toYard=w->new Vec3(w.x+1000000,w.y,w.z),toWorldOp=y->new Vec3(y.x-1000000,y.y,y.z);
  var yardSnap=new ImpactSnapshot(new Vec3(0,-1,0),new Vec3(1000000.5,65,.5),net.minecraft.core.Direction.UP,new net.minecraft.core.BlockPos(1000000,64,0),100);
  Vec3 worldEntry=ImpactIncident.centerFor(yardSnap,new Vec3(.4,65.2,.6),true,toYard,toWorldOp);
  check(worldEntry!=null&&Math.abs(worldEntry.x-.5)<1e-9&&Math.abs(worldEntry.y-65.25)<1e-9,"fx02 review-1: world entry gets the centre back in world "+worldEntry);
  Vec3 yardEntry=ImpactIncident.centerFor(yardSnap,new Vec3(1000000,64,0),false,toYard,toWorldOp);
  check(yardEntry!=null&&Math.abs(yardEntry.x-1000000.5)<1e-9&&Math.abs(yardEntry.y-65.25)<1e-9,"fx02 review-1: shipyard entry stays in the shipyard");
  // Review must-fix 2: the trace line names the incident and what the snapshot gave, verdict stays last.
  String impactLine=DestructionTrace.withImpact(DestructionTrace.line("a",0,0,0,18,1536,"7","",40,30,0,0,10,4,3),true,1,0,0,"face");
  check(impactLine.contains(" inc=1.00,0.00,0.00 snap=face ticks=3")&&impactLine.endsWith("ok"),"fx02 review-2: trace inc/snap "+impactLine);
  check(DestructionTrace.withImpact(DestructionTrace.line("a",0,0,0,18,1536,"7","",40,30,0,0,10,4,3),false,0,0,0,null).contains(" inc=- snap=none ticks=")
   &&DestructionTrace.withImpact(null,true,1,0,0,"vel")==null,"fx02 review-2: unknown incident and silent lines");
  // Astra B2: the runtime freezes the face at contact; the ship moves 2 blocks before the commit.
  // World segment (-2,1.5,.5)->(1,1.5,.5) enters ship block (101,199,300) through its local top face at shift 0.
  var shipHit=new com.yourname.radaraddon.vs2.WorldShipRayHit(new Vec3(0,1.5,.5),com.yourname.radaraddon.vs2.WorldShipRayKind.SHIP,1,new net.minecraft.core.BlockPos(101,199,300));
  Vec3 segA=new Vec3(-2,1.5,.5),segB=new Vec3(1,1.5,.5),vel=new Vec3(3,0,0);
  com.yourname.radaraddon.vs2.VsPhysics.shiftZ=0;
  var frozen=RuntimeImpactFreeze.freeze(level,vel,segA,segB,shipHit,200);
  check(frozen.face()==net.minecraft.core.Direction.UP&&frozen.blockPos().getX()==101&&frozen.collidedAt()==200,"astra-b2: contact tick freezes the local top face");
  com.yourname.radaraddon.vs2.VsPhysics.shiftZ=2;
  var recomputed=RuntimeImpactFreeze.freeze(level,vel,segA,segB,shipHit,205);
  System.out.println("astra-b2 moved ship: frozen="+frozen.face()+" recomputed-at-commit="+recomputed.face());
  check(recomputed.face()==null,"astra-b2: recomputing after the ship moved loses the face (the old commit-time capture)");
  var released=RuntimeImpactFreeze.release(frozen,new Vec3(-.3,0,0),205,41);
  check(released.face()==net.minecraft.core.Direction.UP&&released.hit()==frozen.hit()&&released.tick()==205&&released.collidedAt()==200&&released.waited()==5
   &&released.velocity()==vel,"astra-b2: commit releases the contact-tick data, stamped now, contact tick kept");
  check(ImpactIncident.center(released,new Vec3(101,199,300))!=null,"astra-b2: the released face still gives a centre after the wait");
  // A world caller still submits the collision-time world point, not a point moved with the ship.
  java.util.function.UnaryOperator<Vec3> movedToLocal=p->new Vec3(100+p.y,200-p.x,303+p.z);
  java.util.function.UnaryOperator<Vec3> movedToWorld=p->new Vec3(200-p.y,p.x-100,p.z-303);
  Vec3 movedCenter=ImpactIncident.centerFor(released,shipHit.location(),true,movedToLocal,movedToWorld);
  check(movedCenter!=null&&Math.abs(movedCenter.x+.25)<1e-9&&Math.abs(movedCenter.z+2.5)<1e-9,
    "astra-b2 consumer: 3-block drift keeps the frozen hull face and .25 outward offset");
  check(ImpactIncident.centerFor(released,shipHit.location().add(4,0,0),true,movedToLocal,movedToWorld)==null,
    "astra-b2 consumer: a different world event is still rejected");
  Vec3 rotatedCenter=ImpactIncident.centerFor(released,shipHit.location(),true,
    p->new Vec3(100-p.x,200-p.y,300+p.z),p->new Vec3(100-p.x,200-p.y,p.z-300));
  check(rotatedCenter!=null&&Math.abs(rotatedCenter.x+1.5)<1e-9&&Math.abs(rotatedCenter.y+.25)<1e-9,
    "astra-b2 consumer: rotation uses current hull normal only after collision-time ownership check");
  var huge=new ImpactSnapshot(vel,new Vec3(28000000.5,65,.5),net.minecraft.core.Direction.UP,
    new net.minecraft.core.BlockPos(28000000,64,0),205,200,new Vec3(.5,65,.5));
  Vec3 hugeCenter=ImpactIncident.centerFor(huge,new Vec3(.5,65,.5),true,
    p->new Vec3(p.x+28000000,p.y,p.z-3),p->new Vec3(p.x-28000000,p.y,p.z+3));
  check(hugeCenter!=null&&hugeCenter.x==.5&&hugeCenter.y==65.25&&hugeCenter.z==3.5,
    "astra-b2 consumer: shipyard-scale anchor and final world standoff");
  check(ImpactIncident.centerFor(released,shipHit.location(),true,movedToLocal,p->null)==null,
    "astra-b2 consumer: failed world transform remains a safe fallback");
  check(RuntimeImpactFreeze.release(frozen,vel,241,41).contactWorld()==shipHit.location()
    &&RuntimeImpactFreeze.release(frozen,vel,242,41).contactWorld()==null,
    "astra-b2 consumer: 41-tick face anchor retained, 42-tick degradation clears it");
  var heldTooLong=RuntimeImpactFreeze.release(frozen,new Vec3(-.3,0,0),250,41);
  check(heldTooLong.face()==null&&heldTooLong.hit()==null&&heldTooLong.velocity()==vel&&heldTooLong.collidedAt()==200,"astra-b2: a wait past the limit keeps the velocity, drops the face");
  var restored=RuntimeImpactFreeze.release(null,new Vec3(0,-2,0),300,41);
  check(restored.face()==null&&restored.velocity().y==-2&&restored.waited()==0,"astra-b2: nothing frozen (restored from a save) commits with the current velocity only");
  check(RuntimeImpactFreeze.freeze(level,vel,segA,segB,null,1).face()==null&&RuntimeImpactFreeze.freeze(level,vel,null,null,shipHit,1).face()==null,"astra-b2: entity hit / no segment keeps velocity only");
  com.yourname.radaraddon.vs2.VsPhysics.shiftZ=0;
  // 5 checkpoint
  var saved5=DestructionJob.load(coneJob.save(),level);
  check(saved5.request.incident()!=null&&saved5.request.incident().x==1&&saved5.request.incident().z==0,"fx02-5 incident survives a checkpoint");
  var oldSave=new DestructionJob(new DestructionRequest(new UUID(9,11),new UUID(5,5),null,17,hitP,new Vec3(1,0,0),new WarheadDestructionProfile(18,28.8,1536,0)),0);
  check(DestructionJob.load(oldSave.save(),level).request.incident()==null,"fx02-5 a save without incident reads null (old saves)");
  var faced=new DestructionJob(new DestructionRequest(new UUID(9,12),new UUID(5,5),null,17,hitP,new Vec3(1,0,0),new WarheadDestructionProfile(18,28.8,1536,0),new Vec3(1,0,0),"face"),0);
  check(DestructionJob.load(faced.save(),level).request.snapshot().equals("face")&&DestructionJob.load(oldSave.save(),level).request.snapshot().equals("none"),"fx02 review-2: snapshot tag survives a checkpoint");
  // 6 store
  var store=new ImpactSnapshotStore<String>(new HashMap<>());
  store.put("a",snapV);
  check(store.take("a",101)==snapV&&store.take("a",101)==null,"fx02-6 take removes");
  store.put("b",snapV);check(store.take("b",103)==null&&store.size()==0,"fx02-6 stale reads null and is dropped");
  store.put("c",snapV);store.clear();check(store.size()==0&&store.take("c",100)==null,"fx02-6 clear empties");
  // ---- C4 (EW-08): ray count by radius, backlog, overlap queue, compact checkpoint, cell index ----
  check(WarheadDestructionProfile.he(2).rays()==128,"power 2 uses 128 rays");
  check(WarheadDestructionProfile.he(10).rays()==1536,"power 10 stays at the ray cap");
  check((WarheadDestructionProfile.he(2).rays()&1)==0,"ray count stays even");
  var coarse=new WeaponDestructionService();var coarseJob=finish(job(128,0),coarse,64,false);
  double coarseDose=coarseJob.cells.values().stream().mapToDouble(c->c.dose).sum();
  double baseDose=original.cells.values().stream().mapToDouble(c->c.dose).sum();
  check(coarseDose/baseDose>.75&&coarseDose/baseDose<1.25,"fewer rays keep the normalized dose");
  check(DestructionSchedule.boxesOverlap(0,0,0,4,5,0,0,4),"overlapping blasts wait");
  check(!DestructionSchedule.boxesOverlap(0,0,0,2,10,0,0,2),"separated blasts do not wait");
  var earlier=new DestructionJob(new DestructionRequest(new UUID(41,1),null,null,1,new Vec3(0,0,0),Vec3.ZERO,WarheadDestructionProfile.he(10)),0);
  var later=new DestructionJob(new DestructionRequest(new UUID(41,2),null,null,2,new Vec3(5,0,0),Vec3.ZERO,WarheadDestructionProfile.he(10)),0);
  var queue=new ArrayDeque<DestructionJob>();queue.add(earlier);queue.add(later);
  check(DestructionJob.heldBack(queue,later,1000),"later overlapping job waits while earlier is still queued");
  earlier.ray=12;
  check(DestructionJob.heldBack(queue,later,1000),"later still waits after earlier has started rays");
  queue.remove(earlier);
  check(!DestructionJob.heldBack(queue,later,1000),"later runs after earlier leaves the queue");
  later.ray=3;queue.addFirst(earlier);
  check(!DestructionJob.heldBack(queue,later,1000),"a later job that already started is not held");
  var farJob=new DestructionJob(new DestructionRequest(new UUID(41,3),null,null,3,new Vec3(80,0,0),Vec3.ZERO,WarheadDestructionProfile.he(2)),0);
  var split=new ArrayDeque<DestructionJob>();split.add(earlier);split.add(farJob);
  check(!DestructionJob.heldBack(split,farJob,1000),"separated jobs do not wait");
  // EW-08 F1: arrival order, not queue order (a waiting job is moved to the tail). Real DestructionJob.heldBack.
  check(DestructionSchedule.started(1,-1,false)&&DestructionSchedule.started(0,0,false)&&DestructionSchedule.started(0,-1,true)&&!DestructionSchedule.started(0,-1,false),"f1 started = ray cursor, live ray or commit table");
  {var qa=new ArrayDeque<DestructionJob>();var a1=blastAt(51,0,0,0);var b1=blastAt(52,0,4,0);qa.add(a1);qa.add(b1);
   check(DestructionJob.heldBack(qa,b1,1000)&&!DestructionJob.heldBack(qa,a1,1000),"f1-a same tick, overlapping: the one behind waits, the one ahead runs");}
  {var qb=new ArrayDeque<DestructionJob>();var a2=blastAt(53,0,0,0);var b2=blastAt(54,0,4,0);a2.ray=5;qb.add(b2);qb.add(a2);
   check(DestructionJob.heldBack(qb,b2,1000),"f1-b A started and moved behind B: B still waits");
   check(!DestructionJob.heldBack(qb,a2,1000),"f1-b the started A is never held");
   check(!heldBack93(qb,b2),"f1-b R1 demo: the 93fb45e rule (only jobs ahead in the queue) lets B through");}
  {var qc=new ArrayDeque<DestructionJob>();var a3=blastAt(55,0,0,0);var b3=blastAt(56,1,4,0);qc.add(b3);qc.add(a3);
   check(DestructionJob.heldBack(qc,b3,1000)&&!DestructionJob.heldBack(qc,a3,1000),"f1-c A unstarted, one tick earlier, moved behind B: B waits, A runs");}
  {var qd=new ArrayDeque<DestructionJob>();var cq4=blastAt(57,0,0,0);cq4.contact=true;cq4.ray=cq4.request.profile().rays();var b4=blastAt(58,1,1,0);qd.add(cq4);qd.add(b4);
   var cq5=blastAt(59,0,0,0);cq5.contact=true;qd.addFirst(blastAt(60,0,2,0));qd.add(cq5);
   check(!DestructionJob.heldBack(qd,cq4,1000)&&!DestructionJob.heldBack(qd,cq5,1000),"f1-d a contact job is never held");
   var qd2=new ArrayDeque<DestructionJob>();qd2.add(cq4);qd2.add(b4);
   check(!DestructionJob.heldBack(qd2,b4,1000),"f1-d a contact job holds nobody");}
  {var qe=new ArrayDeque<DestructionJob>();var a6=blastAt(61,0,0,0);var b6=blastAt(62,1,80,0);a6.ray=9;qe.add(b6);qe.add(a6);
   check(!DestructionJob.heldBack(qe,b6,1000),"f1-e no overlap, no wait");}
  {java.util.Random rq=new java.util.Random(808);int progressed=0;
   for(int round=0;round<200;round++){
    var q=new ArrayDeque<DestructionJob>();int n=2+rq.nextInt(7);
    for(int i=0;i<n;i++){var x=new DestructionJob(new DestructionRequest(new UUID(70+round,i),null,null,i,new Vec3(rq.nextInt(30),0,rq.nextInt(30)),Vec3.ZERO,WarheadDestructionProfile.he(1+rq.nextInt(10))),rq.nextInt(3));q.add(x);}
    for(int m=0,moves=rq.nextInt(12);m<moves;m++){var x=new ArrayList<>(q).get(rq.nextInt(q.size()));q.remove(x);q.addLast(x);}
    boolean free=false;for(var x:q)if(!x.started()&&!DestructionJob.heldBack(q,x,1000))free=true;
    check(free,"f1-f unstarted queue "+round+" leaves at least one unstarted job free");
    // Same queue with some jobs started and some contacts: somebody can always step.
    for(var x:q){int r=rq.nextInt(4);if(r==0)x.ray=1+rq.nextInt(5);else if(r==1){x.contact=true;x.ray=x.request.profile().rays();}}
    boolean any=false;for(var x:q)if(!DestructionJob.heldBack(q,x,1000))any=true;
    check(any,"f1-f mixed queue "+round+" leaves some job free");progressed++;
   }
   check(progressed==200,"f1-f 200 random queues");}
  check(DestructionSchedule.throttleRays(1536,8)==768,"backlog halves the ray count");
  {var fire=new ArrayDeque<DestructionJob>();
   for(int i=0;i<20;i++){var c=blastAt(90+i,0,i,0);c.contact=true;c.ray=c.request.profile().rays();fire.add(c);}
   check(DestructionJob.blastBacklog(fire)==0&&DestructionSchedule.throttleRays(WarheadDestructionProfile.he(10).rays(),DestructionJob.blastBacklog(fire))==1536,"f4 20 contact jobs and no blast: he(10) keeps 1536 rays");
   for(int i=0;i<8;i++)fire.add(blastAt(120+i,0,i,40));
   check(DestructionJob.blastBacklog(fire)==8&&DestructionSchedule.throttleRays(1536,DestructionJob.blastBacklog(fire))==768,"f4 eight queued blasts still halve the rays");}
  check(DestructionSchedule.shipWaitOver(101,0)&&!DestructionSchedule.shipWaitOver(100,0)&&DestructionSchedule.SHIP_WAIT_TICKS==100,"f2 a ship without bounds times out after 100 ticks (one rule, TK-001)");
  check(!DestructionSchedule.knownSchema(9)&&DestructionSchedule.knownSchema(1)&&DestructionSchedule.knownSchema(2),"unknown schemas are not parsed");
  check(DestructionSchedule.maxRayTravel(10,0)>16,"power 10 still covers the tested radius");
  long crater=original.cells.values().stream().filter(c->c.dose>=1).count();
  long coarseCrater=coarseJob.cells.values().stream().filter(c->c.dose>=1).count();
  check(crater>0&&coarseCrater>0,"cells that reach the break line exist");
  System.out.println("crater cells dose>=1 rays1536="+crater+" rays128="+coarseCrater);
  var contact=new DestructionJob(new DestructionRequest(new UUID(11,12),null,null,3,new Vec3(0.5,0.5,0.5),Vec3.ZERO,WarheadDestructionProfile.he(1)),0);
  contact.contact=true;contact.ray=contact.request.profile().rays();
  var contactRef=new DamageCellRef("test:world",0,new net.minecraft.core.BlockPos(4,64,-2).asLong());
  var contactCell=new DestructionCell(contactRef,new net.minecraft.world.level.block.state.BlockState(false),0,1,List.of(),false);
  contactCell.dose=18;contactCell.kinetic=true;contact.cells.put(contactRef,contactCell);
  var restoredContact=DestructionJob.load(contact.save(),level);
  check(restoredContact.contact&&restoredContact.cells.size()==1&&Math.abs(restoredContact.cells.get(contactRef).dose-18)<1e-4,"contact dose survives compact save");
  // EW-08 F5 / acceptance 1: the reload re-registers the open cell (contactKey) and the restored job still burns it.
  check(contact.contactKey().equals(contactRef)&&contactRef.equals(restoredContact.contactKey()),"f5 contactKey after reload is the original cell");
  check(blastAt(140,0,0,0).contactKey()==null,"f5 a blast has no contact key");
  var contactSvc=new WeaponDestructionService();finish(restoredContact,contactSvc,16,false);
  check(contactSvc.damage.getOrDefault(contactRef,0)>0,"f5 restored contact job damages its cell: "+contactSvc.damage.get(contactRef));
  var claim=new DestructionJob(new DestructionRequest(new UUID(13,14),null,null,5,new Vec3(0.5,0.5,0.5),Vec3.ZERO,WarheadDestructionProfile.he(2)),0);
  claim.ray=claim.request.profile().rays();claim.commit=1;claim.eventsFiltered=true;claim.commits=new ArrayList<>();
  for(int i=0;i<3;i++){
   var ref=new DamageCellRef("test:world",0,new net.minecraft.core.BlockPos(i,70,0).asLong());
   var cell=new DestructionCell(ref,new net.minecraft.world.level.block.state.BlockState(false),0,1,List.of(),false);
   cell.dose=4;cell.committed=i<2;claim.commits.add(cell);claim.cells.put(ref,cell);
  }
  var restoredClaim=DestructionJob.load(claim.save(),level);
  check(restoredClaim.commits.get(1).committed&&!restoredClaim.commits.get(2).committed,"filtered cells stay skipped after reload");
  var schema1=new net.minecraft.nbt.CompoundTag();
  schema1.putUUID("id",new UUID(21,22));schema1.putLong("seed",17);
  schema1.putDouble("centerX",-.05);schema1.putDouble("centerY",.5);schema1.putDouble("centerZ",.5);
  schema1.putDouble("directionX",0);schema1.putDouble("directionY",0);schema1.putDouble("directionZ",0);
  schema1.putDouble("power",10);schema1.putDouble("radius",16);schema1.putInt("rays",1536);schema1.putDouble("directional",0);
  schema1.putLong("created",0);schema1.putInt("ray",40);
  var schemaCells=new net.minecraft.nbt.ListTag();
  var schemaCell=new net.minecraft.nbt.CompoundTag();
  schemaCell.putString("dim","test:world");schemaCell.putLong("ship",0);
  schemaCell.putLong("pos",new net.minecraft.core.BlockPos(0,0,0).asLong());
  schemaCell.putDouble("dose",6);schemaCell.putDouble("hardness",1);
  schemaCell.put("state",net.minecraft.nbt.NbtUtils.writeBlockState(new net.minecraft.world.level.block.state.BlockState(false)));
  schemaCells.add(schemaCell);schema1.put("cells",schemaCells);
  var schemaDomains=new net.minecraft.nbt.ListTag();schemaDomains.add(DestructionDomain.terrain(level,new Vec3(-.05,.5,.5)).save());schema1.put("domains",schemaDomains);
  var schemaJob=DestructionJob.load(schema1,level);
  check(schemaJob.ray==40&&schemaJob.cells.size()==1&&schemaJob.cells.values().iterator().next().dose==6,"schema 1 snapshot restores dose");
  var schemaService=new WeaponDestructionService();finish(schemaJob,schemaService,64,false);
  check(schemaJob.ray==1536&&schemaService.damage.size()>0,"schema 1 job continues after load");
  var index=new DestructionCellIndex();
  var indexed=new DestructionCell(new DamageCellRef("test:world",0,8),new net.minecraft.world.level.block.state.BlockState(false),0,1,List.of(),false);
  var indexJob=new DestructionJob(new DestructionRequest(new UUID(31,32),null,null,1,Vec3.ZERO,Vec3.ZERO,WarheadDestructionProfile.he(1)),0);
  indexJob.cells.put(indexed.ref,indexed);
  index.add("test:world",8,indexed,new WeaponDestructionService());
  check(index.at("test:world",8)!=null&&!index.isEmpty(),"cell index records a sample");
  var leftover=new ArrayDeque<DestructionJob>();leftover.add(indexJob);
  var contacts=new HashMap<DamageCellRef,DestructionJob>();contacts.put(indexed.ref,indexJob);
  index.drop(indexJob,leftover,contacts);
  check(leftover.isEmpty()&&contacts.isEmpty()&&(index.at("test:world",8)==null||index.at("test:world",8).isEmpty()),"a failed contact job leaves the open-cell map");
  index.add("test:world",8,indexed,new WeaponDestructionService());index.clear();
  check(index.isEmpty(),"server stop clears the static cell index");
  // EW-08 merge decisions: the compact checkpoint against the FX-01/FX-02/OP-01 phases that postdate C4.
  {var sR=scene.get();var jR=bfJob(18,true,px,false);int fired=0;
   for(int i=0;i<400000&&jR.ray<1;i++){jR.step(sR,level);if(jR.bfFire){jR.bfFire=false;fired++;}}
   check(fired==1&&jR.bfDone&&jR.ray>=1,"ew08 backface fired once before the first ray finished");
   var nR=jR.save();
   check(nR.getInt("fmt")==2&&!nR.contains("cells")&&!nR.contains("bfSoft"),"ew08 a checkpoint after ray 0 is compact (no cells, no bfSoft)");
   var jR2=DestructionJob.load(nR,level);
   check(jR2.ray==0&&jR2.cells.isEmpty()&&jR2.bfPending&&jR2.bfDone,"ew08 compact reload re-arms the backface and keeps bfDone");
   check(jR2.request.incident()!=null&&jR2.request.incident().x==1&&jR2.request.snapshot().equals(jR.request.snapshot()),"ew08 compact header keeps the FX-02 incident and snapshot tag");
   check(runBf(jR2,sR,100000)==0,"ew08 a fired backface never fires again after a compact reload");
   int same=0;for(var c:j8a.cells.values())if(c.toughness>0&&c.toughness<=3&&c.dose>0){var o=jR2.cells.get(c.ref);check(o!=null&&Math.abs(o.dose-c.dose)<1e-12,"ew08 re-run soft dose equals the first run "+c.ref.pos());same++;}
   check(same>=6,"ew08 soft cells compared: "+same);}
  {var refused=blastAt(150,0,0,0);refused.ray=refused.request.profile().rays();var rback=DestructionJob.load(refused.save(),level);
   check(rback.ray==rback.request.profile().rays()&&rback.cells.isEmpty(),"ew08 a refused blast (ray=rays, no cells) stays finished after reload");
   var rs=new WeaponDestructionService();finish(rback,rs,4,false);check(rs.damage.isEmpty(),"ew08 a reloaded refused blast breaks nothing");}
  {var jetP=new WarheadDestructionProfile(6,9.6,1536,0,28);var thr=DestructionJob.load(new DestructionJob(new DestructionRequest(new UUID(151,1),new UUID(5,5),null,3,Vec3.ZERO,new Vec3(1,0,0),jetP,new Vec3(1,0,0),"face"),0).save(),level);
   check(thr.request.profile().penetration()==28&&thr.jetPending&&thr.corePending,"ew08 header keeps the jet budget and the phases re-arm");}
  {var wet=new DestructionJob(new DestructionRequest(new UUID(152,1),null,null,3,Vec3.ZERO,Vec3.ZERO,WarheadDestructionProfile.he(1)),0);
   wet.contact=true;wet.ray=wet.request.profile().rays();var wref=new DamageCellRef("test:world",0,new net.minecraft.core.BlockPos(1,60,1).asLong());
   var wcell=new DestructionCell(wref,new net.minecraft.world.level.block.state.BlockState(false),0,1.2,List.of(),true,0);wcell.dose=5;wcell.kinetic=true;wet.cells.put(wref,wcell);
   var wback=DestructionJob.load(wet.save(),level);
   check(wback.cells.get(wref).fluid&&Math.abs(wback.cells.get(wref).dose-5)<1e-6,"ew08 a fluid contact cell stays fluid in the compact table");}
  check(lj2.boredReach>0,"ew08 core holes extend the ray travel cut: "+lj2.boredReach);
  {Map<Long,double[]> w=stack(4,6,0);for(int y=-3;y<=3;y++)for(int z=-3;z<=3;z++)put(w,12,y,z,.3,.3,false);
   var ts=new WeaponDestructionService();ts.world=w;Vec3 p0=new Vec3(-.25,.5,.5);
   var tj=new DestructionJob(new DestructionRequest(new UUID(153,1),new UUID(5,5),null,17,p0,new Vec3(1,0,0),new WarheadDestructionProfile(6,30,1536,0,28),new Vec3(1,0,0)),0);
   tj.domains.add(DestructionDomain.terrain(level,p0));finish(tj,ts,512,false);
   // Off the jet line: only blast rays that went down the tunnel can dose these cells (the jet bores (12,0,0) itself).
   double past=layerDose(tj,12)-doseAt(tj,12,0,0);
   check(DestructionSchedule.maxRayTravel(6,0)<12&&tj.boredReach>=4&&past>0,"ew08 rays through the jet tunnel still reach past the plain travel cut: dose at x=12 off-line "+past+" reach "+tj.boredReach);}
  {var cA=new WeaponDestructionService();cA.toughness=9;cA.rawHardness=true;cA.hardness=40;finish(coreJob(6,true,shot),cA,512,false);
   var cB=new WeaponDestructionService();cB.toughness=9;cB.rawHardness=true;cB.hardness=40;finish(coreJob(6,true,shot),cB,512,true);
   check(!cA.damage.isEmpty()&&cA.damage.equals(cB.damage),"ew08 a compact mid-ray reload re-runs the core and lands the same damage");
   var jA=new WeaponDestructionService();jA.toughness=6;finish(jetJob(6,28),jA,512,false);
   var jB=new WeaponDestructionService();jB.toughness=6;finish(jetJob(6,28),jB,512,true);
   check(!jA.damage.isEmpty()&&jA.damage.equals(jB.damage),"ew08 a compact mid-ray reload re-runs the jet and lands the same damage");}
  // EW-08 acceptance 5-2: the TK-001 hull guards hold at the production ray counts of he(2)/he(4)/he(6), too.
  for(double pw:new double[]{2,4,6}){
   int r=WarheadDestructionProfile.he(pw).rays();
   var wallR=new WeaponDestructionService();finish(job(r,0),wallR,64,false);
   var thinR=new WeaponDestructionService();thinR.layer=true;finish(job(r,0),thinR,64,false);
   check(thinR.damage.equals(wallR.damage),"tk001 thin copycat layer = full block at "+r+" rays (he("+pw+"))");
   long holesR=thinR.damage.entrySet().stream().filter(e->e.getKey().pos().getX()==0&&e.getValue()>=60).count();
   check(holesR>=9,"tk001 toughness-6 copycat hull holed at "+r+" rays (he("+pw+")): "+holesR);
   System.out.println("tk001 rays="+r+" holes="+holesR);
  }
  // EW-08 F3: production profiles, 1536 rays against raysForRadius, on the wall and the thin copycat hull.
  // Dose ratio 0.90-1.10, broken cells (damage >= 10 x hardness) ratio 0.85-1.15. Both zero counts as equal.
  System.out.println("F3 RAY_AREA_K="+DestructionSchedule.RAY_AREA_K+" | scene power rays | dose1536 doseR ratio | broken1536 brokenR ratio");
  for(boolean layer:new boolean[]{false,true})for(double pw:new double[]{1,2,4,6,10}){
   var prod=WarheadDestructionProfile.he(pw);
   double[] full=f3(pw,1536,layer),area=f3(pw,prod.rays(),layer);
   double doseRatio=full[0]==0&&area[0]==0?1:area[0]/full[0],brokenRatio=full[1]==0&&area[1]==0?1:area[1]/full[1];
   System.out.println(String.format(java.util.Locale.ROOT,"F3 %s p=%.0f rays=%d | %.1f %.1f %.4f | %.0f %.0f %.4f",layer?"thin":"wall",pw,prod.rays(),full[0],area[0],doseRatio,full[1],area[1],brokenRatio));
   check(doseRatio>=.90&&doseRatio<=1.10,"f3 "+(layer?"thin":"wall")+" he("+pw+") dose ratio "+doseRatio);
   check(brokenRatio>=.85&&brokenRatio<=1.15,"f3 "+(layer?"thin":"wall")+" he("+pw+") broken ratio "+brokenRatio);
  }
  // ABS (2026-10-25): absolute destruction radius.
  check(DestructionMath.absoluteRadius(4)==1&&Math.abs(DestructionMath.absoluteRadius(10)-2.2)<1e-9&&Math.abs(DestructionMath.absoluteRadius(18)-3.96)<1e-9
   &&DestructionMath.absoluteRadius(40)==5.5&&DestructionMath.absoluteRadius(0)==0&&DestructionMath.absoluteRadius(Double.NaN)==0,"abs radius table");
  for(double pw=.5;pw<=40;pw+=.5)check(DestructionMath.absoluteRadius(pw)<DestructionMath.coreRadius(pw),"abs stays absInside the core radius p="+pw);
  {
   // Toughness 1000, hardness 40: rays and core alone break nothing here.
   java.util.function.Supplier<WeaponDestructionService> absArmour=()->{var w=new WeaponDestructionService();w.world=stack(6,1000,0);
    put(w.world,0,0,1,60,-1,false);put(w.world,1,1,0,0,0,true);return w;};
   var sAbs=absArmour.get();var jAbs=finish(absJob(18,null),sAbs,97,false);
   int absInside=checkAbsolute(jAbs,sAbs,jAbs.domains.get(0),0,"abs terrain");
   check(absInside>=60&&jAbs.absoluteCells==absInside,"abs p18 hole in T1000 absArmour: "+absInside);
   // Control: without the zone only the exposed core face (x=0) reaches the T1000 break line; the zone goes deeper.
   var absPlain=absArmour.get();var jp=absJob(18,null);jp.armAbsolute(0);finish(jp,absPlain,97,false);
   long ctrl=absPlain.damage.entrySet().stream().filter(e->e.getValue()>=10000&&e.getKey().pos().getX()>=1).count();
   long deep=sAbs.absolute.stream().filter(k->k.pos().getX()>=1).count();
   check(absPlain.absolute.isEmpty()&&ctrl==0&&deep>=30,"abs control: behind the face T1000 holds without the zone ("+ctrl+"), not with it ("+deep+")");
   check(DestructionJob.load(jAbs.save(),level).commits.stream().filter(x->x.absolute).count()==absInside,"abs flag survives the commit table");
   // Reload in the middle of the absolute phase (full snapshot) gives the same hole.
   // BLAST-5: a step settles up to PHASE_CELLS cells; stop at the first one that moved the cursor.
   var sMid=absArmour.get();var jMid=absJob(18,null);for(int i=0;i<25&&jMid.absoluteIndex==0;i++)jMid.step(sMid,level);
   check(jMid.absolutePending&&jMid.absoluteIndex>0,"abs fixture paused absInside the phase");
   jMid=DestructionJob.load(jMid.save(),level);check(jMid.absolutePending&&jMid.absoluteRadius==jAbs.absoluteRadius,"abs phase cursor survives a snapshot");
   finish(jMid,sMid,97,false);check(sMid.absolute.equals(sAbs.absolute),"abs mid-phase reload invariant");
   // Old saves (no absR) resume without the zone; unknown chunks are skipped, never waited on.
   var old=absJob(18,null);old.armAbsolute(0);check(!DestructionJob.load(old.save(),level).absolutePending,"abs absent in an old save");
   var sCold=absArmour.get();sCold.unknown=true;var jCold=absJob(18,null);for(int i=0;i<5;i++)jCold.step(sCold,level);
   check(!jCold.absolutePending&&jCold.absoluteCells==0,"abs skips unloaded chunks without waiting");
   // Ship hull at shipyard coordinates, rotated 90 degrees about Y: the sphere is the world one around the hit point.
   Vec3 o=new Vec3(28672000.3,64.4,12288000.6);
   var hull=new DestructionDomain(7,"test:world",o,new Vec3(0,0,1),new Vec3(0,1,0),new Vec3(-1,0,0),new AABB(o.x-8,o.y-8,o.z-8,o.x+8,o.y+8,o.z+8));
   var sShip=new WeaponDestructionService();sShip.world=new HashMap<>();
   for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)for(int z=-5;z<=5;z++)
    sShip.world.put(net.minecraft.core.BlockPos.containing(o).offset(x,y,z).asLong(),new double[]{1000,40,0,0});
   var jShip=finish(absJob(22,hull),sShip,97,false);
   int hullCells=checkAbsolute(jShip,sShip,hull,7,"abs ship");
   check(hullCells>=300&&jShip.cells.keySet().stream().allMatch(k->k.shipId()==7),"abs ship hull holed in its own frame: "+hullCells);
  }
  System.out.println("PASS "+checks+" actual-job/math/codec assertions; scenes=wall,reboot,commit-cursor,far-ship,rotation,hardness,ray-budget,overlap-queue,schema1,contact,claim,index,isolation,absolute"+" cells="+baseline.damage.size()+" crater1536="+crater+" crater128="+coarseCrater+" upper/lower="+upper/lower+" front/back="+front/back);
 }
}'''

def network_contract():
    """Protocol 8 retains OP-01 backface as message 1 and adds missile trails as message 2."""
    import re
    net = (ROOT/'src/main/java/com/yourname/radaraddon/munition/runtime/net/MunitionNetwork.java').read_text(encoding='utf-8')
    assert re.search(r'String VERSION = "8";', net), 'munition protocol must be "8" (missile trail packet)'
    assert re.search(r'registerMessage\(0, MunitionBatchPacket\.class', net), 'batch stays message 0'
    assert re.search(r'registerMessage\(1, BackfaceFxPacket\.class', net), 'backface effect is message 1'
    assert re.search(r'registerMessage\(2, MunitionTrailPacket\.class', net), 'missile trail is message 2'
    assert len(re.findall(r'registerMessage\(', net)) == 3, 'exactly three munition messages'
    main_net = (ROOT/'src/main/java/com/yourname/radaraddon/network').glob('*.java')
    assert not any('BackfaceFxPacket' in p.read_text(encoding='utf-8') for p in main_net), 'main channel untouched'
    print('PASS munition network contract: protocol 8, messages 0=batch / 1=backface / 2=trail')

def main():
    network_contract()
    with tempfile.TemporaryDirectory(prefix='radar-destruction-') as tmp:
        root = Path(tmp)
        for name, source in STUBS.items():
            p = root / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(source, encoding='utf-8')
        package = Path('com/yourname/radaraddon/destruction')
        for name in ['DamageCellRef','DestructionCell','DestructionDomain','DestructionMath','DestructionRayHit','DestructionRequest','DestructionSchedule','DestructionTrace','WarheadDestructionProfile','DestructionJob','DestructionCellIndex','ImpactGeometry','BackfaceMath','BackfaceFxPayload','ImpactFace','ImpactSnapshot','ImpactSnapshotStore','ImpactIncident','RuntimeImpactFreeze']:
            (root / package / (name+'.java')).write_text((ROOT/'src/main/java'/package/(name+'.java')).read_text(encoding='utf-8'), encoding='utf-8')
        (root/package/'DestructionTest.java').write_text(HARNESS,encoding='utf-8')
        sources = [str(p) for p in root.rglob('*.java')]
        subprocess.run([tool('javac'),'-encoding','UTF-8','-d',str(root/'out'),*sources],check=True)
        subprocess.run([tool('java'),'-Xmx512m','-cp',str(root/'out'),'com.yourname.radaraddon.destruction.DestructionTest'],check=True)

if __name__ == '__main__':
    main()
