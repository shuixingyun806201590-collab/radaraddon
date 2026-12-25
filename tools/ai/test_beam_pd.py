"""LZ-1 small beam point-defence turret: the REAL BeamPdBlockEntity / BeamPdTuning / BeamPdGeometry / BeamPdStatus /
BeamPdEnergy / BeamPdMenuData / BeamPdClientHook, the shared BeamWeather + BeamWeatherMath, RAM-1's SeaRamControl /
SeaRamMode and the REAL IFF rule (MunitionIffRule + MunitionIffFacts) compiled with javac next to game-boundary stubs
(signatures from the named sources; test_searam_turret.py's set plus energy / mobs / ray clip / weather), then driven tick by
tick. Covers: weather factor (clear 1 / rain 0.5 / thunder 0.25 at that position; snow / dry = clear; the light lance keeps
0.75 / 0.5), FE gate (no FE = no beam, 300 FE per lasing tick, 10 open), range 600, dose and kill time vs the CIWS anchor,
IFF (own / allied munitions never lased), line of sight, doors before the beam (art deploy 0.7 s), stow, ECS lease and
fall-back, the four modes, redstone burst, mobs switch (hostile only, munitions first), NBT, menu data.
Each mutant of the production sources must fail. Not a Minecraft compile: Gradle stays "编译待验".
Run: python tools/ai/test_beam_pd.py
"""
import sys
import ecs2_fixtures as fx
import test_searam_turret as ram

S = dict(ram.S)


def stub(name, body):
    S[name] = body


H = ram.H
vs = "com.yourname.radaraddon.vs2.VsPhysics"
S[vs] = S[vs].replace("public static long shipId(Object s){return 0L;}", "public static long hull;public static long shipId(Object s){return hull;}")
stub("net.minecraft.nbt.CompoundTag", '''public class CompoundTag {public final java.util.Map<String,Object> m=new java.util.HashMap<>();
 public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return (long)m.getOrDefault(k,0L);}
 public boolean contains(String k){return m.containsKey(k);}
 public void putFloat(String k,float v){m.put(k,v);}public float getFloat(String k){Object o=m.get(k);return o instanceof Float f?f:0f;}
 public void putDouble(String k,double v){m.put(k,v);}public double getDouble(String k){Object o=m.get(k);return o instanceof Double f?f:0d;}
 public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){Object o=m.get(k);return o instanceof Integer f?f:0;}
 public void putBoolean(String k,boolean v){m.put(k,v);}public boolean getBoolean(String k){Object o=m.get(k);return o instanceof Boolean f&&f;}
 public void putByte(String k,byte v){m.put(k,v);}public byte getByte(String k){Object o=m.get(k);return o instanceof Byte b?b:0;} }''')
stub("net.minecraft.world.level.levelgen.Heightmap", "public class Heightmap {public enum Types {MOTION_BLOCKING}}")
stub("net.minecraft.world.level.Level", '''public class Level {public boolean isClientSide;public long time=1000;public long getGameTime(){return time;}
 public boolean raining,thunder;public java.util.Set<net.minecraft.core.BlockPos> dry=new java.util.HashSet<>();public int ground=64;
 public boolean isRainingAt(net.minecraft.core.BlockPos p){return raining&&!dry.contains(new net.minecraft.core.BlockPos(p.getX(),0,p.getZ()))&&p.getY()>=ground;}
 public boolean isThundering(){return thunder;}
 public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t,int x,int z){return ground;}
 public final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> bes=new java.util.HashMap<>();
 public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int f){var b=bes.get(p);if(b!=null)b.setBlockState(s);return true;}
 public int updates;public void sendBlockUpdated(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState a,net.minecraft.world.level.block.state.BlockState b,int f){updates++;} }''')
stub("net.minecraft.world.damagesource.DamageSource", "public class DamageSource {}")
stub("net.minecraft.world.damagesource.DamageSources", "public class DamageSources {public DamageSource inFire(){return new DamageSource();}}")
stub("net.minecraft.server.level.ServerLevel", '''public class ServerLevel extends net.minecraft.world.level.Level {public int areaCode;
 public final java.util.List<net.minecraft.world.entity.Entity> mobs=new java.util.ArrayList<>();public boolean wall;public int casts;
 public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){for(var e:mobs)if(e.getUUID().equals(id))return e;return null;}
 public net.minecraft.world.damagesource.DamageSources damageSources(){return new net.minecraft.world.damagesource.DamageSources();}
 @SuppressWarnings("unchecked") public <T extends net.minecraft.world.entity.Entity> java.util.List<T> getEntitiesOfClass(Class<T> c,net.minecraft.world.phys.AABB b,java.util.function.Predicate<? super T> p){
  var o=new java.util.ArrayList<T>();for(var e:mobs)if(c.isInstance(e)&&b.contains(e.position())&&p.test((T)e))o.add((T)e);return o;} }''')
stub("net.minecraft.world.phys.AABB", '''public class AABB {final net.minecraft.world.phys.Vec3 lo,hi;public AABB(net.minecraft.core.BlockPos p){lo=new net.minecraft.world.phys.Vec3(p.getX(),p.getY(),p.getZ());hi=lo.add(1,1,1);}
 public AABB(net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){lo=a;hi=b;}
 public AABB inflate(double d){return new AABB(lo.add(-d,-d,-d),hi.add(d,d,d));}
 public boolean contains(net.minecraft.world.phys.Vec3 v){return v.x>=lo.x&&v.x<=hi.x&&v.y>=lo.y&&v.y<=hi.y&&v.z>=lo.z&&v.z<=hi.z;} }''')
stub("net.minecraft.world.entity.Entity", '''public class Entity {static int next=100;public final int id=next++;public final java.util.UUID uuid=java.util.UUID.randomUUID();public net.minecraft.world.phys.Vec3 pos=net.minecraft.world.phys.Vec3.ZERO;public boolean alive=true,threat,round;
 public long launchShip;public int stamp;public final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public float height=0.5f;
 public int getId(){return id;}public java.util.UUID getUUID(){return uuid;}public net.minecraft.world.phys.Vec3 position(){return pos;}public boolean isAlive(){return alive;}public boolean isRemoved(){return !alive;}
 public float getBbHeight(){return height;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;} }''')
stub("net.minecraft.world.entity.LivingEntity", '''public class LivingEntity extends net.minecraft.world.entity.Entity {public int fire;public float hurt;
 public void setSecondsOnFire(int s){fire=s;}public boolean hurt(net.minecraft.world.damagesource.DamageSource s,float a){hurt+=a;return true;} }''')
stub("net.minecraft.world.entity.Mob", "public class Mob extends LivingEntity {}")
stub("net.minecraft.world.entity.monster.Enemy", "public interface Enemy {}")
stub("net.minecraft.world.entity.player.Player", "public class Player extends net.minecraft.world.entity.LivingEntity {}")
stub("net.minecraftforge.energy.IEnergyStorage", "public interface IEnergyStorage {int receiveEnergy(int a,boolean s);int getEnergyStored();}")
stub("net.minecraftforge.energy.EnergyStorage", '''public class EnergyStorage implements IEnergyStorage {protected int energy,capacity,maxReceive,maxExtract;
 public EnergyStorage(int c,int r,int e){capacity=c;maxReceive=r;maxExtract=e;}
 public int receiveEnergy(int a,boolean s){int n=Math.min(capacity-energy,Math.min(maxReceive,a));if(!s)energy+=n;return n;}public int getEnergyStored(){return energy;} }''')
stub("net.minecraftforge.common.capabilities.ForgeCapabilities", "public class ForgeCapabilities {public static final Capability<net.minecraftforge.energy.IEnergyStorage> ENERGY=new Capability<>();public static final Capability<Object> ITEM_HANDLER=new Capability<>();}")
S["net.minecraft.world.level.block.entity.BlockEntity"]=S["net.minecraft.world.level.block.entity.BlockEntity"].replace("public void invalidateCaps(){}","public void onLoad(){}public void invalidateCaps(){}")
stub("com.yourname.radaraddon.vs2.WorldShipRayKind", "public enum WorldShipRayKind {MISS,BLOCK}")
stub("com.yourname.radaraddon.vs2.WorldShipRayHit", "public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location,WorldShipRayKind kind) {public boolean miss(){return kind==WorldShipRayKind.MISS;}}")
stub("com.yourname.radaraddon.vs2.WorldShipRayClip", '''public class WorldShipRayClip {
 public static WorldShipRayHit clipWorld(net.minecraft.world.level.Level l,net.minecraft.world.phys.Vec3 a,net.minecraft.world.phys.Vec3 b){var s=(net.minecraft.server.level.ServerLevel)l;s.casts++;
  return s.wall?new WorldShipRayHit(a.add(b.subtract(a).scale(0.5)),WorldShipRayKind.BLOCK):new WorldShipRayHit(b,WorldShipRayKind.MISS);} }''')
stub("com.yourname.radaraddon.beampd.BeamPdBlock", "public class BeamPdBlock {public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING=new net.minecraft.world.level.block.state.properties.DirectionProperty(\"facing\");}")
stub("com.yourname.radaraddon.beampd.BeamPdRegistry", "public class BeamPdRegistry {" + H + "public static final H<net.minecraft.world.level.block.entity.BlockEntityType<BeamPdBlockEntity>> BE=new H<>(new net.minecraft.world.level.block.entity.BlockEntityType<>());}")
stub("com.yourname.radaraddon.beampd.BeamPdMenu", "public class BeamPdMenu extends net.minecraft.world.inventory.AbstractContainerMenu {public BeamPdMenu(int i,net.minecraft.world.entity.player.Inventory v,net.minecraft.core.BlockPos p,net.minecraft.world.inventory.ContainerData d){}}")
stub("com.yourname.radaraddon.beampd.BeamPdAi", '''public class BeamPdAi {
 public static boolean ai;
 public static net.minecraft.world.entity.Entity shell,bomb;
 static boolean cannon(net.minecraft.world.entity.Entity e){return e!=null&&(e==shell||e.round);}
 static boolean inbound(net.minecraft.world.phys.Vec3 c,net.minecraft.world.entity.Entity e){
   if(priorityNeed(e)!=8)return true;
   double z=c.z-e.position().z;
   return BeamPdTuning.shellWindow(z*z,z*8,64);
 }
 static boolean powered(long id){return ai;}
 static boolean protectedRound(net.minecraft.server.level.ServerLevel l,long id,net.minecraft.world.entity.Entity e){return e.launchShip==95;}
 static int priorityNeed(net.minecraft.world.entity.Entity e){return e==null || !e.isAlive()?0:cannon(e)?8:e==bomb?28:0;}
 static void supplement(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 p, java.util.List<com.yourname.radaraddon.ActiveMissileSnap> s){}
}''')
# BeamPdKill: hit counts as CombatRangeConfig (checked against the source by test_beam_pd_assets), kill recorded.
stub("com.yourname.radaraddon.beampd.BeamPdKill", '''public class BeamPdKill {public static final java.util.List<java.util.UUID> killed=new java.util.ArrayList<>();
 public static int need(net.minecraft.world.entity.Entity t){return BeamPdTuning.NEED_MISSILE;}
 public static void kill(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.entity.Entity t){killed.add(t.getUUID());t.alive=false;} }''')
for k in ["com.yourname.radaraddon.antimissile.SeaRamBlock", "com.yourname.radaraddon.antimissile.AmRegistry", "com.yourname.radaraddon.antimissile.SeaRamMenu",
          "com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems", "com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities",
          "com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds", "com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity",
          "com.yourname.radaraddon.bread.procedures.RackVsLaunch", "net.minecraft.world.entity.projectile.AbstractArrow", "net.minecraftforge.items.IItemHandler",
          "com.yourname.radaraddon.ActiveMissileSnap"]:
    S.pop(k, None)

stub("com.yourname.radaraddon.ActiveMissileIndex", '''public class ActiveMissileIndex {public static final java.util.List<net.minecraft.world.entity.Entity> all=new java.util.ArrayList<>();
 public static java.util.List<ActiveMissileSnap> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 at,double r){var o=new java.util.ArrayList<ActiveMissileSnap>();for(var e:all)if(e.isAlive()&&e.position().distanceTo(at)<=r)o.add(new ActiveMissileSnap(e.getUUID(),e.position(),0));return o;}
 public static net.minecraft.world.entity.Entity resolve(net.minecraft.server.level.ServerLevel l,java.util.UUID id){for(var e:all)if(e.getUUID().equals(id))return e;return null;} }''')
stub("com.yourname.radaraddon.combat.IncomingMunitionFilter", '''public class IncomingMunitionFilter {
 public static boolean ignoreForWarnAndAps(net.minecraft.server.level.ServerLevel l,long own,net.minecraft.world.phys.Vec3 at,net.minecraft.world.entity.Entity e){
  if(e==null||!e.isAlive())return true;
  MunitionIffFacts f=new MunitionIffFacts();f.ownShipId=own;f.ownCode=MunitionIffRule.ownCode(own,0,0,l.areaCode);f.launchShip=e.launchShip;f.stampCode=e.stamp;
  return MunitionIffRule.friendly(f);} }''')
stub("com.yourname.radaraddon.aps.ApsInterceptorGuidance", "public class ApsInterceptorGuidance {public static boolean isValidThreat(net.minecraft.world.entity.Entity e){return e!=null&&e.isAlive()&&e.threat;}}")

HARNESS = r'''
import com.yourname.radaraddon.beampd.*;import com.yourname.radaraddon.antimissile.*;import com.yourname.radaraddon.beam.*;import com.yourname.radaraddon.*;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.entity.*;import net.minecraft.world.phys.*;import net.minecraft.nbt.*;
public class BeamRun {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static ServerLevel l;static BeamPdBlockEntity be;static final BlockPos P=new BlockPos(0,64,0),CONSOLE=new BlockPos(10,65,-20);
 static BeamPdBlockEntity fresh(int fe){l=new ServerLevel();ActiveMissileIndex.all.clear();BeamPdKill.killed.clear();
  var st=new net.minecraft.world.level.block.state.BlockState().setValue(BeamPdBlock.FACING,Direction.NORTH);
  be=new BeamPdBlockEntity(P,st);be.setLevel(l);be.energyStorage().set(fe);return be;}
 static Entity missile(double x,double y,double z){Entity e=new Entity();e.threat=true;e.pos=new Vec3(x,y,z);ActiveMissileIndex.all.add(e);return e;}
 static Entity round(int z){Entity e=missile(0,65.5,z);e.round=true;return e;}
 static void run(int ticks){for(int i=0;i<ticks;i++){l.time++;BeamPdBlockEntity.tick(l,P,be.getBlockState(),be);}}
 static int runUntilKill(int max){for(int i=1;i<=max;i++){run(1);if(!BeamPdKill.killed.isEmpty())return i;}return -1;}
 static void redstone(boolean on){try{var m=BeamPdBlockEntity.class.getDeclaredMethod("redstone",boolean.class);m.setAccessible(true);m.invoke(be,on);}catch(Exception x){throw new RuntimeException(x);}}
 public static void main(String[] a){
  BeamPdAi.ai=true;fresh(0);run(22);
  req(be.phase()==BeamPdTuning.P_READY && be.energyStorage().getEnergyStored()==0,"AI ready without stored energy");
  Entity slow=missile(0,65.5,-80);run(50);
  req(slow.isAlive()&&slow.data.getFloat(BeamPdBlockEntity.NBT_DOSE)>0,"AI missile low dose");
  BeamPdAi.shell=missile(0,65.5,-80);BeamPdAi.shell.launchShip=95;run(3);
  req(BeamPdAi.shell.isAlive()&&!BeamPdAi.shell.getUUID().equals(be.target()),"same-side CBC veto in both scans");
  slow.launchShip=95;run(1);
  req(!slow.getUUID().equals(be.target()),"release held target on identity correction");
  slow.launchShip=0;
  BeamPdAi.shell=missile(0,65.5,-450);BeamPdAi.shell.threat=false;run(1);
  req(BeamPdAi.shell.isAlive(),"distant CBC survives");
  req(!BeamPdTuning.shellWindow(100,-10,1)&&!BeamPdTuning.shellWindow(2500,10,1),"receding and crossing");
  Entity first=round(-70);run(8);
  req(first.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"one inbound across scans");
  Entity second=round(-80),third=round(-90);
  ActiveMissileIndex.all.add(second); // Shared index + supplementary scan may see the same UUID.
  round(80);round(-400);round(-50).launchShip=95;
  run(10);
  req(first.isAlive()&&!first.getUUID().equals(be.target())&&!be.ecsEngage(l,first),"three plus duplicate, friendly, receding, distant shells");
  Entity fourth=round(-100);l.wall=true;run(2);
  req(be.saveWithoutMetadata().getLong("PdShellReady")==0,"blocked shots do not arm");
  l.wall=false;run(1);long start=l.time;
  req(be.saveWithoutMetadata().getLong("PdShellReady")==start+260,"four distinct hostile inbound");
  req(first.getUUID().equals(be.target())&&first.data.getFloat(BeamPdBlockEntity.NBT_DOSE)>0,"fires on activation");
  run(4);req(first.isAlive(),"one turret needs longer dwell");
  run(1);req(!first.isAlive()&&slow.isAlive(),"six ticks at 70 blocks");
  req(be.getUpdateTag().contains("cTx"),"terminal kill still renders");
  third.alive=fourth.alive=false;run(1);
  req(second.getUUID().equals(be.target()),"one shell during active window");
  second.alive=false;
  BeamPdAi.bomb=missile(0,65.5,-500);BeamPdAi.bomb.threat=false;run(2);
  req(!BeamPdAi.bomb.isAlive()&&slow.isAlive(),"bomb in two ticks");
  l.time=start+98;
  Entity tail=round(-50);round(-60);round(-70);round(-80);run(1);
  float lastDose=tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE);
  req(lastDose>0&&be.saveWithoutMetadata().getLong("PdShellReady")==start+260,"tick 99 no extension");
  run(1);
  req(tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==lastDose&&!tail.getUUID().equals(be.target()),"tick 100 drops held round");
  req(!be.ecsEngage(l,tail),"ECS respects cooldown");
  var saved=be.saveWithoutMetadata();
  var main=be;
  be=new BeamPdBlockEntity(P,main.getBlockState());be.setLevel(l);run(22);
  req(!tail.getUUID().equals(be.target())&&be.saveWithoutMetadata().getLong("PdShellReady")==start+260,"shared cooldown for second turret");
  com.yourname.radaraddon.vs2.VsPhysics.hull=41;run(1);
  req(tail.getUUID().equals(be.target()),"independent AI vehicle");
  com.yourname.radaraddon.vs2.VsPhysics.hull=0;
  fresh(0);be.load(saved);l.time=start+124;
  tail=round(-50);round(-60);round(-70);round(-80);run(20);
  req(tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"reload cannot reset cooldown");
  BeamPdAi.bomb=missile(0,65.5,-500);BeamPdAi.bomb.threat=false;run(2);
  req(!BeamPdAi.bomb.isAlive(),"cooldown only applies to shells");
  be.setMode(SeaRamMode.OFF);run(1);be.setMode(SeaRamMode.AUTO);
  l.time=start+258;run(1);
  req(tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"tick 259 even after mode change");
  run(1);req(tail.getUUID().equals(be.target()),"tick 260 rearms from current four");
  fresh(0);run(22);round(-70);round(-80);round(-90);round(-100);run(1);
  ActiveMissileIndex.all.clear();run(260);tail=round(-70);run(6);
  req(tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"old rounds never rearm system");

  be.setMode(SeaRamMode.OFF);BeamPdAi.shell=missile(0,65.5,-350);BeamPdAi.shell.threat=false;run(25);
  req(BeamPdAi.shell.isAlive(),"AI respects off");
  BeamPdAi.ai=false;be.setMode(SeaRamMode.AUTO);run(30);
  req(be.energy()==0&&BeamPdAi.shell.isAlive(),"AI ownership ends without free FE");

  fresh(BeamPdTuning.FE_CAPACITY);tail=round(-55);run(35);
  req(tail.data.getFloat(BeamPdBlockEntity.NBT_DOSE)>0,"player turret still engages a single valid threat");
  // ---- weather: shared rule, own numbers; the light lance keeps its own.
  req(BeamWeatherMath.factor(false,false,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==1.0&&BeamWeatherMath.factor(true,false,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==0.5
   &&BeamWeatherMath.factor(true,true,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==0.25&&BeamWeatherMath.factor(false,true,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==1.0,"clear 1 / rain .5 / thunder .25 / thunder elsewhere 1");
  req(BeamWeatherMath.factor(true,false)==0.75&&BeamWeatherMath.factor(true,true)==0.5,"light lance numbers unchanged");
  fresh(0);l.raining=true;req(BeamWeather.factor(l,P,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==0.5,"rain at the turret");
  l.thunder=true;req(BeamWeather.factor(l,P,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==0.25,"thunderstorm");
  l.dry.add(new BlockPos(0,0,0));req(BeamWeather.factor(l,P,BeamPdTuning.RAIN,BeamPdTuning.THUNDER)==1.0,"no rain here (desert / snow): clear");

  // ---- dose / kill time anchor: a little below the CIWS (0.88..0.18 hits per tick inside 180), 3x the reach.
  req(Math.abs(BeamPdTuning.dose(0,1)-0.6)<1e-9&&Math.abs(BeamPdTuning.dose(600,1)-0.36)<1e-9&&BeamPdTuning.dose(601,1)==0,"dose near / far / outside");
  double ciws90=Math.max(0.18,Math.min(0.9,0.88-90/180.0*0.62));req(BeamPdTuning.dose(90,1)<ciws90&&BeamPdTuning.dose(90,1)>ciws90*0.9,"at 90 blocks slightly below the CIWS ("+BeamPdTuning.dose(90,1)+" vs "+ciws90+")");
  req(BeamPdTuning.dose(300,0.5)==BeamPdTuning.dose(300,1)*0.5,"weather scales the dose");
  req(BeamPdTuning.RANGE==600,"range 600");

  // ---- AUTO: doors first (14 ticks), then lase, kill in about need/dose ticks; FE drawn.
  fresh(BeamPdTuning.FE_CAPACITY);Entity h=missile(0,65.5,-300);for(int i=0;i<BeamPdTuning.SEARCH_TICKS&&be.target()==null;i++)run(1);
  req(be.target()!=null&&be.target().equals(h.getUUID())&&be.phase()==BeamPdTuning.P_OPENING,"target taken, doors opening ("+be.phase()+")");
  run(BeamPdTuning.DEPLOY_TICKS-2);req(be.phase()==BeamPdTuning.P_OPENING&&h.data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"no beam before the doors are open");
  int fe0=be.energy();int t=runUntilKill(400);
  int expect=BeamPdTuning.ticksToKill(300,1,BeamPdTuning.NEED_MISSILE);
  req(t>=expect&&t<=expect+6,"killed in "+t+" ticks (dose model "+expect+")");
  req(be.lastResult()==BeamPdStatus.R_KILLED&&be.kills()==1&&be.lastSource()==BeamPdStatus.S_AUTO,"result / source / kills");
  int used=fe0-be.energy();req(used>=expect*BeamPdTuning.FE_FIRE&&used<=(expect+8)*BeamPdTuning.FE_FIRE,"FE drawn "+used);
  // stows after the hold time + stow clip
  run(BeamPdTuning.HOLD_OPEN_TICKS+BeamPdTuning.STOW_TICKS+3);req(be.phase()==BeamPdTuning.P_STOWED,"stowed again ("+be.phase()+")");
  // rain doubles the time
  fresh(BeamPdTuning.FE_CAPACITY);l.raining=true;missile(0,65.5,-300);run(20);int tr=runUntilKill(800);
  req(tr>=BeamPdTuning.ticksToKill(300,0.5,16)-20&&tr<=BeamPdTuning.ticksToKill(300,0.5,16)+6,"rain: killed in "+tr);

  // ---- FE gate
  fresh(0);missile(0,65.5,-200);run(60);req(be.phase()==BeamPdTuning.P_STOWED&&ActiveMissileIndex.all.get(0).data.getFloat(BeamPdBlockEntity.NBT_DOSE)==0,"no FE: nothing");
  fresh(BeamPdTuning.FE_FIRE*5+BeamPdTuning.FE_READY*BeamPdTuning.DEPLOY_TICKS+50);Entity e2=missile(0,65.5,-200);run(60);
  req(BeamPdKill.killed.isEmpty()&&be.energy()<BeamPdTuning.FE_FIRE&&be.phase()!=BeamPdTuning.P_LASING,"FE runs out: beam stops");
  req(be.energy()>=0&&!be.energyStorage().draw(be.energy()+1)&&be.energy()>=0,"a draw is all or nothing, never below zero");
  req(be.energyStorage().receiveEnergy(5000,false)==BeamPdTuning.FE_RECEIVE,"intake capped per tick");

  // ---- range
  fresh(BeamPdTuning.FE_CAPACITY);missile(0,65.5,-590);run(5);req(be.target()!=null,"590 engaged");
  fresh(BeamPdTuning.FE_CAPACITY);missile(0,65.5,-615);run(40);req(be.target()==null,"615 not engaged");

  // ---- IFF: closer friendly skipped, farther hostile engaged; friendly only -> nothing.
  fresh(BeamPdTuning.FE_CAPACITY);l.areaCode=7;Entity fr=missile(0,66,-60);fr.stamp=7;Entity ho=missile(0,66,-300);run(5);
  req(ho.getUUID().equals(be.target()),"friendly skipped, hostile taken");
  fresh(BeamPdTuning.FE_CAPACITY);l.areaCode=7;Entity fr2=missile(0,66,-80);fr2.stamp=7;run(60);
  req(be.target()==null&&be.lastResult()==BeamPdStatus.R_FRIENDLY,"friendly only: no beam");
  req(!be.ecsEngage(l,fr2)&&be.lastResult()==BeamPdStatus.R_FRIENDLY,"ECS order at a friendly refused");

  // ---- line of sight
  fresh(BeamPdTuning.FE_CAPACITY);l.wall=true;missile(0,65.5,-200);run(40);req(be.target()==null&&be.lastResult()==BeamPdStatus.R_BLOCKED,"wall: not taken");
  req(l.casts<=BeamPdTuning.LOS_TRIES*9,"cast budget ("+l.casts+")");
  fresh(BeamPdTuning.FE_CAPACITY);Entity w=missile(0,65.5,-550);run(30);req(w.getUUID().equals(be.target()),"held");
  l.wall=true;float d0=w.data.getFloat(BeamPdBlockEntity.NBT_DOSE);run(BeamPdTuning.LOS_LOST_TICKS+BeamPdTuning.LOS_RECHECK+2);
  req(be.target()==null,"blocked for LOS_LOST_TICKS: dropped");
  req(w.data.getFloat(BeamPdBlockEntity.NBT_DOSE)<=d0+BeamPdTuning.DOSE_NEAR*BeamPdTuning.LOS_RECHECK+1e-6,"no dose through the wall");

  // ---- ECS lease and fall-back
  req(SeaRamControl.LEASE_TICKS>40,"lease outlives the idle scan");
  fresh(BeamPdTuning.FE_CAPACITY);be.notifyEcs(CONSOLE);Entity m1=missile(0,65.5,-300);run(SeaRamControl.LEASE_TICKS-2);
  req(be.target()==null&&be.ecsHeld()&&CONSOLE.equals(be.ecsConsole()),"leased: no own search");
  be.notifyEcs(CONSOLE);req(be.ecsEngage(l,m1)&&m1.getUUID().equals(be.target())&&be.ecsBusy(),"ECS order taken");
  run(5);req(m1.getUUID().equals(be.target()),"ECS target held under lease");
  be.releaseEcs(CONSOLE);run(1);req(!be.ecsHeld()&&!be.ecsBusy(),"release drops the ECS target");
  run(BeamPdTuning.SEARCH_TICKS);req(m1.getUUID().equals(be.target()),"back to own search");
  fresh(BeamPdTuning.FE_CAPACITY);be.notifyEcs(CONSOLE);Entity m2=missile(0,65.5,-300);run(SeaRamControl.LEASE_TICKS+BeamPdTuning.SEARCH_TICKS+1);
  req(!be.ecsHeld()&&m2.getUUID().equals(be.target()),"lease timed out -> own search");

  // ---- modes
  fresh(BeamPdTuning.FE_CAPACITY);be.setMode(SeaRamMode.ECS);missile(0,65.5,-300);run(40);req(be.target()==null,"ECS mode: no own search");
  be.notifyEcs(CONSOLE);req(be.ecsHeld(),"ECS mode takes the lease");
  fresh(BeamPdTuning.FE_CAPACITY);be.setMode(SeaRamMode.REDSTONE);Entity r1=missile(0,65.5,-300);run(40);req(be.target()==null,"REDSTONE: idle");
  be.notifyEcs(CONSOLE);req(!be.ecsHeld(),"REDSTONE refuses the lease");
  redstone(true);run(BeamPdTuning.SEARCH_TICKS);req(r1.getUUID().equals(be.target()),"pulse: burst on the nearest threat");
  run(BeamPdTuning.REDSTONE_BURST+2);req(be.target()==null||!BeamPdKill.killed.isEmpty(),"burst ends");
  fresh(BeamPdTuning.FE_CAPACITY);be.setMode(SeaRamMode.OFF);missile(0,65.5,-300);redstone(true);be.notifyEcs(CONSOLE);run(60);
  req(be.target()==null&&!be.ecsHeld()&&be.lastResult()==BeamPdStatus.R_MODE,"OFF: nothing");

  // ---- mobs: off by default; on = hostile mobs only, munitions first
  fresh(BeamPdTuning.FE_CAPACITY);Mob z=new HostileMob();z.pos=new Vec3(0,64,-40);l.mobs.add(z);Mob cow=new Mob();cow.pos=new Vec3(0,64,-20);l.mobs.add(cow);
  run(60);req(be.target()==null&&!be.mobs(),"mobs off by default");
  be.toggleMobs();run(80);req(z.getUUID().equals(be.target())&&z.fire>0&&z.hurt>0&&cow.fire==0,"hostile mob burned, passive mob left alone");
  Entity m3=missile(0,65.5,-300);run(BeamPdTuning.SEARCH_TICKS*2);req(m3.getUUID().equals(be.target()),"a munition pre-empts the mob");
  req(BeamPdTuning.MOB_RANGE<=BeamPdTuning.RANGE,"mob search capped");

  // ---- NBT
  fresh(1234);be.setMode(SeaRamMode.REDSTONE);be.toggleMobs();var tag=be.saveWithoutMetadata();
  fresh(0);be.load(tag);req(be.mode()==SeaRamMode.REDSTONE&&be.mobs()&&be.energy()==1234,"NBT round trip");
  fresh(5);be.load(new CompoundTag());req(be.mode()==SeaRamMode.AUTO&&!be.mobs()&&be.energy()==0,"missing keys: AUTO, mobs off");

  // ---- menu data
  fresh(BeamPdTuning.FE_CAPACITY);be.notifyEcs(CONSOLE);var d=new BeamPdMenuData(be);
  req(d.get(BeamPdStatus.D_ENERGY_K)==BeamPdTuning.FE_CAPACITY/1000&&d.get(BeamPdStatus.D_LEASED)==1&&d.get(BeamPdStatus.D_ECS_DZ)==-20,"menu energy / lease / station offset");
  for(int i=0;i<d.getCount();i++)req(d.get(i)>=-32768&&d.get(i)<=32767,"slot "+i+" fits a short");
  System.out.println("PASS beam pd "+n);
 }
 static class HostileMob extends Mob implements net.minecraft.world.entity.monster.Enemy {}
}
'''

REAL = ["beampd/BeamPdSalvo.java", "beampd/BeamPdBlockEntity.java", "beampd/BeamPdTuning.java", "beampd/BeamPdGeometry.java", "beampd/BeamPdStatus.java",
        "beampd/BeamPdEnergy.java", "beampd/BeamPdMenuData.java", "beampd/BeamPdClientHook.java",
        "beam/BeamWeather.java", "beam/BeamWeatherMath.java", "ActiveMissileSnap.java",
        "antimissile/SeaRamControl.java", "antimissile/SeaRamMode.java", "antimissile/SeaRamGeometry.java",
        "combat/MunitionIffRule.java", "combat/MunitionIffFacts.java"]

MUTANTS = [
    ("beampd/BeamPdSalvo.java", "MIN_ROUNDS = 4", "MIN_ROUNDS = 3"),
    ("beampd/BeamPdSalvo.java", "ACTIVE = 5 * 20", "ACTIVE = 6 * 20"),
    ("beampd/BeamPdSalvo.java", "COOLDOWN = 8 * 20", "COOLDOWN = 7 * 20"),
    ("beampd/BeamPdTuning.java", "need == NEED_SHELL ? 2.5", "need == NEED_SHELL ? 5"),
    ("beampd/BeamPdTuning.java", "RAIN = 0.5, THUNDER = 0.25;", "RAIN = 0.75, THUNDER = 0.5;"),
    ("beampd/BeamPdTuning.java", "RANGE = 600;", "RANGE = 400;"),
    ("beampd/BeamPdTuning.java", "DOSE_NEAR = 0.6, DOSE_FAR = 0.36;", "DOSE_NEAR = 0.9, DOSE_FAR = 0.36;"),
    ("beampd/BeamPdTuning.java", "return phase == P_LASING ? FE_FIRE :", "return phase == P_LASING ? 0 :"),
    ("beampd/BeamPdTuning.java", "case P_OPENING -> sinceChange >= DEPLOY_TICKS ?", "case P_OPENING -> sinceChange >= 0 ?"),
    ("beampd/BeamPdTuning.java", ": idleTicks >= HOLD_OPEN_TICKS ? P_CLOSING : P_READY;", ": P_READY;"),
    ("beampd/BeamPdTuning.java", "return energy >= FE_FIRE;", "return energy >= 0;"),
    ("beam/BeamWeatherMath.java", "return rainingHere ? (thundering ? thunder : rain) : CLEAR;", "return thundering ? thunder : rainingHere ? rain : CLEAR;"),
    ("beam/BeamWeather.java", "boolean raining = level.isRainingAt(sky);", "boolean raining = level.isRainingAt(sky) || level.isThundering();"),
    ("beampd/BeamPdBlockEntity.java", "if (protectedTarget(sl, c, e)) { last = BeamPdStatus.R_FRIENDLY; continue; }", ""),
    ("beampd/BeamPdBlockEntity.java", "if (clear(sl, c, aimPoint(e))) return e;", "if (true) return e;"),
    ("beampd/BeamPdBlockEntity.java", "boolean auto = SeaRamControl.autonomous(mode, leased);", "boolean auto = mode != SeaRamMode.OFF;"),
    ("beampd/BeamPdBlockEntity.java", "m -> m instanceof Enemy && m.isAlive() && !m.isRemoved());", "m -> m.isAlive() && !m.isRemoved());"),
    ("beampd/BeamPdBlockEntity.java", "if (t != null && targetMob && Math.floorMod(now - phaseKey, BeamPdTuning.SEARCH_TICKS) == 0 && auto) {", "if (false) {"),
    ("beampd/BeamPdBlockEntity.java", "mode = tag.contains(NBT_MODE) ? SeaRamMode.fromCode(tag.getByte(NBT_MODE)) : SeaRamMode.AUTO;", "mode = SeaRamMode.fromCode(tag.getByte(NBT_MODE) + 3);"),
    ("beampd/BeamPdBlockEntity.java", "if (ecsConsole == null || console == null || ecsConsole.equals(console)) {", "if (false) {"),
    ("beampd/BeamPdBlockEntity.java", "return blocked >= BeamPdTuning.LOS_LOST_TICKS ? BeamPdStatus.R_BLOCKED : BeamPdStatus.R_NONE;", "return BeamPdStatus.R_NONE;"),
    ("beampd/BeamPdEnergy.java", "if (energy < fe) return false;", ""),
]


def tree(over=None):
    t = fx.base_tree()
    t.files["net/minecraft/world/phys/Vec3.java"] = t.files["net/minecraft/world/phys/Vec3.java"].replace("public Vec3 add(Vec3 b)", ram.VEC_EXTRA, 1)
    for k, v in S.items():
        t.add(k, v)
    for rel in REAL:
        t.real(rel)
    if over:
        rel, old, new = over
        key = fx.PKG + rel
        assert t.files[key].count(old) == 1, (rel, old)
        t.files[key] = t.files[key].replace(old, new)
    t.raw("BeamRun.java", HARNESS)
    return t


def main():
    ok, out = fx.compile_run(tree(), "BeamRun")
    print("\n".join(x for x in out.strip().splitlines() if "Picked up" not in x)[-3000:])
    if not ok:
        return 1
    caught = 0
    for m in MUTANTS:
        ok2, out2 = fx.compile_run(tree(m), "BeamRun")
        if ok2:
            print("MUTANT SURVIVED:", m[0], m[1][:90])
            return 1
        if out2.startswith("COMPILE"):
            print("MUTANT DOES NOT COMPILE:", m[0], m[1][:90], "\n".join(x for x in out2.splitlines() if "Picked" not in x)[:800])
            return 1
        caught += 1
    print("PASS beam pd mutants %d/%d caught" % (caught, len(MUTANTS)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
