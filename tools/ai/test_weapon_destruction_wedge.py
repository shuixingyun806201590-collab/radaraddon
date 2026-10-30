"""BLAST-6 wedge (user 10-30 "武器的破坏和造成伤害的线程又卡死一直卡死…重启能解决"): one destruction job that waits on something
that never becomes ready kept the job, its EVENT leases and its F1 hold for ever. A started job holds every later blast whose box
overlaps it, and a held blast holds the later ones overlapping it, so a whole battle area stopped breaking blocks until restart.
Production WeaponDestructionService + DestructionJob on the queue/commit fixtures (no copied scheduler).

ship      a hull that unloads mid-commit while VS still lists it: commit() had no ship wait (TK-001 invariant 3). Old: never.
lease     a terrain chunk whose lease is refused (backpressure / bounds): parked for ever. Now: expired after the stall timeout.
loads     a lease granted but the chunk never loads (ticket table full): same, and the job's leases are released.
cookoff   a cook-off pulse whose ship is unloaded but listed: waited for ever. Now: abandoned at the stall timeout.
dimension a commit cell in a dimension that no longer exists: waited for ever. Now: skipped at the stall timeout.
kick      the stall timeout off: the wedge stays (proof it is the timeout that heals), then /radar_destruction kick heals it.
watchdog  the timeout off: one WARN a minute names the queue, the wait reasons and the oldest job.
slow      a job that waits on chunk after chunk (each wait shorter than the timeout, all of them longer) is never expired and its
          world (blocks + CBC damage) equals the run with every chunk loaded: the clock resets on progress.
Mutants: no ship wait in commit; expired job still waits in sample; expired job parked again; clock never reset on progress.
Old (origin/release/0.1.4C-20261028, the build on the server): ship, lease and cookoff never settle.
Run: python tools/ai/test_weapon_destruction_wedge.py
"""
from test_weapon_destruction_commit import execute, STUBS, ROOT, PKG
from test_weapon_destruction_queue import FIXTURES as QUEUE_FIXTURES

FIXTURES = dict(QUEUE_FIXTURES)
FIXTURES['com/yourname/radaraddon/munition/terrain/AmmoChunkLeases.java'] = '''package com.yourname.radaraddon.munition.terrain;
import java.util.*;import net.minecraft.world.level.ChunkPos;
/** Ticket stand-in: refuse = every request rejected; a chunk loads loadDelay ticks after its lease began, unloads when no owner is left. */
public class AmmoChunkLeases {
 public static final Set<Object> held=new HashSet<>();public static boolean refuse;
 public static final Map<Long,Map<Object,Long>> leases=new HashMap<>();public static final Map<Long,Long> since=new HashMap<>();
 public static long now;public static int loadDelay=Integer.MAX_VALUE;
 public static void reset(){held.clear();leases.clear();since.clear();now=0;loadDelay=Integer.MAX_VALUE;refuse=false;}
 public static boolean request(Object l,Object id,Object pos,LeasePurpose p){if(refuse)return false;held.add(id);long k=((ChunkPos)pos).toLong();
  leases.computeIfAbsent(k,x->new HashMap<>()).put(id,now+40);since.putIfAbsent(k,now);return true;}
 public static void release(Object l,Object id,LeasePurpose p){held.remove(id);for(var m:leases.values())m.remove(id);}
 public static void sim(Set<Long> unloaded,long tick){
  now=tick;
  for(var it=leases.entrySet().iterator();it.hasNext();){var e=it.next();e.getValue().values().removeIf(x->x<=tick);long k=e.getKey();
   long key=(long)ChunkPos.getX(k)<<32|ChunkPos.getZ(k)&0xffffffffL;
   if(e.getValue().isEmpty()){it.remove();since.remove(k);continue;}
   if(tick-since.get(k)>=loadDelay)unloaded.remove(key);}
 }
}'''
FIXTURES['com/yourname/radaraddon/vs2/VsPhysics.java'] = STUBS['com/yourname/radaraddon/vs2/VsPhysics.java'].replace(
    'public static boolean present=true,inDimension=true;',
    'public static boolean present=true,inDimension=true,loaded=true,transform=true;').replace(
    'return present&&id==n?SHIP:null;', 'return present&&loaded&&id==n?SHIP:null;').replace(
    'public static Vec3 pointToWorld(Object s,Vec3 p,boolean r){return new Vec3',
    'public static Vec3 pointToWorld(Object s,Vec3 p,boolean r){return !transform?null:new Vec3')
FIXTURES['net/minecraft/server/MinecraftServer.java'] = '''package net.minecraft.server;
public class MinecraftServer {public net.minecraft.server.level.ServerLevel level;public static final java.util.Set<String> gone=new java.util.HashSet<>();
 public boolean isSameThread(){return true;}
 public net.minecraft.server.level.ServerLevel getLevel(Object k){return k instanceof net.minecraft.resources.ResourceKey<?> r&&gone.contains(r.location().toString())?null:level;}
 public java.util.List<net.minecraft.server.level.ServerLevel> getAllLevels(){return java.util.List.of(level);}
 public Players getPlayerList(){return new Players();}public static class Players {public net.minecraft.world.entity.Entity getPlayer(java.util.UUID u){return null;}}}'''
FIXTURES['com/yourname/radaraddon/RadarAddonMod.java'] = '''package com.yourname.radaraddon;
public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Logger LOGGER=new Logger();public static class Logger {
 public final java.util.List<String> infos=new java.util.ArrayList<>(),warns=new java.util.ArrayList<>();
 public void info(String s){infos.add(s);}public void warn(String s,Object...a){warns.add(s);}}}'''

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.vs2.VsPhysics;import rbasamoyai.createbigcannons.CreateBigCannons;import com.yourname.radaraddon.RadarAddonMod;
public class WedgeTest {
 static int checks;static ServerLevel level;static WeaponDestructionService service;static boolean lag;static java.lang.reflect.Field start;
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static BlockPos pos(int x,int y,int z){return new BlockPos(x,y,z);}
 /** New members by reflection: the old service (counterexample runs) has none of them. */
 static long counter(String name){try{var f=WeaponDestructionService.class.getDeclaredField(name);f.setAccessible(true);return f.getLong(service);}catch(ReflectiveOperationException e){return -1;}}
 static void scene(int groundTo){
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);AmmoChunkLeases.reset();CreateBigCannons.BLOCK_DAMAGE.reset();
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=false;com.yourname.radaraddon.combat.MunitionAirburst.centers.clear();
  VsPhysics.shift=0;VsPhysics.id=7;VsPhysics.present=true;VsPhysics.inDimension=true;VsPhysics.loaded=true;VsPhysics.transform=true;
  net.minecraft.server.MinecraftServer.gone.clear();RadarAddonMod.LOGGER.warns.clear();DestructionSchedule.setStallSeconds(10);
  try{start=WeaponDestructionService.class.getDeclaredField("tickStartNanos");start.setAccessible(true);}catch(NoSuchFieldException e){throw new RuntimeException(e);}
  lag=false;
  for(int x=-12;x<=groundTo;x++)for(int y=54;y<=59;y++)for(int z=-10;z<=10;z++)level.blocks.put(pos(x,y,z).asLong(),new BlockState(false));
 }
 static void tick(long now){
  AmmoChunkLeases.sim(level.unloaded,now);level.tick=now;
  WeaponDestructionService.tickStart(new TickEvent.ServerTickEvent(TickEvent.Phase.START,level.getServer()));
  if(lag)try{start.setLong(null,System.nanoTime()-44_000_000L);}catch(IllegalAccessException e){throw new RuntimeException(e);} // the 2 ms floor
  WeaponDestructionService.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,level.getServer()));
 }
 static long settle(List<DestructionJob> js,long from,long max){
  for(long t=from;t<from+max;t++){tick(t);if(js.stream().noneMatch(service.jobs::contains))return t-from;}
  return Long.MAX_VALUE;
 }
 static String ticks(long t){return t==Long.MAX_VALUE?"never":t+" ticks";}
 static void enqueue(DestructionJob j){service.enqueue(j);}
 /** Eleven fresh blasts on the loaded ground next to the stuck job (x 0..30), as BacklogTest's salvo. */
 static List<DestructionJob> salvo(long t0){
  List<DestructionJob> s=new ArrayList<>();
  for(int i=0;i<11;i++){
   var r=new DestructionRequest(new UUID(77,i),null,null,1000+i,Vec3.atCenterOf(pos(i*3,60,0)),Vec3.ZERO,new WarheadDestructionProfile(18,6,128,0));
   var j=new DestructionJob(r,t0+i/4);j.domains.add(DestructionDomain.terrain(level,r.center()));j.secondaryPending=true;j.armAbsolute(4);
   s.add(j);enqueue(j);
  }
  return s;
 }
 /** A blast on a hull, past filterEvents (its chunks were loaded then), one cell left to commit; then the hull unloads. */
 static DestructionJob shipMidCommit(){
  BlockPos cell=pos(1000004,60,4);level.blocks.put(cell.asLong(),new BlockState(false));
  var r=new DestructionRequest(new UUID(1,1),null,null,1,new Vec3(4.5,60.5,4.5),Vec3.ZERO,new WarheadDestructionProfile(18,12,128,0));
  var j=new DestructionJob(r,0);var frame=DestructionDomain.ship(level,VsPhysics.SHIP,r.center());j.domains.add(frame);
  var c=service.sample(level,j,frame,cell);c.absolute=true;j.ray=r.profile().rays();j.commits=new ArrayList<>(List.of(c));j.eventsFiltered=true;
  enqueue(j);level.unloaded.add((long)(1000004>>4)<<32|0L);return j;
 }
 /** A big blast at x 40 whose radius reaches into chunk column x=3 (x 48..63), which is not loaded. */
 static DestructionJob reachesUnloaded(long created){
  var r=new DestructionRequest(new UUID(2,2),null,null,5,new Vec3(40.5,60.5,0.5),Vec3.ZERO,new WarheadDestructionProfile(30,14,512,0));
  var j=new DestructionJob(r,created);j.domains.add(DestructionDomain.terrain(level,r.center()));enqueue(j);
  level.unloaded.add(3L<<32|0L);level.unloaded.add(3L<<32|0xffffffffL);return j;
 }
 static void ship(){
  scene(44);DestructionSchedule.setStallSeconds(3600); // the ship wait alone must heal this one
  long t0=1000;level.tick=t0;var stuck=shipMidCommit();var s=salvo(t0);
  long t=settle(s,t0,600);
  System.out.println("ship: hull unloaded mid-commit, salvo next to it: "+ticks(t));
  check(t<=100,"wedge: a salvo next to a hull that unloaded mid-commit settles (old: never): "+ticks(t));
  check(!service.jobs.contains(stuck),"the hull job finished (its unreachable cell went stale)");
  check(level.blocks.containsKey(pos(1000004,60,4).asLong()),"the unloaded hull cell was not broken blind");
 }
 static void lease(boolean refuse){
  scene(44);AmmoChunkLeases.refuse=refuse;lag=true; /* a lagging server: the expired job needs more than one tick to finish */long t0=1000;level.tick=t0;var stuck=reachesUnloaded(t0-5);var s=salvo(t0);
  long t=settle(s,t0,1500);
  System.out.println((refuse?"lease":"loads")+": blast parked on an unloaded chunk ("+(refuse?"lease refused":"lease granted, never loads")+"), salvo next to it: "+ticks(t)+", expired="+counter("expired")+" skipped="+counter("skippedCells"));
  check(t<=200+100,"wedge: the salvo held by a job parked on a chunk that never loads settles after the 10 s stall timeout (old: never): "+ticks(t));
  check(t>=150,"until the timeout the F1 order is kept (the salvo waits): "+t);
  check(!service.jobs.contains(stuck)&&counter("expired")==1&&counter("skippedCells")>0,"the stuck job expired once and skipped what it could not reach");
  check(!AmmoChunkLeases.held.contains(stuck.request.id()),"its EVENT leases are released");
  check(RadarAddonMod.LOGGER.warns.stream().anyMatch(w->w.contains("stalled")&&w.contains(refuse?"terrain-lease":"terrain-chunk")),"a WARN names the stall and its reason: "+RadarAddonMod.LOGGER.warns);
 }
 static void cookoff(){
  scene(44);VsPhysics.loaded=false; // listed by VS, not loaded
  long t0=1000;level.tick=t0;
  var r=new DestructionRequest(new UUID(3,3),null,null,3,new Vec3(4.5,60.5,4.5),Vec3.ZERO,new WarheadDestructionProfile(10,8,128,0));
  var stuck=new DestructionJob(r,t0-10);stuck.deferredCookoff=new DamageCellRef("test:world",7,pos(1000004,60,4).asLong());stuck.notBeforeTick=t0-5;enqueue(stuck);
  var s=salvo(t0);long t=settle(s,t0,1500);
  System.out.println("cookoff: pulse on an unloaded hull, salvo next to it: "+ticks(t));
  check(t<=300,"wedge: a cook-off pulse whose hull is unloaded stops holding the salvo at the stall timeout (old: never): "+ticks(t));
  check(!service.jobs.contains(stuck),"the pulse was abandoned like one whose ship is gone");
 }
 static void dimension(){
  scene(44);long t0=1000;level.tick=t0;
  net.minecraft.server.MinecraftServer.gone.add("test:gone");
  var r=new DestructionRequest(new UUID(4,4),null,null,4,new Vec3(4.5,60.5,4.5),Vec3.ZERO,new WarheadDestructionProfile(18,12,128,0));
  var stuck=new DestructionJob(r,t0-10);stuck.domains.add(DestructionDomain.terrain(level,r.center()));
  var c=new DestructionCell(new DamageCellRef("test:gone",0,pos(4,59,4).asLong()),new BlockState(false),0,3,List.of(),false,19);c.absolute=true;
  stuck.cells.put(c.ref,c);stuck.ray=r.profile().rays();stuck.commits=new ArrayList<>(List.of(c));enqueue(stuck);
  var s=salvo(t0);long t=settle(s,t0,1500);
  System.out.println("dimension: commit cell in a dimension that is gone: "+ticks(t));
  check(t<=300,"a job waiting on a missing dimension stops holding the salvo at the stall timeout: "+ticks(t));
  check(!service.jobs.contains(stuck),"the job finished");
 }
 static void kick()throws Exception{
  scene(44);DestructionSchedule.setStallSeconds(0);AmmoChunkLeases.refuse=true;long t0=1000;level.tick=t0;var stuck=reachesUnloaded(t0-5);var s=salvo(t0);
  long t=settle(s,t0,400);
  check(t==Long.MAX_VALUE,"with the stall timeout off the wedge stays (it is the timeout that heals it): "+ticks(t));
  var kickMethod=WeaponDestructionService.class.getDeclaredMethod("kick",ServerLevel.class,boolean.class);
  int n=(int)kickMethod.invoke(service,level,false);
  long k=settle(s,t0+400,100);
  System.out.println("kick: wedged 400 ticks with the timeout off; kick expired "+n+", salvo settled "+ticks(k)+" later");
  check(n>=1&&k<=50,"/radar_destruction kick heals it within a few ticks: "+n+" kicked, "+ticks(k));
  check(!service.jobs.contains(stuck)&&counter("kicked")>=1,"the stuck job finished");
 }
 static void watchdog(){
  scene(44);DestructionSchedule.setStallSeconds(0);AmmoChunkLeases.refuse=true;long t0=1000;level.tick=t0;reachesUnloaded(t0-5);salvo(t0);
  for(long t=t0;t<t0+2500;t++)tick(t);
  var w=RadarAddonMod.LOGGER.warns.stream().filter(x->x.contains("watchdog")&&x.contains("no progress")).toList();
  System.out.println("watchdog: "+(w.isEmpty()?"none":w.get(w.size()-1)));
  check(!w.isEmpty(),"a WARN when jobs are queued and none progressed for 60 s");
  var line=w.get(w.size()-1);
  check(line.contains("queue=")&&line.contains("terrain-lease")&&line.contains("f1-hold")&&line.contains("oldest="),"it names queue, wait reasons (lease, F1 hold) and the oldest job: "+line);
  check(w.size()<=2,"at most one a minute: "+w.size());
 }
 /** Blocks + CBC damage after a job that reaches into column x=3, loaded (delay<0) or loading delay ticks after each lease. */
 static Map<String,Object> slowRun(int delay){
  scene(56);long t0=1000;level.tick=t0;var j=reachesUnloaded(t0);
  if(delay<0)level.unloaded.clear();else AmmoChunkLeases.loadDelay=delay;
  long t=settle(List.of(j),t0,5000);
  return Map.of("t",t,"blocks",new HashSet<>(level.blocks.keySet()),"damage",new HashMap<>(CreateBigCannons.BLOCK_DAMAGE.accumulated),"expired",counter("expired"));
 }
 static void slow(){
  var ref=slowRun(-1);var run=slowRun(150);
  System.out.println("slow: loaded "+ticks((Long)ref.get("t"))+", chunks loading 150 ticks after each lease "+ticks((Long)run.get("t"))+" (stall timeout 200), expired="+run.get("expired"));
  check((Long)run.get("t")>200&&(Long)run.get("t")<5000,"the job waits longer in total than the timeout, and settles: "+run.get("t"));
  check((Long)run.get("expired")==0L,"a job that keeps progressing is never expired");
  check(ref.get("blocks").equals(run.get("blocks"))&&ref.get("damage").equals(run.get("damage")),"its world equals the all-loaded run (blocks and CBC damage)");
 }
 public static void main(String[]a)throws Exception{
  scene(44);for(int i=0;i<4;i++)tick(i);
  String m=a.length==0?"all":a[0];
  if(m.equals("all")||m.equals("ship"))ship();
  if(m.equals("all")||m.equals("lease"))lease(true);
  if(m.equals("all")||m.equals("loads"))lease(false);
  if(m.equals("all")||m.equals("cookoff"))cookoff();
  if(m.equals("all")||m.equals("dimension"))dimension();
  if(m.equals("all")||m.equals("kick"))kick();
  if(m.equals("all")||m.equals("watchdog"))watchdog();
  if(m.equals("all")||m.equals("slow"))slow();
  System.out.println("PASS "+checks+" wedge assertions");
 }
}'''

OLD = 'origin/release/0.1.4C-20261028'
SERVICE = (ROOT/'src/main/java'/PKG/'WeaponDestructionService.java').read_text(encoding='utf-8')


def mutant(old, new):
    assert SERVICE.count(old) == 1, old
    return {'WeaponDestructionService': SERVICE.replace(old, new)}


MUTANTS = [
    ('no ship wait in commit', 'ship', 'wedge: a salvo next to a hull',
     mutant('if(cell.ref.shipId()!=0&&shipWaitOver(level,job)){stale++;return true;}', '')),
    ('expired job still waits in sample', 'lease', 'wedge: the salvo held',
     mutant('if(job.expired){job.skipped++;skippedCells++;job.rememberAir(domain,pos);return EMPTY;}\n            return null;', 'return null;')),
    ('expired job parked again', 'lease', 'wedge: the salvo held',
     mutant('if(shipId==0&&!job.expired){', 'if(shipId==0){')),
    ('stall clock never reset on progress', 'slow', 'never expired',
     mutant('if(done||job.waits==waits){job.stallSince=Long.MIN_VALUE;', 'if(done||job.waits==waits){')),
]

if __name__ == '__main__':
    result = execute(harness=HARNESS, class_name='WedgeTest', extra_stubs=FIXTURES, timeout=120)
    print(result.stdout, end='')
    assert result.returncode == 0, result.stderr
    for name, mode, reason, sources in MUTANTS:
        result = execute(harness=HARNESS, class_name='WedgeTest', extra_stubs=FIXTURES, args=[mode], mutants=sources, timeout=120)
        assert result.returncode != 0 and reason in result.stderr, name + '\n' + result.stdout + result.stderr
        print('mutant caught: ' + name)
    for mode, reason in [('ship', 'wedge: a salvo next to a hull'), ('lease', 'wedge: the salvo held'),
                         ('cookoff', 'wedge: a cook-off pulse')]:
        result = execute(old=True, old_rev=OLD, harness=HARNESS, class_name='WedgeTest', extra_stubs=FIXTURES, args=[mode], timeout=120)
        print(result.stdout, end='')
        assert result.returncode != 0 and reason in result.stderr, mode + '\n' + result.stdout + result.stderr
        print('0.1.4C wedge reproduced (old code never settles): ' + mode)
