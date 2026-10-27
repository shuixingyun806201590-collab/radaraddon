"""BLAST-3 (user 10-27 "爆炸…要等5分钟才能等到破坏造成伤害", then "不牺牲原效果 但是也能直接优化"): the production
WeaponDestructionService scheduler with a backlog of blasts left in the save, on the queue/commit fixtures.

latency  2000 jobs from the save parked on far unloaded chunks; a fresh 11-blast salvo at a loaded spot, every tick on the
         2 ms floor of a lagging server. Old (347a3357): the 8-slot window crawls through the backlog (2514 ticks); now ~40.
exact    the world after that salvo (blocks left + CBC damage per block) equals running its blasts one at a time in
         arrival order with no backlog: the scheduler changes when blasts run, never what they break. Old: tail rotation
         reordered same-tick overlapping blasts (6513 vs 6520 blocks left, 627 vs 725 damaged cells).
drain    a lease simulation: a leased chunk loads 10 ticks later and unloads once its owners lapse (OWNER_TTL 40). Old: a
         waiting job is revisited every queue/8 = 50 ticks, so its chunk is never loaded when it looks; the backlog never
         drains (latest.log 10-27: blasts settled 750k-2.8M ticks late). Now every job settles, each far block breaks once,
         and at most MAX_LEASING_JOBS jobs from the save hold leases at a time.
inversion a blast from the save holding a new salvo (F1) runs at once although 300 heavy blasts of this session keep every
         slot busy: it is promoted into this session's slots (and may lease past the cap). Without that: 923 ticks vs 86.
index    DestructionHoldIndex.held == DestructionJob.heldBack on random queues (overlap, start, ticks, arrival, contacts,
         future pulses, removals, a moved centre).
Run: python tools/ai/test_weapon_destruction_backlog.py
"""
from test_weapon_destruction_commit import execute
from test_weapon_destruction_queue import FIXTURES as QUEUE_FIXTURES

FIXTURES = dict(QUEUE_FIXTURES)
FIXTURES['com/yourname/radaraddon/munition/terrain/AmmoChunkLeases.java'] = '''package com.yourname.radaraddon.munition.terrain;
import java.util.*;import net.minecraft.world.level.ChunkPos;
/** Ticket system stand-in: owners lapse 40 ticks after their last request; a chunk loads loadDelay ticks after its lease began, unloads when no owner is left. */
public class AmmoChunkLeases {
 public static final Set<Object> held=new HashSet<>();
 public static final Map<Long,Map<Object,Long>> leases=new HashMap<>();public static final Map<Long,Long> since=new HashMap<>();
 public static long now;public static int requests,maxLeased;public static int loadDelay=Integer.MAX_VALUE;
 public static void reset(){held.clear();leases.clear();since.clear();now=0;requests=0;maxLeased=0;loadDelay=Integer.MAX_VALUE;}
 public static boolean request(Object l,Object id,Object pos,LeasePurpose p){requests++;held.add(id);long k=((ChunkPos)pos).toLong();
  leases.computeIfAbsent(k,x->new HashMap<>()).put(id,now+40);since.putIfAbsent(k,now);return true;}
 public static void release(Object l,Object id,LeasePurpose p){held.remove(id);for(var m:leases.values())m.remove(id);}
 public static void sim(Set<Long> unloaded,long tick){
  now=tick;Set<Object> owners=new HashSet<>();
  for(var it=leases.entrySet().iterator();it.hasNext();){var e=it.next();e.getValue().values().removeIf(x->x<=tick);long k=e.getKey();
   long key=(long)ChunkPos.getX(k)<<32|ChunkPos.getZ(k)&0xffffffffL;
   if(e.getValue().isEmpty()){it.remove();since.remove(k);unloaded.add(key);continue;}
   owners.addAll(e.getValue().keySet());if(tick-since.get(k)>=loadDelay)unloaded.remove(key);}
  maxLeased=Math.max(maxLeased,owners.size());
 }
}'''

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import rbasamoyai.createbigcannons.CreateBigCannons;
public class BacklogTest {
 static int checks;static ServerLevel level;static WeaponDestructionService service;static java.lang.reflect.Field start;
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static BlockPos pos(int x,int y,int z){return new BlockPos(x,y,z);}
 static void scene()throws Exception{
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);AmmoChunkLeases.reset();CreateBigCannons.BLOCK_DAMAGE.reset();
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=false;com.yourname.radaraddon.combat.MunitionAirburst.centers.clear();
  start=WeaponDestructionService.class.getDeclaredField("tickStartNanos");start.setAccessible(true);
  // The spot the salvo digs into.
  for(int x=-12;x<=44;x++)for(int y=54;y<=59;y++)for(int z=-10;z<=10;z++)level.blocks.put(pos(x,y,z).asLong(),new BlockState(false));
 }
 /** Production enqueue (arrival order + hold index) when the service has it, else the old direct add. */
 static void enqueue(DestructionJob j,boolean fromSave){
  try{var m=WeaponDestructionService.class.getDeclaredMethod("enqueue",DestructionJob.class);m.setAccessible(true);
   if(fromSave){var f=DestructionJob.class.getDeclaredField("background");f.setAccessible(true);f.setBoolean(j,true);}
   m.invoke(service,j);}
  catch(NoSuchMethodException e){service.jobs.add(j);}catch(ReflectiveOperationException e){throw new RuntimeException(e);}
 }
 static DestructionJob job(int x,long created,long seed){
  var r=new DestructionRequest(new UUID(x,seed),null,null,seed,Vec3.atCenterOf(pos(x,60,0)),Vec3.ZERO,new WarheadDestructionProfile(18,6,128,0));
  var j=new DestructionJob(r,created);j.domains.add(DestructionDomain.terrain(level,r.center()));return j;
 }
 /** A blast from an earlier session: rays done, its one commit cell in its own far chunk, which is not loaded. */
 static DestructionJob farParked(int i){
  int x=4000+i*48;level.blocks.put(pos(x,60,0).asLong(),new BlockState(false));var j=job(x,10+i%50,i);
  var c=service.sample(level,j,j.domains.get(0),pos(x,60,0));c.absolute=true;j.ray=j.request.profile().rays();
  level.unloaded.add((long)(x>>4)<<32);return j;
 }
 static DestructionJob salvoJob(int i,long t0){var j=job(i*3,t0+i/4,1000+i);j.secondaryPending=true;j.armAbsolute(4);return j;}
 static List<DestructionJob> salvo(long t0){List<DestructionJob> s=new ArrayList<>();for(int i=0;i<11;i++){var j=salvoJob(i,t0);s.add(j);enqueue(j,false);}return s;}
 static void tick(long now,boolean lag)throws Exception{
  AmmoChunkLeases.sim(level.unloaded,now);level.tick=now;
  WeaponDestructionService.tickStart(new TickEvent.ServerTickEvent(TickEvent.Phase.START,level.getServer()));
  if(lag)start.setLong(null,System.nanoTime()-44_000_000L); // 44 ms of the tick already used: the 2 ms floor
  WeaponDestructionService.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,level.getServer()));
 }
 static long settle(List<DestructionJob> js,long from,long max,boolean lag)throws Exception{
  for(long t=from;t<from+max;t++){tick(t,lag);if(js.stream().noneMatch(service.jobs::contains))return t-from;}
  return Long.MAX_VALUE;
 }
 static void latency()throws Exception{
  scene();for(int i=0;i<2000;i++)enqueue(farParked(i),true);
  long t=settle(salvo(100_000),100_000,4000,true);
  System.out.println("latency: salvo of 11 behind 2000 parked blasts from the save, 2 ms budget: "+t+" ticks");
  check(t<=120,"a fresh salvo behind 2000 parked blasts settles within 120 ticks on the 2 ms floor (old: 2514): "+t);
  check(service.jobs.size()==2000,"the backlog is still all there (nothing dropped)");
 }
 static void exact()throws Exception{
  scene();for(int i=0;i<300;i++)enqueue(farParked(i),true);
  check(settle(salvo(100_000),100_000,6000,true)<6000,"salvo settles");
  var blocks=new HashSet<>(level.blocks.keySet());var damage=new HashMap<>(CreateBigCannons.BLOCK_DAMAGE.accumulated);
  scene();long t=200_000;
  for(int i=0;i<11;i++){var j=salvoJob(i,100_000);enqueue(j,false);t+=settle(List.of(j),t,6000,false)+1;}
  for(int i=0;i<300;i++)level.blocks.put(pos(4000+i*48,60,0).asLong(),new BlockState(false)); // the backlog's untouched cells
  System.out.println("exact: blocks left "+blocks.size()+" vs one-at-a-time "+level.blocks.size()+", damaged cells "+damage.size()+" vs "+CreateBigCannons.BLOCK_DAMAGE.accumulated.size());
  check(blocks.equals(level.blocks.keySet()),"blocks left equal the salvo run one blast at a time in arrival order");
  check(damage.equals(CreateBigCannons.BLOCK_DAMAGE.accumulated),"CBC damage per block equals the one-at-a-time run");
 }
 static void drain()throws Exception{
  scene();AmmoChunkLeases.loadDelay=10;List<DestructionJob> old=new ArrayList<>();
  for(int i=0;i<400;i++){var j=farParked(i);old.add(j);enqueue(j,true);}
  long t=settle(old,1000,20_000,false);
  System.out.println("drain: 400 blasts from the save, chunk loads 10 ticks after its lease: "+(t==Long.MAX_VALUE?"never":t+" ticks")+", most jobs leasing at once "+AmmoChunkLeases.maxLeased);
  check(t<20_000,"every waiting blast from the save settles once its chunk is leased and loaded (old: never)");
  int left=0;for(int i=0;i<400;i++)if(level.blocks.containsKey(pos(4000+i*48,60,0).asLong()))left++;
  check(left==0&&level.destroyed==400,"each far block breaks exactly once: "+left+" left, "+level.destroyed+" destroyed");
  check(AmmoChunkLeases.maxLeased<=DestructionSchedule.MAX_LEASING_JOBS,"at most MAX_LEASING_JOBS blasts from the save lease at once: "+AmmoChunkLeases.maxLeased);
 }
 /**
  * Priority inversion: a blast from the save (unstarted, older) overlaps the node the salvo hits, while this session's slots are
  * busy elsewhere. It holds the salvo (F1), so it must run now as urgent, not only when nothing of this session can.
  */
 static void inversion()throws Exception{
  scene();var stale=job(0,50,77);enqueue(stale,true);
  var s=salvo(100_000);
  // 300 heavy independent blasts of this session elsewhere, after the salvo: this session's slots stay busy for thousands of ticks.
  for(int i=0;i<300;i++){
   var r=new DestructionRequest(new UUID(9,i),null,null,i,Vec3.atCenterOf(pos(2000+i*40,90,0)),Vec3.ZERO,new WarheadDestructionProfile(18,12,1536,0));
   var j=new DestructionJob(r,100_000);j.domains.add(DestructionDomain.terrain(level,r.center()));enqueue(j,false);
  }
  long t=settle(s,100_000,3000,true);
  System.out.println("inversion: salvo held by a blast from the save behind 300 busy blasts of this session: "+(t==Long.MAX_VALUE?"not settled":t+" ticks"));
  check(t<=300,"a blast from the save that holds new hits runs at once (priority inheritance)");
  check(!service.jobs.contains(stale),"the old blast settled first (F1 order kept)");
 }
 public static void main(String[]a)throws Exception{
  scene();for(int i=0;i<4;i++)tick(i,false);
  if(a.length==0||a[0].equals("latency"))latency();
  if(a.length==0||a[0].equals("exact"))exact();
  if(a.length==0||a[0].equals("drain"))drain();
  if(a.length==0||a[0].equals("inversion"))inversion();
  System.out.println("PASS "+checks+" backlog scheduler assertions");
 }
}'''

INDEX = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.world.phys.Vec3;
public class HoldIndexTest {
 public static void main(String[]a){
  Random r=new Random(7);int cases=0,heldCount=0;
  for(int round=0;round<300;round++){
   var index=new DestructionHoldIndex();List<DestructionJob> queue=new ArrayList<>();long now=1000;
   int n=2+r.nextInt(40);
   for(int i=0;i<n;i++){
    double radius=r.nextInt(5)==0?40:1+r.nextDouble()*12;
    var req=new DestructionRequest(new UUID(round,i),null,null,i,new Vec3(r.nextInt(120)-60+r.nextDouble(),60+r.nextInt(20),r.nextInt(120)-60),Vec3.ZERO,new WarheadDestructionProfile(10,Math.min(48,radius),128,0));
    var j=new DestructionJob(req,990+r.nextInt(6));j.seq=i;
    if(r.nextInt(8)==0)j.contact=true;
    if(r.nextInt(6)==0)j.notBeforeTick=now+1+r.nextInt(50);
    if(r.nextInt(4)==0)j.ray=1; // started
    queue.add(j);index.add(j);
   }
   // removals and a moved centre, as the service does them
   for(int k=0;k<3&&queue.size()>2;k++){var x=queue.remove(r.nextInt(queue.size()));index.remove(x);x.gone=true;}
   var moved=queue.get(r.nextInt(queue.size()));
   moved.request=new DestructionRequest(moved.request.id(),null,null,1,new Vec3(r.nextInt(120)-60,64,r.nextInt(120)-60),Vec3.ZERO,moved.request.profile());index.add(moved);
   for(var j:queue){
    boolean linear=DestructionJob.heldBack(queue,j,now),grid=index.held(j,now);
    if(linear!=grid)throw new AssertionError("round "+round+" job "+j.seq+": heldBack "+linear+" index "+grid);
    cases++;if(linear)heldCount++;
   }
  }
  if(heldCount<cases/10||heldCount>cases*9/10)throw new AssertionError("random queues too one-sided: "+heldCount+"/"+cases);
  System.out.println("PASS hold index == heldBack on "+cases+" jobs in 300 random queues ("+heldCount+" held)");
 }
}'''


if __name__ == '__main__':
    result = execute(harness=HARNESS, class_name='BacklogTest', extra_stubs=FIXTURES)
    print(result.stdout, end=''); assert result.returncode == 0, result.stderr
    result = execute(harness=INDEX, class_name='HoldIndexTest', extra_stubs=FIXTURES)
    print(result.stdout, end=''); assert result.returncode == 0, result.stderr
    for mode, reason in [('latency', 'a fresh salvo behind 2000 parked blasts'),
                         ('exact', 'blocks left equal the salvo run one blast at a time'),
                         ('drain', 'every waiting blast from the save settles')]:
        result = execute(old=True, old_rev='347a3357', harness=HARNESS, class_name='BacklogTest', extra_stubs=FIXTURES, args=[mode])
        print(result.stdout, end='')
        assert result.returncode != 0 and reason in result.stderr, result.stdout + result.stderr
        print('Pre-BLAST Service + Job counterexample CONFIRMED: ' + mode)
