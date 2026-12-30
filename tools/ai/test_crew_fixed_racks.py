"""Shipping fixed-rack receipt, discovery and group classes; explicit world/native dispatch doubles.

This is not a Minecraft launch. Native family transactions are exercised separately.
The native dispatcher double deliberately returns misleading results to test the receipt boundary.
"""
from pathlib import Path
import os, subprocess, tempfile

ROOT=Path(__file__).resolve().parents[2]/'src/main/java/com/yourname/radaraddon'
B='com.yourname.radaraddon.'
CP_FILE=Path('C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-classpath.txt')
S={
B+'bread.BombReleaseAudio':'''public final class BombReleaseAudio {
 public static int plays;
 public static boolean supports(net.minecraft.world.entity.Entity e){return e!=null;}
 public static void play(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){plays++;}}''',
B+'debug.CombatPerfProbe':'''public final class CombatPerfProbe {
 public static long start(){return 0L;}
 public static void admitted(boolean rack,long start,boolean accepted){}}''',
B+'crew.CrewArmService':'''public class CrewArmService {public static boolean supports(int k){return k==15||k==75||k==76||k==77;}public static boolean ready(Object l,Object p){return false;}}''',
B+'crew.CrewArmLaunch':'''public class CrewArmLaunch {
 public static boolean fire(Object l,Object p,Object op,java.util.function.BooleanSupplier f){return false;}
 public static boolean admit(Object l,Object p,Object e,java.util.function.BooleanSupplier f){return f.getAsBoolean();}}''',
B+'crew.CrewIrService':'''public class CrewIrService {
 public static boolean supports(int k){return k==13||k==16||k==80||k==81||k==82;}
 public static boolean enabled(Object l,Object p){return false;}public static boolean ready(Object l,Object p){return false;}
 public static boolean fire(Object l,Object p,Object op,java.util.function.BooleanSupplier f){return false;}
 public static boolean admit(Object l,Object p,Object e,java.util.function.BooleanSupplier f){return f.getAsBoolean();}}''',
B+'crew.CrewRackRadarLaunch':'''public class CrewRackRadarLaunch {
 public static final int NONE=0,AIR=1,SAM=2;
 public static boolean ready(net.minecraft.server.level.ServerLevel l,Object s,int role){return true;}
 public static boolean fire(net.minecraft.server.level.ServerLevel l,Object s,net.minecraft.core.BlockPos p,net.minecraft.server.level.ServerPlayer op,int role,java.util.function.BooleanSupplier f){return f.getAsBoolean();}
 public static boolean admit(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.entity.Entity e,java.util.function.BooleanSupplier f){return f.getAsBoolean();}}
''',
B+'bread.cannon.CrewRackGps':'''public class CrewRackGps {public static boolean admit(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,net.minecraft.world.entity.Entity e,java.util.function.BooleanSupplier add){return add.getAsBoolean();}}''',
B+'crew.backend.CrewRackTarget':'''public class CrewRackTarget {
 public CrewRackTarget(Object l,Object s,Object e,Object p){}public com.yourname.radaraddon.crew.CrewWeaponTools tools(){return com.yourname.radaraddon.crew.CrewWeaponTools.NONE;}
 public com.yourname.radaraddon.crew.CrewWeaponTarget target(){return com.yourname.radaraddon.crew.CrewWeaponTarget.NONE;}public void target(net.minecraft.world.phys.Vec3 p){}
 public boolean armReady(){return true;}public boolean irReady(){return true;}public boolean radarReady(){return true;}public boolean validProgram(){return true;}public boolean fire(Object p,java.util.function.BooleanSupplier f){return f.getAsBoolean();}}
''',
'net.minecraft.world.level.LevelAccessor':'public interface LevelAccessor {}',
'net.minecraft.world.level.Level':'''public class Level implements LevelAccessor {}''',
'net.minecraft.world.level.block.Block':'''public class Block {
 public final boolean supported,entity;public Block(boolean s,boolean e){supported=s;entity=e;}
 public net.minecraft.network.chat.Component getName(){return net.minecraft.network.chat.Component.literal("rack");}}''',
'net.minecraft.world.level.block.state.BlockState':'''public class BlockState {
 public final net.minecraft.world.level.block.Block block;public int ammo;public boolean ready=true;public byte[] rails;
 public BlockState(net.minecraft.world.level.block.Block b,int n){block=b;ammo=n;}
 public boolean isAir(){return block==null;}public boolean hasBlockEntity(){return block!=null&&block.entity;}
 public net.minecraft.world.level.block.Block getBlock(){return block;}}''',
'net.minecraft.world.level.block.entity.BlockEntity':'''public class BlockEntity {
 public final net.minecraft.core.BlockPos pos;public final net.minecraft.world.level.block.state.BlockState state;public boolean removed;
 public BlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){pos=p;state=s;}
 public net.minecraft.core.BlockPos getBlockPos(){return pos;}public net.minecraft.world.level.block.state.BlockState getBlockState(){return state;}
 public boolean isRemoved(){return removed;}}''',
'net.minecraft.world.entity.Entity':'''public class Entity {
 public final net.minecraft.server.level.ServerLevel l;public Entity(net.minecraft.server.level.ServerLevel l){this.l=l;}
 public net.minecraft.world.level.Level level(){return l;}}''',
'net.minecraft.world.entity.projectile.Projectile':'''public class Projectile extends net.minecraft.world.entity.Entity {
 public net.minecraft.server.level.ServerPlayer owner;public Projectile(net.minecraft.server.level.ServerLevel l){super(l);}
 public void setOwner(net.minecraft.server.level.ServerPlayer p){owner=p;}}''',
'net.minecraft.server.level.ServerPlayer':'''public class ServerPlayer {
 public final ServerLevel l;public boolean alive=true,spectator;public ServerPlayer(ServerLevel l){this.l=l;}
 public ServerLevel serverLevel(){return l;}public boolean isAlive(){return alive;}public boolean isSpectator(){return spectator;}}''',
'net.minecraft.server.level.ServerLevel':'''import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.entity.BlockEntity;
 public class ServerLevel extends net.minecraft.world.level.Level {
 public boolean live=true,admit=true,campaign;public int adds;public Runnable callback;
 public final java.util.Map<BlockPos,BlockState> states=new java.util.HashMap<>();public final java.util.Map<BlockPos,BlockEntity> cells=new java.util.HashMap<>();
 public final java.util.Map<BlockPos,Long> ships=new java.util.HashMap<>();public final net.minecraft.server.level.ServerChunkCache cache=new ServerChunkCache();
 public net.minecraft.world.entity.Entity last;public boolean addFreshEntity(net.minecraft.world.entity.Entity e){adds++;last=e;if(callback!=null)callback.run();return admit;}
 public ServerChunkCache getChunkSource(){return cache;}public int getMinBuildHeight(){return -64;}public int getMaxBuildHeight(){return 320;}
 public int getSectionYFromSectionIndex(int i){return i-4;}}
''',
'net.minecraft.server.level.ServerChunkCache':'''public class ServerChunkCache {
 public final java.util.Map<Long,net.minecraft.world.level.chunk.LevelChunk> chunks=new java.util.HashMap<>();public int reads;
 public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){reads++;return chunks.get(((long)x<<32)^(z&0xffffffffL));}
 public void put(int x,int z,net.minecraft.world.level.chunk.LevelChunk c){chunks.put(((long)x<<32)^(z&0xffffffffL),c);}}
''',
'net.minecraft.world.level.chunk.LevelChunk':'''public class LevelChunk {
 public final LevelChunkSection[] sections=new LevelChunkSection[24];public LevelChunk(){java.util.Arrays.setAll(sections,i->new LevelChunkSection());}
 public int getSectionsCount(){return sections.length;}public LevelChunkSection getSection(int n){return sections[n];}}
''',
'net.minecraft.world.level.chunk.LevelChunkSection':'''import net.minecraft.world.level.block.state.BlockState;
 public class LevelChunkSection {
 public final java.util.Map<Integer,BlockState> states=new java.util.HashMap<>();public int reads;
 public boolean hasOnlyAir(){return states.isEmpty();}public boolean maybeHas(java.util.function.Predicate<BlockState> f){return states.values().stream().anyMatch(f);}
 public BlockState getBlockState(int x,int y,int z){reads++;return states.getOrDefault(x|(y<<4)|(z<<8),new BlockState(null,0));}
 public void put(int x,int y,int z,BlockState s){states.put(x|(y<<4)|(z<<8),s);}}
''',
'net.minecraft.network.chat.Component':'''public interface Component {
 static Component literal(String s){return new net.minecraft.network.chat.MutableComponent();}
 static Component translatable(String s,Object...a){return literal(s);}}
''',
'net.minecraft.network.chat.MutableComponent':'public class MutableComponent implements Component {}',
B+'vs2.VsPhysics':'''public class VsPhysics {
 public static net.minecraft.world.phys.AABB bounds=new net.minecraft.world.phys.AABB(-16,-64,-16,31,32,31);
 public static boolean isLiveLevel(net.minecraft.world.level.Level l){return l instanceof net.minecraft.server.level.ServerLevel s&&s.live;}
 public static Object shipAt(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.ships.get(p);}
 public static long shipId(Object s){return s instanceof Number n?n.longValue():0;}
 public static net.minecraft.world.phys.AABB localBounds(Object s){return bounds;}}
''',
B+'world.ExistingBlockEntities':'''public class ExistingBlockEntities {
 public static net.minecraft.world.level.block.state.BlockState blockState(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l==null?null:l.states.get(p);}
 public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.cells.get(p);}}
''',
B+'fleet.FleetLauncherBlock':'public class FleetLauncherBlock extends net.minecraft.world.level.block.Block {public FleetLauncherBlock(){super(true,true);}}',
B+'ordnance.OrdinanceKind':'''public class OrdinanceKind {public static net.minecraft.world.level.block.Block block;
 public static Object of(net.minecraft.world.level.block.state.BlockState s){return s!=null&&s.getBlock()==block?block:null;}}
''',
B+'bread.block.CombinedRackBlock':'''public class CombinedRackBlock extends net.minecraft.world.level.block.Block {
 public CombinedRackBlock(){super(true,false);}public int capacity(){return 4;}
 public com.yourname.radaraddon.bread.cannon.TestRound round(net.minecraft.world.level.block.state.BlockState s,int rail){return new com.yourname.radaraddon.bread.cannon.TestRound(s.rails[rail-1]);}}
''',
B+'bread.cannon.TestRound':'public class TestRound {public final byte kind;public TestRound(byte k){kind=k;}}',
B+'bread.block.entity.FarrocketslauncherheadBlockEntity':'''public class FarrocketslauncherheadBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public int cooldown;public FarrocketslauncherheadBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public int total(){return state.ammo;}public int getCooldown(){return cooldown;}}
''',
B+'bread.cannon.FarRocketOps':'''public class FarRocketOps {
 public static net.minecraft.world.level.block.Block head=new net.minecraft.world.level.block.Block(true,true);public static boolean tail=true;
 public static boolean isHead(net.minecraft.world.level.block.state.BlockState s){return s!=null&&s.getBlock()==head;}
 public static net.minecraft.core.Direction facing(Object s){return net.minecraft.core.Direction.SOUTH;}
 public static boolean hasWorldTail(Object l,Object p,Object f){return tail;}
 public static boolean fireCommanded(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return com.yourname.radaraddon.LaserPodRackScan.fire(l,p);}}
''',
B+'munition.MunitionLoad':'''public class MunitionLoad {public static boolean canFire(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.states.get(p).ready;}}''',
B+'crew.CrewGun':'''public class CrewGun {
 public static net.minecraft.server.level.ServerPlayer operator;public static boolean holds=true,owned=true;
 public static void register(CrewGunBackend b,int p){}
 public static boolean crewOwnsMount(Object l,Object p){return owned;}public static boolean crewHolds(Object l,Object p){return holds;}
 public static net.minecraft.server.level.ServerPlayer mountOperator(Object l,Object p){return operator;}}
''',
B+'crew.CrewShipScan':'''public class CrewShipScan {public static void forEach(net.minecraft.server.level.ServerLevel l,Object s,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> v){l.cells.values().forEach(v);}}''',
B+'crew.backend.CrewCampaignUnits':'''public class CrewCampaignUnits {public static boolean campaignUnit(net.minecraft.server.level.ServerLevel l,long s){return l.campaign;}}''',
B+'LaserPodRackScan':'''import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;
 import com.yourname.radaraddon.bread.cannon.RackNativeFire;
 public class LaserPodRackScan {
 public static int mode,invalidations,calls;public static java.util.function.BiPredicate<ServerLevel,BlockPos> route;
 public record Slot(int count){}
 public static Slot classify(BlockState s,BlockPos p){return s!=null&&!s.isAir()&&s.getBlock().supported?new Slot(s.ammo):null;}
 public static Slot classify(ServerLevel l,BlockState s,BlockPos p,net.minecraft.world.level.block.entity.BlockEntity be){return classify(s,p);}
 public static void invalidateCacheNear(BlockPos p){invalidations++;}
 public static boolean fire(ServerLevel l,BlockPos p){
  calls++;if(RackNativeFire.blocked(l,p))throw new AssertionError("authorized source blocked");
  if(route!=null)return route.test(l,p);
  if(mode==1)return true; // Legacy void procedure returned without launching.
  if(mode==4)throw new IllegalStateException("native fault");
  if(mode==5){l.states.get(p).ammo--;return true;} // Consumption without emission must not count.
  var e=new net.minecraft.world.entity.projectile.Projectile(mode==6?new ServerLevel():l);
  boolean accepted;
  if(mode==7){RackNativeFire.effect(l,p);accepted=true;}
  else accepted=RackNativeFire.add(l,mode==3?p.above():p,e);
  if(accepted&&mode!=2){var s=l.states.get(p);if(s.rails!=null){for(int i=0;i<s.rails.length;i++)if(s.rails[i]!=2){s.rails[i]=2;break;}}else s.ammo--;}
  return false; // Even a misleading return cannot erase a real committed shot.
 }}''',
}

TEST='''package com.yourname.radaraddon.bread.cannon;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.crew.*;import com.yourname.radaraddon.crew.backend.*;
import com.yourname.radaraddon.vs2.VsPhysics;import net.minecraft.core.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.*;import java.util.*;
public class FixedRackTest {
 static int checks;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static BlockPos put(ServerLevel l,int x,int y,int z,Block b,int ammo,long ship){
  var p=new BlockPos(x,y,z);var s=new BlockState(b,ammo);l.states.put(p,s);l.ships.put(p,ship);
  var c=l.cache.getChunkNow(x>>4,z>>4);if(c==null){c=new LevelChunk();l.cache.put(x>>4,z>>4,c);}c.sections[(y>>4)+4].put(x&15,y&15,z&15,s);
  if(b.entity)l.cells.put(p,new BlockEntity(p,s));return p;
 }
 static CrewGunBackend find(List<CrewWeaponMount> a,BlockPos p){return a.stream().filter(w->w.position().equals(p)).findFirst().orElseThrow().backend();}
 public static void main(String[] args){
  var l=new ServerLevel();var p=put(l,0,0,0,new Block(true,true),3,1);var q=put(l,2,0,0,new Block(true,false),1,1);
  var operator=new ServerPlayer(l);CrewGun.operator=operator;
  ok(RackNativeFire.blocked(l,p),"native external trigger yields while held");
  for(int mode:new int[]{1,2,3,5,6}){LaserPodRackScan.mode=mode;l.states.get(p).ammo=3;ok(!RackNativeFire.fire(l,p,operator),"reject missing emission, missing commit or wrong source "+mode);}
  int plays=com.yourname.radaraddon.bread.BombReleaseAudio.plays;
  l.states.get(p).ammo=3;LaserPodRackScan.mode=0;l.admit=false;ok(!RackNativeFire.fire(l,p,operator)&&l.states.get(p).ammo==3,"spawn rejection not a shot");
  ok(com.yourname.radaraddon.bread.BombReleaseAudio.plays==plays,"rejected entry dispatches no release sound");
  l.admit=true;int old=l.adds;boolean[] nested={false};l.callback=()->{nested[0]=RackNativeFire.blocked(l,p)&&!RackNativeFire.fire(l,p,operator)&&!RackNativeFire.add(l,p,new net.minecraft.world.entity.projectile.Projectile(l));};
  ok(RackNativeFire.fire(l,p,operator)&&nested[0]&&l.adds==old+1&&l.states.get(p).ammo==2,"join callback cannot reenter authorized shot");
  ok(com.yourname.radaraddon.bread.BombReleaseAudio.plays==plays+1,"one release sound despite reentrant admission");
  ok(((net.minecraft.world.entity.projectile.Projectile)l.last).owner==operator,"projectile owner is actual operator");l.callback=null;
  ok(RackNativeFire.operator(l,p)==null&&RackNativeFire.blocked(l,p),"context removed after success");
  LaserPodRackScan.mode=4;try{RackNativeFire.fire(l,p,operator);throw new AssertionError("fault swallowed");}catch(IllegalStateException expected){}
  ok(RackNativeFire.operator(l,p)==null,"context removed after native exception");LaserPodRackScan.mode=0;
  int calls=LaserPodRackScan.calls;operator.alive=false;ok(!RackNativeFire.fire(l,p,operator),"dead operator");operator.alive=true;
  operator.spectator=true;ok(!RackNativeFire.fire(l,p,operator),"spectator");operator.spectator=false;
  ok(!RackNativeFire.fire(l,p,new ServerPlayer(l))&&!RackNativeFire.fire(l,p,new ServerPlayer(new ServerLevel())),"different actual controller or dimension");
  CrewGun.holds=false;ok(!RackNativeFire.fire(l,p,operator),"no held source");CrewGun.holds=true;
  l.live=false;ok(!RackNativeFire.fire(l,p,operator),"FakeLevel refused");l.live=true;ok(calls==LaserPodRackScan.calls,"invalid authority does not invoke native route");
  l.cells.remove(p);ok(RackNativeFire.rounds(l,p)==0&&!RackNativeFire.fire(l,p,operator),"missing BE never fabricates default ammo");l.cells.put(p,new BlockEntity(p,l.states.get(p)));
  l.cells.get(p).removed=true;ok(RackNativeFire.rounds(l,p)==0,"removed BE has no usable inventory");l.cells.get(p).removed=false;
  var combined=put(l,4,0,0,new com.yourname.radaraddon.bread.block.CombinedRackBlock(),1,1);l.states.get(combined).rails=new byte[]{9,3,3,3};
  ok(RackNativeFire.rounds(l,combined)==4&&RackNativeFire.fire(l,combined,operator)&&RackNativeFire.rounds(l,combined)==3,"mixed rail count decreases even when next kind has more rounds");
  LaserPodRackScan.mode=7;ok(RackNativeFire.fire(l,p,operator),"native accepted data-index effect receipt");LaserPodRackScan.mode=0;
  CrewGun.owned=false;var e=new net.minecraft.world.entity.projectile.Projectile(l);ok(!RackNativeFire.blocked(l,p)&&RackNativeFire.add(l,p,e)&&e.owner==null,"unscoped native path retains original owner and acceptance");CrewGun.owned=true;
  put(l,7,0,0,new com.yourname.radaraddon.fleet.FleetLauncherBlock(),1,1);
  var ordinance=new Block(true,false);com.yourname.radaraddon.ordnance.OrdinanceKind.block=ordinance;put(l,8,0,0,ordinance,1,1);
  put(l,9,0,0,new Block(true,false),1,2);var negative=put(l,-1,-1,-1,new Block(true,false),1,1);
  put(l,40,0,0,new Block(true,false),1,1); // outside bounds
  var irrelevant=put(l,0,16,0,new Block(false,false),0,1);
  var provider=new CrewFixedRackBackend();var weapons=provider.weapons(l,1L);
  ok(weapons.size()==4&&weapons.stream().map(CrewWeaponMount::id).distinct().count()==4,"BE + plain palette cells, no duplicate/Fleet/ordinance/foreign/outside cells");
  ok(weapons.stream().anyMatch(w->w.position().equals(negative)),"negative build height and chunk coordinates");
  var plain=new ArrayList<BlockPos>();CrewShipBlocks.forEach(l,1L,RackNativeFire::supports,(at,s)->plain.add(at));ok(!plain.contains(p)&&plain.contains(q),"plain scan excludes BE-owned cells");
  ok(l.cache.getChunkNow(0,0).sections[5].reads==0,"irrelevant palette not expanded");
  int reads=l.cache.reads;l.live=false;ok(provider.weapons(l,1L).isEmpty()&&reads==l.cache.reads,"fake world discovery reads no chunks");l.live=true;
  var bounds=VsPhysics.bounds;VsPhysics.bounds=new net.minecraft.world.phys.AABB(Double.NaN,0,0,1,1,1);CrewShipBlocks.forEach(l,1L,RackNativeFire::supports,(at,s)->{throw new AssertionError("bad bounds visited");});ok(reads==l.cache.reads,"invalid bounds do not scan");VsPhysics.bounds=bounds;
  var backend=find(weapons,q);String id=weapons.stream().filter(w->w.position().equals(q)).findFirst().orElseThrow().id();
  ok(backend.directCrewControl()&&backend.ownsMount(l,1L,q)&&Double.isNaN(backend.aimErrorDeg(l,1L)),"exact fixed source without invented servo");
  ok(backend.fire(l,1L,1)&&backend.present(l,1L)&&backend.rounds(l,1L,1)[0]==0,"real source empties but keeps instance");
  l.states.get(q).ammo=2;ok(provider.weapons(l,1L).stream().anyMatch(w->w.id().equals(id))&&backend.readout(l,1L).ready(),"reload same address");
  l.campaign=true;ok(!backend.fire(l,1L,2),"campaign wins");l.campaign=false;
  l.ships.put(q,2L);ok(!backend.present(l,1L)&&!backend.fire(l,1L,3),"source moved to another ship");l.ships.put(q,1L);
  l.states.get(p).ammo=3;l.states.get(q).ammo=3;var group=new CrewWeaponGroup(List.of(find(weapons,p),backend),true);
  LaserPodRackScan.route=(lv,at)->{if(at.equals(p))return true;boolean admitted=RackNativeFire.add(lv,at,new net.minecraft.world.entity.projectile.Projectile(lv));if(admitted)lv.states.get(at).ammo--;return true;};
  ok(group.fire(l,1L,10)&&l.states.get(p).ammo==3&&l.states.get(q).ammo==2,"sequential group skips false native success and fires actual second source");
  LaserPodRackScan.route=null;ok(group.fire(l,1L,11)&&l.states.get(p).ammo==2&&l.states.get(q).ammo==2,"sequence advances after actual second shot");
  var h=put(l,10,0,0,FarRocketOps.head,2,1);var head=new com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity(h,l.states.get(h));l.cells.put(h,head);
  FarRocketOps.tail=false;ok(!RackNativeFire.ready(l,h),"native rocket tail required");FarRocketOps.tail=true;head.cooldown=1;ok(!RackNativeFire.ready(l,h),"native head cooldown");head.cooldown=0;
  ok(RackNativeFire.fire(l,h,operator)&&head.total()==1,"head commanded dispatch without redstone");
  System.out.println("PASS "+checks+" fixed-rack receipt / loaded-only discovery / real group checks (explicit boundary doubles)");
 }
}'''

PRODUCTION=['bread/cannon/RackNativeFire.java','bread/cannon/RackNativeShot.java','crew/CrewShipBlocks.java',
            'crew/backend/CrewFixedRackBackend.java','crew/CrewWeaponGroup.java','crew/CrewWeaponMount.java']

def run(mutation=None):
    cp=CP_FILE.read_text(encoding='utf-8').strip()
    files={p:(ROOT/p).read_text(encoding='utf-8') for p in PRODUCTION}
    if mutation:
        path,old,new=mutation;assert old in files[path];files[path]=files[path].replace(old,new,1)
    with tempfile.TemporaryDirectory(prefix='crew-fixed-') as tmp:
        work=Path(tmp);sources=[]
        for name,body in S.items():
            package,simple=name.rsplit('.',1);p=work/(name.replace('.','/')+'.java');p.parent.mkdir(parents=True,exist_ok=True)
            p.write_text(f'package {package};\n{body}',encoding='utf-8');sources.append(str(p))
        for name,body in files.items():
            p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');sources.append(str(p))
        p=work/'FixedRackTest.java';p.write_text(TEST,encoding='utf-8');sources.append(str(p))
        result=subprocess.run(['javac','-encoding','UTF-8','-cp',cp,'-d',tmp,*sources],capture_output=True,text=True,encoding='utf-8');assert not result.returncode,result.stderr
        return subprocess.run(['java','-cp',tmp+os.pathsep+cp,B+'bread.cannon.FixedRackTest'],capture_output=True,text=True,encoding='utf-8')

def main():
    result=run();print(result.stdout,end='');assert not result.returncode,result.stderr
    mutants=[
        ('bread/cannon/RackNativeFire.java','shot.admitted>0 && rounds(level,pos)<before','true'),
        ('bread/cannon/RackNativeFire.java','shot.admitted>0 && rounds(level,pos)<before','shot.admitted>0'),
        ('bread/cannon/RackNativeFire.java','shot.admitted>0 && rounds(level,pos)<before','rounds(level,pos)<before'),
        ('bread/cannon/RackNativeFire.java','ACTIVE.remove();','{}'),
        ('crew/CrewShipBlocks.java','!state.hasBlockEntity() && filter.test(state)','filter.test(state)'),
    ]
    for m in mutants:
        result=run(m);assert result.returncode and 'AssertionError' in result.stderr,(m,result.stdout,result.stderr)
        print('KILLED',m[0],m[1])

if __name__=='__main__':main()
