"""Exercise the production destruction service's actual tick and job scheduler.

World/chunk/VS/CBC dependencies reuse the commit fixtures. No copied scheduler.
Tests deliberately include the previous future-pulse and eight-slot starvation
counterexamples, then compile the old Service and Job together to prove failure.
"""
from test_weapon_destruction_commit import execute

FIXTURES = {
'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;
public class TickEvent {public enum Phase{START,END}public static class ServerTickEvent {
 public final Phase phase;private final net.minecraft.server.MinecraftServer server;
 public ServerTickEvent(Phase p,net.minecraft.server.MinecraftServer s){phase=p;server=s;}public net.minecraft.server.MinecraftServer getServer(){return server;}
}}''',
'com/yourname/radaraddon/combat/MunitionAirburst.java': '''package com.yourname.radaraddon.combat;
public class MunitionAirburst {public static final java.util.List<Double> centers=new java.util.ArrayList<>();
 public static void onBlast(Object l,net.minecraft.world.phys.Vec3 c,float p,Object s,long launch,Object owner){centers.add(c.x);}}
''',
}

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.combat.MunitionAirburst;
public class QueueTest {
 static int checks;static ServerLevel level;static WeaponDestructionService service;
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static BlockPos pos(int x){return new BlockPos(x,60,0);}
 static void scene(){
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);MunitionAirburst.centers.clear();
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=false;
  com.yourname.radaraddon.vs2.VsPhysics.id=7;com.yourname.radaraddon.vs2.VsPhysics.present=true;com.yourname.radaraddon.vs2.VsPhysics.inDimension=true;
  rbasamoyai.createbigcannons.CreateBigCannons.BLOCK_DAMAGE.reset();
 }
 static DestructionJob request(int x,long created,long due){
  Vec3 center=Vec3.atCenterOf(pos(x));
  var r=new DestructionRequest(UUID.randomUUID(),null,null,1,center,Vec3.ZERO,new WarheadDestructionProfile(18,1,2,0));
  var j=new DestructionJob(r,created);j.notBeforeTick=due;return j;
 }
 static DestructionJob fresh(int x,long created,long due){
  var j=request(x,created,due);j.domains.add(DestructionDomain.terrain(level,j.request.center()));
  j.secondaryPending=true;j.armAbsolute(1);return j;
 }
 static DestructionJob pulse(int x,long created,long due){
  var j=request(x,created,due);j.deferredCookoff=new DamageCellRef("test:world",0,pos(x).asLong());return j;
 }
 static DestructionJob prepared(int x,long created,long due){
  level.blocks.put(pos(x).asLong(),new BlockState(false));var j=fresh(x,created,due);
  var c=service.sample(level,j,j.domains.get(0),pos(x));c.absolute=true;
  j.ray=j.request.profile().rays();j.absolutePending=false;j.secondaryPending=false;return j;
 }
 static void tick(long now){
  level.tick=now;WeaponDestructionService.tickStart(new TickEvent.ServerTickEvent(TickEvent.Phase.START,level.getServer()));
  WeaponDestructionService.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,level.getServer()));
 }
 static long finishBy(DestructionJob j,long begin,long end){
  for(long now=begin;now<=end;now++){tick(now);if(!service.jobs.contains(j))return now;}
  return Long.MAX_VALUE;
 }
 static void future(){
  scene();level.blocks.put(pos(4).asLong(),new BlockState(false));
  var future=pulse(4,100,430);var hit=fresh(4,110,111);service.jobs.add(future);service.jobs.add(hit);
  long finished=finishBy(hit,111,120);
  check(finished<=120,"future pulse at430 must not hold a new hit at111 (old service waits until430)");
  check(level.getBlockState(pos(4)).isAir(),"new hit actually commits its block destruction");
  check(service.jobs.contains(future)&&future.deferredCookoff!=null&&!future.started(),"future pulse remains untouched");
  check(MunitionAirburst.centers.size()==1,"only the current hit has fired");
  level.blocks.put(pos(4).asLong(),new BlockState(false));tick(429);
  check(service.jobs.contains(future)&&future.deferredCookoff!=null&&MunitionAirburst.centers.size()==1,"pulse does not fire before its due tick");
  long pulseDone=finishBy(future,430,440);
  check(pulseDone<=440&&MunitionAirburst.centers.size()==2,"due pulse runs and leaves the queue");
  check(level.getBlockState(pos(4)).isAir(),"due pulse's real job commits against the replacement block");
 }
 static void starvation(){
  scene();var predecessor=prepared(4,100,0);service.jobs.add(predecessor);
  level.loaded=false;tick(120);
  check(service.jobs.peekLast()==predecessor&&predecessor.waits>0,"real unloaded wait retains the started predecessor");
  List<DestructionJob> followers=new ArrayList<>();
  for(int i=0;i<8;i++)followers.add(fresh(4,110+i,0));
  for(int i=7;i>=0;i--)service.jobs.addFirst(followers.get(i));
  check(service.jobs.peekLast()==predecessor,"waiting predecessor sits ninth behind its eight blocked followers");
  check(service.jobs.size()==9&&level.destroyed==0,"unloaded chunks wait without faking destruction");
  level.loaded=true;tick(121);
  check(followers.stream().noneMatch(DestructionJob::started),"blocked followers cannot run before their prerequisite completes");
  long done=finishBy(predecessor,122,124);
  check(done<=124,"ninth started predecessor must run within four ticks despite eight blocked followers (old service starves forever)");
  check(level.getBlockState(pos(4)).isAir()&&predecessor.shipBroken==0&&predecessor.broken==1,"restored chunk receives the pending commit exactly once");
  for(long t=125;t<180&&!service.jobs.isEmpty();t++)tick(t);
  check(service.jobs.isEmpty()&&service.finished==9,"followers resume in order and all jobs settle");
  check(level.destroyed==1,"later blasts do not destroy the same removed block twice");
 }
 static void dueOrder(){
  scene();var a=pulse(4,100,430);var b=pulse(5,100,430);service.jobs.add(a);service.jobs.add(b);
  tick(429);check(MunitionAirburst.centers.isEmpty()&&service.jobs.size()==2,"same-time pulses remain pending before deadline");
  long first=finishBy(a,430,440);check(first<=440&&MunitionAirburst.centers.equals(List.of(4.5)),"first overlapping due pulse settles first");
  check(service.jobs.contains(b)&&!b.started(),"second overlapping pulse retains its turn");
  check(finishBy(b,first+1,first+11)<=first+11&&MunitionAirburst.centers.equals(List.of(4.5,5.5)),"second pulse follows after predecessor completion");
 }
 static void limit()throws Exception{
  scene();List<DestructionJob> jobs=new ArrayList<>();
  for(int i=0;i<10;i++){var j=prepared(i*100,100,0);jobs.add(j);service.jobs.add(j);}
  var selector=DestructionJob.class.getDeclaredMethod("dueJobs",Collection.class,long.class,int.class);selector.setAccessible(true);
  check(((List<?>)selector.invoke(null,service.jobs,700L,8)).equals(jobs.subList(0,8)),"production selector admits exactly eight eligible jobs");
  tick(700);
  check(service.finished<=8&&level.destroyed==service.finished,"production tick cannot exceed the eight-active-job limit");
  check(service.jobs.contains(jobs.get(8))&&service.jobs.contains(jobs.get(9)),"ninth/tenth runnable jobs wait for the next tick");
  // The real wall-clock budget may yield before all eight complete on a busy host.
  for(long t=701;t<721&&!service.jobs.isEmpty();t++)tick(t);
  check(service.jobs.isEmpty()&&service.finished==10&&level.destroyed==10,"remaining independent jobs resume on later ticks");
 }
 static class CountingQueue extends AbstractCollection<DestructionJob>{
  final List<DestructionJob> values=new ArrayList<>();int iterators,visited;
  public int size(){return values.size();}public Iterator<DestructionJob> iterator(){iterators++;var it=values.iterator();return new Iterator<>(){
   public boolean hasNext(){return it.hasNext();}public DestructionJob next(){visited++;return it.next();}};}
 }
 static void selectionCost()throws Exception{
  scene();var queue=new CountingQueue();for(int i=0;i<2197;i++)queue.values.add(request(i*3,100,0));
  var selector=DestructionJob.class.getDeclaredMethod("dueJobs",Collection.class,long.class,int.class);selector.setAccessible(true);
  long start=System.nanoTime();var selected=(List<?>)selector.invoke(null,queue,700L,8);long us=(System.nanoTime()-start)/1000;
  check(selected.equals(queue.values.subList(0,8)),"2197-entry queue selects the first eight due jobs");
  check(queue.iterators==1&&queue.visited==8,"selection never invokes nested heldBack scans before the tick budget");
  System.out.println("selector entries=2197 scans="+queue.iterators+" visited="+queue.visited+" elapsedUs="+us+" (single run, no timing assertion)");
  for(var job:queue.values)job.notBeforeTick=1000;queue.iterators=queue.visited=0;
  check(((List<?>)selector.invoke(null,queue,700L,8)).isEmpty(),"all future jobs stay out of the active window");
  check(queue.iterators==1&&queue.visited==2197,"all-future selection is one linear pass");
  queue.iterators=queue.visited=0;check(((List<?>)selector.invoke(null,queue,700L,0)).isEmpty()&&queue.visited==0,"zero active allowance does not scan the queue");
 }
 /** BLAST-2: read through reflection so the old Job (no such field) still compiles; MIN_VALUE when absent. */
 static long stalledSince(DestructionJob j){
  try{var f=DestructionJob.class.getDeclaredField("stalledSince");f.setAccessible(true);return f.getLong(j);}
  catch(ReflectiveOperationException e){return Long.MIN_VALUE;}
 }
 static long chunk(int cx){return (long)cx<<32;}
 /** heldBack(queue,job,now) through reflection: 4722ce01's Job (old-mode runs) has a two-argument heldBack. */
 static boolean held(Collection<DestructionJob> q,DestructionJob j,long now){
  try{var m=DestructionJob.class.getDeclaredMethod("heldBack",Collection.class,DestructionJob.class,long.class);m.setAccessible(true);return (Boolean)m.invoke(null,q,j,now);}
  catch(ReflectiveOperationException e){throw new AssertionError("heldBack(queue,job,now)",e);}
 }
 /** A job centred at x whose ray phase is done and whose one commit cell sits at cellX. */
 static DestructionJob preparedAt(int x,int cellX,long created){
  level.blocks.put(pos(cellX).asLong(),new BlockState(false));var j=fresh(x,created,0);
  var c=service.sample(level,j,j.domains.get(0),pos(cellX));c.absolute=true;
  j.ray=j.request.profile().rays();j.absolutePending=false;j.secondaryPending=false;return j;
 }
 /** BLAST-2 (latest.log 14:02-14:23): a blast left in the save from a day ago waits on an unloaded chunk next door and holds a fresh hit on the same spot
  * (profile radius 1: both centres at x=0; the old job's only cell is at x=-40, chunk -3, which the new hit never touches). */
 static void stale(){
  scene();com.yourname.radaraddon.RadarAddonMod.LOGGER.infos.clear();com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.held.clear();
  var old=preparedAt(0,-40,0);service.jobs.add(old);level.unloaded.add(chunk(-3));
  var pulse=pulse(400,0,29990);service.jobs.add(pulse);
  level.blocks.put(pos(0).asLong(),new BlockState(false));var hit=fresh(0,30000,30000);service.jobs.add(hit);
  long done=finishBy(hit,30001,30020);
  check(done<=30020,"stale blast queued 30000 ticks ago must not hold a new hit (old service holds it forever)");
  check(level.getBlockState(pos(0)).isAir(),"new hit commits its destruction");
  check(!service.jobs.contains(old)&&level.blocks.containsKey(pos(-40).asLong()),"stale job leaves the queue without breaking its unloaded block");
  check(!com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.held.contains(old.request.id()),"stale job's chunk lease goes back");
  check(com.yourname.radaraddon.RadarAddonMod.LOGGER.infos.stream().filter(s->s.contains("dropped 1 blast")).count()==1,"one log line for the dropped batch");
  check(!service.jobs.contains(pulse)&&MunitionAirburst.centers.contains(400.5),"a pulse due 11 ticks ago is not stale: it fires");
  level.unloaded.clear();tick(30030);
  check(level.blocks.containsKey(pos(-40).asLong()),"dropped job never comes back when its chunk loads");
 }
 /** BLAST-2: an older overlapping blast stuck on an unloaded chunk holds a newer hit for HOLD_TICKS, then lets it run. */
 static void stalled(){
  scene();var old=preparedAt(0,-40,100);service.jobs.add(old);level.unloaded.add(chunk(-3));
  level.blocks.put(pos(0).asLong(),new BlockState(false));var hit=fresh(0,110,0);service.jobs.add(hit);
  long hold=DestructionSchedule.HOLD_TICKS;
  for(long t=120;t<=120+hold;t++)tick(t);
  check(service.jobs.contains(hit)&&!hit.started(),"a briefly stuck older overlap still holds the newer hit (arrival order)");
  long done=finishBy(hit,121+hold,140+hold);
  check(done<=140+hold,"stuck older blast must stop holding a newer hit after HOLD_TICKS (old service holds it forever)");
  check(level.getBlockState(pos(0)).isAir(),"released hit commits its destruction");
  check(stalledSince(old)==120,"stalledSince marks the first waiting tick and is not refreshed by later waits");
  check(stalledSince(hit)==-1,"a job that never waited is not stalled");
  level.unloaded.clear();long oldDone=finishBy(old,141+hold,160+hold);
  check(oldDone<=160+hold&&!level.blocks.containsKey(pos(-40).asLong())&&level.destroyed==2,"stuck job resumes when its chunk loads and commits once");
  // Pure rule: progress (-1) or a stall within HOLD_TICKS holds; longer does not.
  var a=prepared(40,100,0);var b=fresh(40,110,0);var q=List.of(a,b);
  check(held(q,b,500),"progressing older overlap holds");
  try{var f=DestructionJob.class.getDeclaredField("stalledSince");f.setAccessible(true);
   f.setLong(a,500-hold);check(held(q,b,500),"stall of exactly HOLD_TICKS still holds");
   f.setLong(a,499-hold);check(!held(q,b,500),"stall over HOLD_TICKS releases");
   f.setLong(a,-1);check(held(q,b,500),"progress resets the hold");
  }catch(ReflectiveOperationException e){throw new AssertionError("no stalledSince field",e);}
 }
 static void schedule(){
  long ms=1_000_000L;
  check(DestructionSchedule.catchUp(5*ms,50)==5*ms,"on time: budget unchanged");
  check(DestructionSchedule.catchUp(2*ms,100)==4*ms,"100 ticks late: 4 ms");
  check(DestructionSchedule.catchUp(2*ms,450)==10*ms,"450 ticks late: 10 ms");
  check(DestructionSchedule.catchUp(2*ms,100_000)==DestructionSchedule.CATCH_UP_MAX_NANOS,"capped at 10 ms");
  check(DestructionSchedule.catchUp(15*ms,100_000)==15*ms,"never below the normal budget");
  check(!DestructionSchedule.stale(24_000,0)&&DestructionSchedule.stale(24_001,0),"stale after 20 game minutes");
  check(DestructionSchedule.holds(999,-1)&&DestructionSchedule.holds(300,100)&&!DestructionSchedule.holds(301,100),"hold window");
 }
 public static void main(String[]args)throws Exception{
  // Warm class initialization outside the bounded scenarios; clocks remain real.
  scene();for(int i=0;i<4;i++)tick(i);
  if(args.length==0||args[0].equals("future"))future();
  if(args.length==0||args[0].equals("starvation"))starvation();
  if(args.length==0||args[0].equals("stale"))stale();
  if(args.length==0||args[0].equals("stalled"))stalled();
  if(args.length==0){dueOrder();limit();selectionCost();schedule();}
  System.out.println("PASS "+checks+" actual Service.tick queue assertions (world/CBC/VS fixtures)");
 }
}'''


if __name__ == '__main__':
    result=execute(harness=HARNESS,class_name='QueueTest',extra_stubs=FIXTURES)
    print(result.stdout,end='');assert result.returncode==0,result.stderr
    for mode, reason in [('future','future pulse at430 must not hold'),
                         ('starvation','ninth started predecessor must run')]:
        result=execute(old=True,harness=HARNESS,class_name='QueueTest',extra_stubs=FIXTURES,args=[mode])
        assert result.returncode!=0 and reason in result.stderr,result.stdout+result.stderr
        print('Old Service + Job counterexample CONFIRMED: '+mode)
    # BLAST-2: the service and job before the stale/stalled rules (PERF-1 head).
    for mode, reason in [('stale','stale blast queued 30000 ticks ago must not hold'),
                         ('stalled','stuck older blast must stop holding')]:
        result=execute(old=True,old_rev='347a3357',harness=HARNESS,class_name='QueueTest',extra_stubs=FIXTURES,args=[mode])
        assert result.returncode!=0 and reason in result.stderr,result.stdout+result.stderr
        print('Pre-BLAST-2 Service + Job counterexample CONFIRMED: '+mode)
