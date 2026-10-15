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
 public long asLong(){return ((long)x&0x3ffffff)<<38|((long)z&0x3ffffff)<<12|((long)y&0xfff);}
 public static BlockPos of(long p){return new BlockPos((int)(p>>38),(int)(p<<52>>52),(int)(p<<26>>38));}
}''',
'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
import net.minecraft.core.BlockPos;
public class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double a,double b,double c,double d,double e,double f){minX=a;minY=b;minZ=c;maxX=d;maxY=e;maxZ=f;}
 public AABB(Vec3 a,Vec3 b){this(a.x,a.y,a.z,b.x,b.y,b.z);}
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
 public static Vec3 pointToLocal(Object ship,Vec3 p,boolean render){return new Vec3(100+p.y,200-p.x,300+p.z);}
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
 public boolean unknown;public int axis;public double hardness=1;public int depth=7;
 public final Map<DamageCellRef,Integer> damage=new HashMap<>();
 DestructionCell sample(ServerLevel level,DestructionJob job,DestructionDomain d,BlockPos p){
  if(unknown)return null;
  var ref=new DamageCellRef(d.dimension,d.shipId,p.asLong());var old=job.cells.get(ref);if(old!=null)return old;
  if(job.wasAir(d,p))return EMPTY;
  int front=axis==0?p.getX():axis==1?p.getY():p.getZ();
  int side=axis==0?p.getY():p.getX(); int side2=axis==2?p.getY():p.getZ();
  boolean solid=front>=0&&front<depth&&Math.abs(side)<13&&Math.abs(side2)<13;
  if(!solid){job.rememberAir(d,p);return EMPTY;}
  var cell=new DestructionCell(ref,new BlockState(!solid),0,solid?hardness:0,solid?List.of(new AABB(0,0,0,1,1,1)):List.of(),false);
  job.cells.put(ref,cell);return cell;
 }
 boolean filterEvents(ServerLevel l,DestructionJob j){return true;}
 void secondary(ServerLevel l,DestructionJob j){}
 boolean prepareCookoff(ServerLevel l,DestructionJob j){throw new AssertionError("cookoff preparation belongs to live-level integration");}
 boolean resolveDomains(ServerLevel l,DestructionJob j){return false;}
 boolean commit(ServerLevel l,DestructionJob j,DestructionCell c){if(unknown)return false;if(!c.stale)damage.merge(c.ref,(int)c.dose,Integer::sum);return true;}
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
  var frame=DestructionDomain.ship(level,new Object(),new Vec3(2,3,4));
  Vec3 local=frame.origin.add(frame.vector(new Vec3(5,-2,7))),backVec=frame.worldOffset(local);
  check(backVec.subtract(new Vec3(5,-2,7)).lengthSqr()<1e-12,"frozen rotated ship transform round trip");
  // VS shipyard storage sits near +-2.8e7: a position-derived DDA cell stalled there and threw.
  java.util.Random far=new java.util.Random(5);
  for(int k=0;k<40;k++){
   Vec3 c=new Vec3(-28672000+far.nextDouble()*200,64+far.nextDouble()*10,12288000+far.nextDouble()*200);
   var fj=new DestructionJob(new DestructionRequest(new UUID(3,k),null,null,far.nextLong(),c,Vec3.ZERO,new WarheadDestructionProfile(10,16,1536,0)),0);
   fj.domains.add(DestructionDomain.terrain(level,c));finish(fj,new WeaponDestructionService(),4096,false);check(fj.ray==1536,"far shipyard ray finished "+k);}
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
  check(DestructionJob.heldBack(queue,later),"later overlapping job waits while earlier is still queued");
  earlier.ray=12;
  check(DestructionJob.heldBack(queue,later),"later still waits after earlier has started rays");
  queue.remove(earlier);
  check(!DestructionJob.heldBack(queue,later),"later runs after earlier leaves the queue");
  later.ray=3;queue.addFirst(earlier);
  check(!DestructionJob.heldBack(queue,later),"a later job that already started is not held");
  var farJob=new DestructionJob(new DestructionRequest(new UUID(41,3),null,null,3,new Vec3(80,0,0),Vec3.ZERO,WarheadDestructionProfile.he(2)),0);
  var split=new ArrayDeque<DestructionJob>();split.add(earlier);split.add(farJob);
  check(!DestructionJob.heldBack(split,farJob),"separated jobs do not wait");
  check(DestructionSchedule.throttleRays(1536,8)==768,"backlog halves the ray count");
  check(DestructionSchedule.shipWaitExpired(200)&&!DestructionSchedule.shipWaitExpired(199),"a ship without bounds times out");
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
  System.out.println("PASS scenes=wall,reboot,commit-cursor,far-ship,rotation,hardness,ray-budget,overlap-queue,schema1,contact,claim,index,isolation classes=DestructionSchedule,DestructionJob,DestructionCellIndex,WarheadDestructionProfile,DestructionMath,DestructionDomain checks="+checks+" cells="+baseline.damage.size()+" crater1536="+crater+" crater128="+coarseCrater+" upper/lower="+upper/lower+" front/back="+front/back);
 }
}'''

def main():
    with tempfile.TemporaryDirectory(prefix='radar-destruction-') as tmp:
        root = Path(tmp)
        for name, source in STUBS.items():
            p = root / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(source, encoding='utf-8')
        package = Path('com/yourname/radaraddon/destruction')
        for name in ['DamageCellRef','DestructionCell','DestructionDomain','DestructionMath','DestructionRayHit','DestructionRequest','DestructionSchedule','WarheadDestructionProfile','DestructionJob','DestructionCellIndex']:
            (root / package / (name+'.java')).write_text((ROOT/'src/main/java'/package/(name+'.java')).read_text(encoding='utf-8'), encoding='utf-8')
        (root/package/'DestructionTest.java').write_text(HARNESS,encoding='utf-8')
        sources = [str(p) for p in root.rglob('*.java')]
        subprocess.run([tool('javac'),'-encoding','UTF-8','-d',str(root/'out'),*sources],check=True)
        subprocess.run([tool('java'),'-Xmx512m','-cp',str(root/'out'),'com.yourname.radaraddon.destruction.DestructionTest'],check=True)

if __name__ == '__main__':
    main()
