"""CA-1 (user 10-28): "控制区内的地面防空的导弹都没有伤害 不知道为什么".

How a campaign air-defence round (Tor 9M96 / node PAC) hurts a player's jet: CampaignCombat.step bursts it on the hull
(MF-1) -> NavalWarhead.explode -> findAir sees an airframe -> VLS power 22 -> WeaponDestruction -> the destruction QUEUE
breaks the hull blocks; WeaponEntityBlast hurts the crew at once. A TAOV AI target also loses AiCombatMass percent of its
HP bar at once, but a player's vehicle has no such channel: its only damage is the queued block breaking.

The deployed jar (0.1.4 @ 705981b7, deploy-log 10-27 20:19) predates BLAST-3 (41b672ac). latest.log 10-27: new blasts
settled 2668-9351 ticks late, old ones up to 2.8M ticks, all at the 128-ray floor. So every AA hit on a player's jet waited
minutes in that queue (or never ran) -> "no damage", while AI targets died normally.

Stand-in: the production WeaponDestructionService + DestructionJob (+ hold index), queue/lease fixtures, a jet hull in a
ship domain, a power-22 burst 0.5 blocks above its plating (where MF-1 puts it), the 2 ms budget floor of a lagging server.
quiet    no backlog, normal budget: the hull loses blocks within 60 ticks on both revisions (the warhead and the hull are fine).
backlog  2000 parked blasts from the save (the 10-27 log): 0.1.4 breaks no hull block in 60 s; integrate within 120 ticks.
flown    a moderate backlog (400 from the save) and the jet left: the burst point's terrain chunk unloads after 20 ticks and
         loads 10 ticks after a lease. 0.1.4 never finishes the job (no hull block, ever); integrate does.
Also: the MF-1 fuze geometry bursts on the hull (tools/ai/probe_campaign_aa_fuze.py); not the cause. Card: docs/ai/tasks/2026-10-28-ca1-campaign-aa-damage.md
Run: python tools/ai/test_campaign_aa_damage.py        (current tree; then 705981b7 must fail backlog and flown)
"""
from test_weapon_destruction_commit import execute
from test_weapon_destruction_backlog import FIXTURES as BACKLOG_FIXTURES

DEPLOYED = '705981b7'

FIXTURES = dict(BACKLOG_FIXTURES)
# The ship index of production (one broadphase per tick) needs ShipRayGrid; the fixture returns the one jet when its box is in reach.
FIXTURES['com/yourname/radaraddon/destruction/DestructionShipIndex.java'] = '''package com.yourname.radaraddon.destruction;
import com.yourname.radaraddon.vs2.VsPhysics;
final class DestructionShipIndex {
 java.util.List<Object> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.AABB a){
  if(!VsPhysics.present)return java.util.List.of();var b=VsPhysics.worldBounds(VsPhysics.SHIP);
  return b.minX<=a.maxX&&b.maxX>=a.minX&&b.minY<=a.maxY&&b.maxY>=a.minY&&b.minZ<=a.maxZ&&b.maxZ>=a.minZ?java.util.List.of(VsPhysics.SHIP):java.util.List.of();
 }
}'''

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.vs2.VsPhysics;import rbasamoyai.createbigcannons.CreateBigCannons;
public class AaHitTest {
 static int checks;static ServerLevel level;static WeaponDestructionService service;static java.lang.reflect.Field start;
 static final int YARD=1000000;static final List<BlockPos> HULL=new ArrayList<>();
 static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static BlockPos pos(int x,int y,int z){return new BlockPos(x,y,z);}
 /** Ship frame = world x + 1000000 (VsPhysics fixture, shift 0). Jet: fuselage 14x2x2, wing 3x1x13 (shipyard voxels). */
 static void scene()throws Exception{
  WeaponDestructionService.stop(new net.minecraftforge.event.server.ServerStoppedEvent());
  level=new ServerLevel();service=WeaponDestructionService.get(level);AmmoChunkLeases.reset();CreateBigCannons.BLOCK_DAMAGE.reset();
  com.yourname.radaraddon.radionet.MiluStrikeOps.allow=true;com.yourname.radaraddon.strike.StrikeZoneOps.protect=false;
  net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=false;com.yourname.radaraddon.combat.MunitionAirburst.centers.clear();
  VsPhysics.shift=0;VsPhysics.id=7;VsPhysics.present=true;VsPhysics.inDimension=true;
  start=WeaponDestructionService.class.getDeclaredField("tickStartNanos");start.setAccessible(true);
  HULL.clear();
  for(int x=2;x<16;x++)for(int y=150;y<152;y++)for(int z=-1;z<1;z++)HULL.add(pos(YARD+x,y,z));
  for(int x=7;x<10;x++)for(int z=-6;z<7;z++)if(z<-1||z>0)HULL.add(pos(YARD+x,150,z));
  for(var p:HULL)level.blocks.put(p.asLong(),new BlockState(false));
 }
 static void enqueue(DestructionJob j,boolean fromSave){
  try{var m=WeaponDestructionService.class.getDeclaredMethod("enqueue",DestructionJob.class);m.setAccessible(true);
   if(fromSave){var f=DestructionJob.class.getDeclaredField("background");f.setAccessible(true);f.setBoolean(j,true);}
   m.invoke(service,j);}
  catch(NoSuchMethodException e){service.jobs.add(j);}catch(ReflectiveOperationException e){throw new RuntimeException(e);}
 }
 /** A blast from an earlier session parked on a far unloaded chunk (as test_weapon_destruction_backlog). */
 static DestructionJob farParked(int i){
  int x=4000+i*48;level.blocks.put(pos(x,60,0).asLong(),new BlockState(false));
  var r=new DestructionRequest(new UUID(x,i),null,null,i,Vec3.atCenterOf(pos(x,60,0)),Vec3.ZERO,new WarheadDestructionProfile(18,6,128,0));
  var j=new DestructionJob(r,10+i%50);j.domains.add(DestructionDomain.terrain(level,r.center()));
  var c=service.sample(level,j,j.domains.get(0),pos(x,60,0));c.absolute=true;j.ray=j.request.profile().rays();
  level.unloaded.add((long)(x>>4)<<32);return j;
 }
 static void tick(long now,boolean lag)throws Exception{
  AmmoChunkLeases.sim(level.unloaded,now);level.tick=now;
  WeaponDestructionService.tickStart(new TickEvent.ServerTickEvent(TickEvent.Phase.START,level.getServer()));
  if(lag)start.setLong(null,System.nanoTime()-44_000_000L); // the 2 ms floor of a lagging server
  WeaponDestructionService.tick(new TickEvent.ServerTickEvent(TickEvent.Phase.END,level.getServer()));
 }
 static int hullLeft(){int n=0;for(var p:HULL)if(level.blocks.containsKey(p.asLong()))n++;return n;}
 /** The AA burst as WeaponDestruction submits it: production submit, power 22 (NavalWarhead VLS_POWER for an airframe). */
 static void burst(long now){
  level.tick=now;
  var r=new DestructionRequest(UUID.randomUUID(),UUID.randomUUID(),null,99,new Vec3(9.5,152.5,0.5),new Vec3(0,-1,0),WarheadDestructionProfile.he(22));
  check(service.submit(level,r),"the AA burst is accepted");
 }
 /** Ticks until the first hull block is gone (Long.MAX_VALUE = not within max). */
 static long firstHullBreak(long from,long max,boolean lag,Runnable each)throws Exception{
  int before=hullLeft();
  for(long t=from;t<from+max;t++){if(each!=null)each.run();tick(t,lag);if(hullLeft()<before)return t-from;}
  return Long.MAX_VALUE;
 }
 static String show(long t){return t==Long.MAX_VALUE?"never":t+" ticks";}
 static void quiet()throws Exception{
  scene();burst(1000);long t=firstHullBreak(1000,400,false,null);
  System.out.println("quiet: power-22 burst 0.5 above the jet, no backlog, normal budget: first hull block in "+show(t)+", "+(HULL.size()-hullLeft())+" of "+HULL.size()+" blocks gone");
  check(t<=60,"with no backlog the jet loses hull blocks within 60 ticks: "+show(t));
 }
 static void backlog()throws Exception{
  scene();for(int i=0;i<2000;i++)enqueue(farParked(i),true);
  burst(100_000);long t=firstHullBreak(100_000,1200,true,null);
  System.out.println("backlog: same burst behind 2000 parked blasts from the save (10-27 log), 2 ms budget: first hull block in "+show(t));
  check(t<=120,"AA hit on a player's jet behind the save's backlog breaks hull blocks within 120 ticks: "+show(t));
 }
 static void flown()throws Exception{
  scene();AmmoChunkLeases.loadDelay=10;for(int i=0;i<400;i++)enqueue(farParked(i),true);
  burst(100_000);long key=(long)(9>>4)<<32;long[] tick={100_000};
  long t=firstHullBreak(100_000,6000,true,()->{if(tick[0]++==100_020)level.unloaded.add(key);});
  System.out.println("flown: 400 from the save, the jet gone so the burst point's chunk unloads after 20 ticks: first hull block in "+show(t));
  check(t<6000,"the AA hit still lands after the jet flew on (burst chunk leased and reloaded): "+show(t));
 }
 public static void main(String[]a)throws Exception{
  scene();for(int i=0;i<4;i++)tick(i,false);
  if(a.length==0||a[0].equals("quiet"))quiet();
  if(a.length==0||a[0].equals("backlog"))backlog();
  if(a.length==0||a[0].equals("flown"))flown();
  System.out.println("PASS "+checks+" campaign AA hull-damage assertions");
 }
}'''


if __name__ == '__main__':
    result = execute(harness=HARNESS, class_name='AaHitTest', extra_stubs=FIXTURES, timeout=300)
    print(result.stdout, end='')
    assert result.returncode == 0, result.stderr
    result = execute(old=True, old_rev=DEPLOYED, harness=HARNESS, class_name='AaHitTest', extra_stubs=FIXTURES, args=['quiet'], timeout=300)
    print(result.stdout, end='')
    assert result.returncode == 0, 'deployed build: the hull itself must break with no backlog\n' + result.stdout + result.stderr
    for mode, reason in [('backlog', 'behind the save\'s backlog breaks hull blocks'), ('flown', 'still lands after the jet flew on')]:
        result = execute(old=True, old_rev=DEPLOYED, harness=HARNESS, class_name='AaHitTest', extra_stubs=FIXTURES, args=[mode], timeout=300)
        print(result.stdout, end='')
        assert result.returncode != 0 and reason in result.stderr, result.stdout + result.stderr
        print('Deployed 0.1.4 (' + DEPLOYED + ') counterexample CONFIRMED: ' + mode)
    print('PASS campaign_aa_damage')
