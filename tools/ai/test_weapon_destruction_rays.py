"""BLAST-5: the faster blast-ray walk gives the same blast, bit for bit.

Runs the same scenes on this tree and on the pre-BLAST-5 Service + Job (git c13b0673), through the production
WeaponDestructionService / DestructionJob in the CBC/Forge/VS fixtures of test_weapon_destruction_commit.py, and
compares every cell's dose (raw double bits), the commit table, the blocks destroyed and CBC's accumulated damage:
- ground blasts (surface, buried, air burst) over dirt, stone, iron, glass-like, toughness-0 blocks, water, bedrock;
- a jet (shaped charge) with a directional profile, core and absolute zone (weapon blasts through submit);
- a ship hull overlapping the ground (cell faces coincide: ties between domains) and a rotated hull;
- a chunk that is not loaded while the rays run (the job waits, then the chunk loads);
- checkpoints mid-ray (compact) and mid-ray-0 (full snapshot), reloaded and finished;
- a salvo of overlapping blasts through Service.tick (F1 order);
- open sky: sections that hold no block are crossed without reading cells (fixture LevelChunkSection.hasOnlyAir).
Mutants (a ray stopped with energy left, a hull left out of the merged walk, domain ties broken the other way, a section with
blocks taken for open sky) must change the result.
Fixture timing only; not game acceptance.
"""
import hashlib
import sys
from test_weapon_destruction_commit import execute
from test_weapon_destruction_backlog import FIXTURES

BEFORE = 'c13b0673'

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraftforge.event.TickEvent;
public class RayIdentity {
 static ServerLevel level;static WeaponDestructionService service;
 static BlockState mat(double h,double t){var s=new BlockState(false);s.hardness=h;s.toughness=t;return s;}
 static BlockState DIRT,STONE,IRON,GLASS,ZERO,WATER,BEDROCK,HULL;
 static void put(int x,int y,int z,BlockState s){level.blocks.put(new BlockPos(x,y,z).asLong(),s);}
 static void world(){
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);level.tick=1000;
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  rbasamoyai.createbigcannons.CreateBigCannons.BLOCK_DAMAGE.reset();
  DIRT=mat(.5,1.5);STONE=mat(1.5,6);IRON=mat(3,19);GLASS=mat(.3,.3);ZERO=mat(.6,0);HULL=mat(3,19);
  WATER=new BlockState(false);WATER.fluid=true;BEDROCK=mat(3,19);BEDROCK.speed=-1;
  for(int x=-56;x<=56;x++)for(int z=-56;z<=56;z++){
   for(int y=20;y<=55;y++)put(x,y,z,y==30?BEDROCK:STONE);
   for(int y=56;y<=59;y++)put(x,y,z,DIRT);
  }
  for(int x=4;x<=9;x++)for(int y=52;y<=58;y++)for(int z=-3;z<=3;z++)put(x,y,z,WATER);           // pond
  for(int y=60;y<=66;y++)for(int z=-6;z<=6;z++){put(-7,y,z,IRON);put(-8,y,z,IRON);}               // iron wall
  for(int x=-4;x<=-1;x++)for(int y=60;y<=62;y++)put(x,y,9,GLASS);                                   // glass row
  for(int x=2;x<=5;x++)for(int y=60;y<=61;y++)put(x,y,-9,ZERO);                                     // toughness 0
 }
 static DestructionJob submit(long id,Vec3 at,WarheadDestructionProfile p,Vec3 dir,Vec3 incident){
  var r=new DestructionRequest(new UUID(77,id),new UUID(78,id),null,id*7919L,at,dir,p,incident,"none");
  service.submit(level,r);
  for(var j:service.jobs)if(j.request.id().equals(r.id()))return j;
  throw new AssertionError("submit refused "+id);
 }
 static void finish(DestructionJob j){
  for(int i=0;i<50_000_000;i++)if(j.step(service,level)){service.jobs.remove(j);return;}
  throw new AssertionError("job never finished");
 }
 static String digest(String name,Collection<DestructionJob> jobs){
  List<String> rows=new ArrayList<>();
  for(var j:jobs)for(var c:j.cells.values())if(c.dose!=0)rows.add(c.ref.dimension()+"/"+c.ref.shipId()+"/"+c.ref.position()+"="+Long.toHexString(Double.doubleToRawLongBits(c.dose))+(c.bored?"b":"")+(c.absolute?"a":""));
  Collections.sort(rows);
  List<String> table=new ArrayList<>();for(var j:jobs)if(j.commits!=null)for(var c:j.commits)table.add(c.ref.shipId()+"/"+c.ref.position()+(c.committed?"c":"")+(c.stale?"s":""));
  var cbc=new TreeMap<>(rbasamoyai.createbigcannons.CreateBigCannons.BLOCK_DAMAGE.accumulated);
  var left=new TreeMap<Long,String>();for(var e:level.blocks.entrySet())left.put(e.getKey(),String.valueOf(System.identityHashCode(e.getValue())==0?0:kind(e.getValue())));
  return name+" dosed="+rows.size()+" doses="+rows.hashCode()+" table="+table.size()+":"+table.hashCode()+" destroyed="+level.destroyed+" cbc="+cbc.hashCode()+" left="+left.size()+":"+left.hashCode();
 }
 static int kind(BlockState s){return s==DIRT?1:s==STONE?2:s==IRON?3:s==GLASS?4:s==ZERO?5:s==WATER?6:s==BEDROCK?7:s==HULL?8:9;}
 static String one(String name,long id,Vec3 at,WarheadDestructionProfile p,Vec3 dir,Vec3 incident){
  world();var j=submit(id,at,p,dir,incident);finish(j);return digest(name,List.of(j));
 }
 public static void main(String[] a)throws Exception{
  List<String> out=new ArrayList<>();
  Vec3 down=new Vec3(0,-1,0);
  out.add(one("surface he18",1,new Vec3(0.5,60.0,0.5),WarheadDestructionProfile.he(18),down,down));
  out.add(one("surface he30",2,new Vec3(3.2,60.4,-1.7),WarheadDestructionProfile.he(30),down,down));
  out.add(one("buried he24",3,new Vec3(-2.5,47.5,4.5),WarheadDestructionProfile.he(24),down,down));
  out.add(one("air he12",4,new Vec3(1.5,68.3,-0.5),WarheadDestructionProfile.he(12),down,down));
  out.add(one("pond he16",5,new Vec3(6.5,59.6,0.5),WarheadDestructionProfile.he(16),down,down));
  out.add(one("wall he20",6,new Vec3(-5.5,61.5,0.5),WarheadDestructionProfile.he(20),new Vec3(-1,0,0),new Vec3(-1,0,0)));
  Vec3 slant=new Vec3(.3,-.8,.5).normalize();
  out.add(one("jet directed",7,new Vec3(0.5,60.2,0.5),WarheadDestructionProfile.he(18).directed().withPenetration(80),slant,slant));
  out.add(one("contact-less cookoff-like",8,new Vec3(-20.5,59.9,20.5),new WarheadDestructionProfile(14,22.4,1536,0),Vec3.ZERO,null));
  // Ship hull overlapping the ground: VsPhysics fixture maps world x to x+1000000 with no rotation, so hull and ground faces coincide.
  {world();for(int x=-6;x<=6;x++)for(int z=-4;z<=4;z++){put(1000000+x,57,z,HULL);put(1000000+x,63,z,HULL);}
   for(int x=-6;x<=6;x++)for(int y=57;y<=63;y++){put(1000000+x,y,-4,HULL);put(1000000+x,y,4,HULL);}
   var j=submit(9,new Vec3(0.5,60.5,0.5),WarheadDestructionProfile.he(18),down,down);
   j.domains.add(DestructionDomain.ship(level,com.yourname.radaraddon.vs2.VsPhysics.SHIP,j.request.center()));
   finish(j);out.add(digest("grounded hull",List.of(j)));}
  // A hull rotated 30 degrees about Y at shipyard coordinates, built straight as a frame.
  {world();Vec3 o=new Vec3(2000000.4,80.3,0.7);double c=Math.cos(Math.PI/6),s=Math.sin(Math.PI/6);
   for(int x=-8;x<=8;x++)for(int z=-5;z<=5;z++){put(2000000+x,76,z,HULL);put(2000000+x,77,z,DIRT);}
   for(int x=-8;x<=8;x++)for(int y=76;y<=84;y++){put(2000000+x,y,-5,HULL);put(2000000+x,y,5,HULL);}
   var j=submit(10,new Vec3(0.5,63.5,0.5),WarheadDestructionProfile.he(20),down,down);
   j.domains.add(new DestructionDomain(7,"test:world",o,new Vec3(c,0,-s),new Vec3(0,1,0),new Vec3(s,0,c),new AABB(o.x-12,o.y-10,o.z-10,o.x+12,o.y+10,o.z+10)));
   finish(j);out.add(digest("rotated hull",List.of(j)));}
  // A chunk in reach is not loaded while the rays run, then loads.
  {world();level.unloaded.add((long)(-2)<<32|(0&0xffffffffL));level.unloaded.add((long)1<<32|((-2)&0xffffffffL));
   var j=submit(11,new Vec3(0.5,60.0,0.5),WarheadDestructionProfile.he(18),down,down);
   boolean early=false;for(int i=0;i<4000&&!early;i++)early=j.step(service,level);
   level.unloaded.clear();if(!early)finish(j);else service.jobs.remove(j);out.add(digest(early?"unloaded chunk (never waited)":"unloaded chunk",List.of(j)));}
  // Checkpoints: mid-ray (compact, re-runs) and inside ray 0 (full snapshot).
  {world();var j=submit(12,new Vec3(0.5,60.0,0.5),WarheadDestructionProfile.he(18),down,down);
   for(int i=0;i<100000&&j.ray<40;i++)j.step(service,level);
   var back=DestructionJob.load(j.save(),level);service.jobs.remove(j);INDEX(j);service.jobs.add(back);finish(back);out.add(digest("checkpoint mid-ray",List.of(back)));}
  // Inside ray 0, after it took a dose: a glass block on its line, then the chunk edge (every other chunk unloaded) stops it.
  {world();var p=WarheadDestructionProfile.he(12);double[] d=new double[3];DestructionMath.direction(0,p.rays(),13*7919L,d);
   Vec3 o=new Vec3(8.5,100.5,8.5);BlockPos g=BlockPos.containing(o.add(d[0]*3,d[1]*3,d[2]*3));
   for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)put(g.getX()+x,g.getY()+y,g.getZ()+z,GLASS);
   for(int cx=-3;cx<=3;cx++)for(int cz=-3;cz<=3;cz++)if(cx!=0||cz!=0)level.unloaded.add((long)cx<<32|(cz&0xffffffffL));
   var r=new DestructionRequest(new UUID(77,13),null,null,13*7919L,o,Vec3.ZERO,p,null,"none");service.submit(level,r);
   DestructionJob j=null;for(var x:service.jobs)if(x.request.id().equals(r.id()))j=x;
   for(int i=0;i<100000&&!(j.ray==0&&j.t>=0&&j.waits>0);i++)j.step(service,level);
   boolean paused=j.ray==0&&j.t>=0&&j.waits>0;
   var back=paused?DestructionJob.load(j.save(),level):j;if(paused){service.jobs.remove(j);INDEX(j);service.jobs.add(back);}level.unloaded.clear();
   finish(back);out.add(digest(paused?"checkpoint ray 0":"checkpoint ray 0 (never waited)",List.of(back)));}
  // Salvo of overlapping blasts through the scheduler (F1 arrival order).
  {world();List<DestructionJob> salvo=new ArrayList<>();
   for(int i=0;i<6;i++)salvo.add(submit(20+i,new Vec3(i*3-7.5,60.0,(i%2)*4-1.5),WarheadDestructionProfile.he(16),down,down));
   for(long t=1001;t<200000&&!service.jobs.isEmpty();t++){level.tick=t;WeaponDestructionService.tickStart(new TickEvent.ServerTickEvent(TickEvent.Phase.START,level.getServer()));WeaponDestructionService.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,level.getServer()));}
   if(!service.jobs.isEmpty())throw new AssertionError("salvo never finished");
   out.add(digest("salvo F1",salvo));}
  for(var s:out)System.out.println(s);
 }
 static void INDEX(DestructionJob j){try{var f=WeaponDestructionService.class.getDeclaredField("INDEX");f.setAccessible(true);((DestructionCellIndex)f.get(null)).remove(j);}catch(Exception e){throw new RuntimeException(e);}}
}'''


def run(old=False, mutate=None):
    mutants = None
    if mutate:
        import test_weapon_destruction_commit as c
        src = (c.ROOT/'src/main/java'/c.PKG/'DestructionJob.java').read_text(encoding='utf-8')
        assert src.count(mutate[0]) == 1, 'mutation anchor'
        mutants = {'DestructionJob': src.replace(mutate[0], mutate[1])}
    r = execute(old=old, old_rev=BEFORE, harness=HARNESS, class_name='RayIdentity', extra_stubs=FIXTURES, timeout=900, mutants=mutants)
    assert r.returncode == 0, r.stdout + r.stderr[-3000:]
    return [line for line in r.stdout.splitlines() if ' dosed=' in line]


def main():
    now, before = run(), run(old=True)
    assert len(now) == len(before) == 14, (now, before)
    for a, b in zip(now, before):
        print(a)
        assert a == b, 'BLAST-5 changed a blast:\n now    ' + a + '\n before ' + b
        assert ' dosed=0 ' not in a and 'never waited' not in a, 'scene does not test what it says: ' + a
    print('PASS %d scenes identical to %s (doses bit for bit, commit table, blocks, CBC damage)' % (len(now), BEFORE))
    # The comparison sees a ray that stops while it still has energy, and a hull left out of the merged walk.
    for label, mutation, must in (
            ('stops at energy 4, not 0', ('*.65<=0)break;', '*.65<=4)break;'), None),
            ('walks the first domain only', ('for(int i=0;i<rLive.length;i++)if(rLive[i]&&rt[i]<at)', 'for(int i=0;i<1;i++)if(rLive[i]&&rt[i]<at)'),
             ('grounded hull', 'rotated hull')),
            ('breaks entry ties to the later domain', ('if(rLive[i]&&rt[i]<at)', 'if(rLive[i]&&rt[i]<=at)'), ('grounded hull',)),
            ('takes a section with blocks for open sky', ('if(!service.emptySection(level,frame,x,y,z))return false;', ''), None)):
        changed = [a.split(' dosed')[0] for a, b in zip(run(mutate=mutation), before) if a != b]
        assert changed and (must is None or set(changed) == set(must)), (label, changed)
        print('Mutant (%s) CAUGHT: %s' % (label, ', '.join(changed)))


if __name__ == '__main__':
    main()
