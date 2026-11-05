"""Production cluster entry/queue + real world-point boundary, external APIs stubbed.

This executes Java, not Minecraft. Old code must fail both claim-edge coordinates
and the TickTask pseudo-delay counterexamples.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
PACKAGE = 'com/yourname/radaraddon/'
SOURCES = [PACKAGE+'munitions/ClusterSubOps.java', PACKAGE+'munitions/ClusterSubDetonation.java',
           PACKAGE+'munitions/ClusterSubPop.java', PACKAGE+'destruction/BlastWorldPoint.java']

STUBS = {
 'javax/annotation/Nullable.java': 'package javax.annotation; public @interface Nullable {}',
 'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
 public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }''',
 'net/minecraft/core/BlockPos.java': '''package net.minecraft.core; import net.minecraft.world.phys.Vec3;
 public record BlockPos(int x,int y,int z) {public static BlockPos containing(Vec3 v){return containing(v.x,v.y,v.z);}
 public static BlockPos containing(double x,double y,double z){return new BlockPos((int)Math.floor(x),(int)Math.floor(y),(int)Math.floor(z));}}''',
 'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt; import java.util.HashMap;
 public class CompoundTag {private final HashMap<String,Object> v=new HashMap<>();
 public boolean getBoolean(String s){return Boolean.TRUE.equals(v.get(s));} public void putBoolean(String s,boolean b){v.put(s,b);}
 public int getInt(String s){return v.get(s) instanceof Integer i?i:0;} public void putInt(String s,int n){v.put(s,n);}}''',
 'net/minecraft/world/level/LevelAccessor.java': 'package net.minecraft.world.level; public interface LevelAccessor {boolean isClientSide();}',
 'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
 public class Level implements LevelAccessor {public boolean isClientSide;public boolean isClientSide(){return isClientSide;}}''',
 'net/minecraft/server/TickTask.java': '''package net.minecraft.server;
 public record TickTask(int tick,Runnable action) implements Runnable {public void run(){action.run();}}''',
 'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server; import net.minecraft.server.level.ServerLevel;
 public class MinecraftServer {public final java.util.Map<String,ServerLevel> levels=new java.util.HashMap<>();
 public final java.util.List<TickTask> tasks=new java.util.ArrayList<>(); public boolean sameThread=true;public int tells;
 public int getTickCount(){return 100;} public boolean isSameThread(){return sameThread;}
 public ServerLevel getLevel(String key){return levels.get(key);} public void tell(TickTask t){tasks.add(t);tells++;}
 public void drain(){var copy=new java.util.ArrayList<>(tasks);tasks.clear();for(var t:copy)t.run();}}''',
 'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
 import net.minecraft.server.MinecraftServer;import net.minecraft.core.BlockPos;import net.minecraft.util.RandomSource;
 public class ServerLevel extends net.minecraft.world.level.Level {public final MinecraftServer server;public final String dim;
 public long now=100;public boolean live=true,loaded=true;public final RandomSource random=new RandomSource();public int loadedReads;
 public ServerLevel(MinecraftServer s,String d){server=s;dim=d;s.levels.put(d,this);}public MinecraftServer getServer(){return server;}
 public String dimension(){return dim;}public long getGameTime(){return now;}public RandomSource getRandom(){return random;}
 public boolean isLoaded(BlockPos p){loadedReads++;return loaded&&Math.abs(p.x())<10000&&Math.abs(p.z())<10000;}}''',
 'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;import net.minecraft.nbt.CompoundTag;
 import net.minecraft.world.level.Level;public class Entity {public final Level level;public final CompoundTag n=new CompoundTag();
 public boolean alive=true,foreign,fuse; public Entity(Level l){level=l;}public Level level(){return level;}
 public CompoundTag getPersistentData(){return n;}public boolean isAlive(){return alive;}public void discard(){alive=false;}}''',
 'net/minecraft/util/Mth.java': '''package net.minecraft.util;public class Mth {
 public static int clamp(int x,int a,int b){return Math.max(a,Math.min(b,x));}
 public static float clamp(float x,float a,float b){return Math.max(a,Math.min(b,x));}}''',
 'net/minecraft/util/RandomSource.java': '''package net.minecraft.util;public class RandomSource {
 private int i,j;public double nextDouble(){return switch(i++%3){case 0->.99;case 1->.5;default->.01;};}
 public int nextInt(int b){return (j++)%b;}}''',
 'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;import net.minecraft.server.MinecraftServer;
 public class TickEvent {public enum Phase {START,END} public static class ServerTickEvent {
 public final Phase phase;private final MinecraftServer server;public ServerTickEvent(MinecraftServer s,Phase p){server=s;phase=p;}
 public MinecraftServer getServer(){return server;}}}''',
 'net/minecraftforge/event/level/LevelEvent.java': '''package net.minecraftforge.event.level;import net.minecraft.world.level.Level;
 public class LevelEvent {public static class Unload {private final Level level;public Unload(Level l){level=l;}public Level getLevel(){return level;}}}''',
 'net/minecraftforge/event/server/ServerStoppedEvent.java': 'package net.minecraftforge.event.server;public class ServerStoppedEvent {}',
 'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api;public @interface SubscribeEvent {}',
 'net/minecraftforge/fml/common/Mod.java': '''package net.minecraftforge.fml.common; public @interface Mod {
 public @interface EventBusSubscriber {String modid();Bus bus();public enum Bus {FORGE}}}''',
 PACKAGE+'RadarAddonLog.java': 'package com.yourname.radaraddon;public class RadarAddonLog {public static void warn(String s){}}',
 PACKAGE+'BombDropSafe.java': '''package com.yourname.radaraddon;import net.minecraft.world.entity.Entity;
 public class BombDropSafe {public static boolean blockDetonation(Entity e){return e.fuse;}}''',
 PACKAGE+'vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;
 public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(ServerLevel l){return l.live;}}''',
 PACKAGE+'vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;import net.minecraft.world.level.Level;
 import net.minecraft.world.phys.Vec3;import net.minecraft.core.BlockPos;
 public class VsPhysics {public static boolean transform=true;private static final Object SHIP=new Object();
 public static Object shipAt(Level l,BlockPos p){return p.x()>=28000000&&p.x()<28000016&&p.z()>=28000000&&p.z()<28000016?SHIP:null;}
 public static long shipId(Object s){return 7;} public static Vec3 pointToWorld(Object s,Vec3 p,boolean render){
 if(!transform)return null;return new Vec3(100-(p.z-28000000),80+(p.y-40),-40+(p.x-28000000));}
 public static net.minecraft.world.phys.AABB localBounds(Object s){return null;}}''',
 'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;public class AABB {public AABB inflate(double r){return this;} public boolean contains(Vec3 p){return false;}}''',
 # WP-1: BlastWorldPoint only converts points in the ship's shipyard (box, else the claim band) and logs a kept one.
 PACKAGE+'vs2/ShipyardBand.java': '''package com.yourname.radaraddon.vs2;public final class ShipyardBand {public static boolean maybeShipyardBlock(int x,int z){return Math.abs(x)>1000000||Math.abs(z)>1000000;}}''',
 PACKAGE+'destruction/TerminalDiag.java': '''package com.yourname.radaraddon.destruction;public final class TerminalDiag {public static void note(String k,String t){}}''',
 PACKAGE+'munitions/WeaponFxGate.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.entity.Entity;
 public class WeaponFxGate {public static boolean skipForeign(Entity e){return e!=null&&e.foreign;}}''',
 PACKAGE+'munitions/TestReceipts.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.phys.Vec3;
 public class TestReceipts {public static final java.util.List<Vec3> blasts=new java.util.ArrayList<>(),fx=new java.util.ArrayList<>(),audio=new java.util.ArrayList<>(),ai=new java.util.ArrayList<>();
 public static final java.util.List<Boolean> blocks=new java.util.ArrayList<>();
 public static boolean allowed=true;public static void clear(){blasts.clear();fx.clear();audio.clear();ai.clear();blocks.clear();allowed=true;}}''',
 PACKAGE+'radionet/MiluStrikeOps.java': '''package com.yourname.radaraddon.radionet;import net.minecraft.world.entity.Entity;
 public class MiluStrikeOps {public static boolean mayBreak(Entity e){return e==null||!e.getPersistentData().getBoolean("noGrief");}}''',
 PACKAGE+'destruction/WeaponDestruction.java': '''package com.yourname.radaraddon.destruction;
 import com.yourname.radaraddon.munitions.TestReceipts;import net.minecraft.world.level.LevelAccessor;import net.minecraft.world.level.Level;
 import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;public class WeaponDestruction {
 public static boolean withEntityDamage(LevelAccessor l,Entity e,double x,double y,double z,float p){
 return withEntityDamage(l,e,x,y,z,p,true);}
 public static boolean withEntityDamage(LevelAccessor l,Entity e,double x,double y,double z,float p,boolean blocksAllowed){
 if(!TestReceipts.allowed)return false;Vec3 v=BlastWorldPoint.worldOrNull((Level)l,new Vec3(x,y,z));
 if(v==null)return false;TestReceipts.blasts.add(v);TestReceipts.blocks.add(blocksAllowed);return true;}}''',
 PACKAGE+'munitions/TaovHeBlast.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.entity.Entity;
 import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;public class TaovHeBlast {
 public static final float LITTLE_BOMB_POWER=4,MAX_SHELL_POWER=40,CLUSTER_POWER=12;public static float bombHe(Entity e){return 12;}
 public static void splashNearbyShips(ServerLevel l,Entity e,Vec3 v,float p,Object direction){}
 public static void craterForHe(ServerLevel l,double x,double y,double z,float p){}}''',
 PACKAGE+'munitions/WeaponSpectacle.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.level.LevelAccessor;
 import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;public class WeaponSpectacle {
 public static final byte SMALL=1;public static void from(LevelAccessor l,double x,double y,double z,Entity e){TestReceipts.fx.add(new Vec3(x,y,z));}
 public static void broadcast(LevelAccessor l,double x,double y,double z,byte kind,float p){TestReceipts.fx.add(new Vec3(x,y,z));}}''',
 PACKAGE+'munitions/AiCombatMass.java': '''package com.yourname.radaraddon.munitions;import net.minecraft.world.level.LevelAccessor;
 import net.minecraft.world.entity.Entity;import net.minecraft.world.phys.Vec3;public class AiCombatMass {
 public static void onBurst(LevelAccessor l,double x,double y,double z,float p,Entity e){TestReceipts.ai.add(new Vec3(x,y,z));}}''',
 PACKAGE+'bread/procedures/BreadBoomSounds.java': '''package com.yourname.radaraddon.bread.procedures;
 import net.minecraft.world.level.LevelAccessor;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.munitions.TestReceipts;
 public class BreadBoomSounds {public static void heavyBomb(LevelAccessor l,double x,double y,double z){TestReceipts.audio.add(new Vec3(x,y,z));}}''',
 'ClusterEntryTest.java': '''
 import com.yourname.radaraddon.munitions.*;import com.yourname.radaraddon.vs2.VsPhysics;
 import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
 import net.minecraft.world.phys.Vec3;import net.minecraftforge.event.TickEvent;import net.minecraftforge.event.level.LevelEvent;
 import net.minecraftforge.event.server.ServerStoppedEvent;
 public class ClusterEntryTest {
 static int checks;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static void hook(String n,Class<?> type,Object value)throws Exception {
  try{ClusterSubOps.class.getMethod(n,type).invoke(null,value);}catch(NoSuchMethodException old){}
 }
 static void reset()throws Exception{hook("stop",ServerStoppedEvent.class,new ServerStoppedEvent());TestReceipts.clear();VsPhysics.transform=true;}
 static void tick(MinecraftServer s,ServerLevel l,long t,TickEvent.Phase phase)throws Exception {
  l.now=t;s.drain();hook("tick",TickEvent.ServerTickEvent.class,new TickEvent.ServerTickEvent(s,phase));
 }
 static boolean near(Vec3 v){return near(v,6.01);}
 // ART-INT-1 (user 11-04): the bread cluster canister scatters 16 over a sqrt(16/6)-wider square; explicit counts keep 12.
 static boolean wide(Vec3 v){return near(v,12*Math.sqrt(16/6.0)/2+.01);}
 static boolean near(Vec3 v,double h){return Math.abs(v.x-100)<=h&&Math.abs(v.z+40)<=h&&v.y>=80&&v.y<=81.4;}
 public static void main(String[] args)throws Exception{
  reset();var s=new MinecraftServer();var l=new ServerLevel(s,"overworld");
  if(args.length>0&&args[0].equals("old_coords")){
   ClusterSubOps.openCanister(l,28000000,40,28000000,new Entity(l));
   check(!TestReceipts.fx.isEmpty()&&near(TestReceipts.fx.get(0)),"shipyard center must convert before FX/children");return;
  }
  ClusterSubOps.scatter(l,100,80,-40,6);s.drain();
  check(TestReceipts.blasts.isEmpty(),"future cluster children must not run when server tasks drain");
  if(args.length>0)return;
  check(s.tells==0,"uses true game-time queue, not TickTask metadata");
  tick(s,l,106,TickEvent.Phase.END);check(TestReceipts.blasts.isEmpty(),"nothing before first due tick");
  tick(s,l,107,TickEvent.Phase.START);check(TestReceipts.blasts.isEmpty(),"START does not process");
  tick(s,l,107,TickEvent.Phase.END);check(TestReceipts.blasts.size()==1,"first child at seven ticks");
  tick(s,l,107,TickEvent.Phase.END);check(TestReceipts.blasts.size()==1,"same tick cannot duplicate");
  tick(s,l,111,TickEvent.Phase.END);check(TestReceipts.blasts.size()==5,"later children ordered by due time");
  tick(s,l,112,TickEvent.Phase.END);check(TestReceipts.blasts.size()==6,"all six delivered");
  reset();l.now=100;l.random.reset();Entity bomb=new Entity(l);
  ClusterSubOps.openCanister(l,28000000,40,28000000,bomb);
  check(TestReceipts.blasts.size()==1&&near(TestReceipts.blasts.get(0)),"main entry world coordinates");
  check(near(TestReceipts.fx.get(0))&&near(TestReceipts.audio.get(0))&&near(TestReceipts.ai.get(0)),"FX/sound/AI use same world center");
  check(!bomb.alive,"parent discarded after opening");
  tick(s,l,120,TickEvent.Phase.END);
  check(TestReceipts.blasts.size()==17,"claim-edge strike retains all sixteen children");
  for(Vec3 v:TestReceipts.blasts)check(wide(v),"children offset in world space after rotated ship conversion");
  check(TestReceipts.blasts.stream().skip(1).anyMatch(v->!near(v)),"default canister pattern is wider than the old 12 blocks");
  ClusterSubOps.openCanister(l,28000000,40,28000000,bomb);tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.size()==17,"duplicate parent cannot scatter twice");
  reset();l.now=100;TestReceipts.allowed=false;
  ClusterSubOps.openCanister(l,100,80,-40,new Entity(l));tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty()&&TestReceipts.fx.isEmpty(),"cancelled parent has no children or effects");
  reset();l.now=100;VsPhysics.transform=false;
  ClusterSubOps.openCanister(l,28000000,40,28000000,new Entity(l));ClusterSubOps.scatter(l,28000000,40,28000000);
  tick(s,l,150,TickEvent.Phase.END);check(TestReceipts.blasts.isEmpty(),"missing ship transform never guesses");
  reset();l.now=100;ClusterSubOps.scatter(l,Double.NaN,80,-40);tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty(),"nonfinite center rejected");
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40);l.loaded=false;tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty(),"unloaded world chunk skipped without loading");l.loaded=true;
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40);hook("unload",LevelEvent.Unload.class,new LevelEvent.Unload(l));tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty(),"dimension unload releases tasks");
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40);ServerLevel replaced=new ServerLevel(s,"overworld");tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty(),"same dimension key cannot run old ServerLevel tasks");s.levels.put(l.dim,l);
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40);hook("stop",ServerStoppedEvent.class,new ServerStoppedEvent());tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.isEmpty(),"stop releases old world");
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40,100);tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.size()==40,"per-canister count capped at forty");
  reset();l.now=100;Entity harmless=new Entity(l);harmless.getPersistentData().putBoolean("noGrief",true);
  ClusterSubOps.openCanister(l,100,80,-40,harmless);
  check(!harmless.alive&&TestReceipts.blasts.size()==1&&!TestReceipts.blocks.get(0),"no-grief parent still detonates without block permission");
  harmless.getPersistentData().putBoolean("noGrief",false);tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blasts.size()==17&&TestReceipts.fx.size()==17,"parent discard/no-grief does not cancel child living damage or FX");
  for(boolean permission:TestReceipts.blocks)check(!permission,"all child entries retain captured parent veto after discard");
  reset();l.now=100;ClusterSubOps.scatter(l,100,80,-40,1);tick(s,l,150,TickEvent.Phase.END);
  check(TestReceipts.blocks.size()==1&&TestReceipts.blocks.get(0),"legacy source-less scatter retains normal block permission");
  System.out.println("PASS "+checks+" cluster entry/scheduling assertions");
 }}'''
}
# New special classes reuse this production queue. The world/registry boundary remains stubbed.
STUBS.update({
 PACKAGE+'munitions/kg/KgBombType.java':'''package com.yourname.radaraddon.munitions.kg;public class KgBombType{public int massClassKg;public KgBombType(int kg){massClassKg=kg;}public boolean cluster(){return true;}}''',
 PACKAGE+'munitions/kg/KgClusterBombtansheEntity.java':'''package com.yourname.radaraddon.munitions.kg;public class KgClusterBombtansheEntity extends net.minecraft.world.entity.Entity {KgBombType type;public KgClusterBombtansheEntity(net.minecraft.world.level.Level l,int kg){super(l);type=new KgBombType(kg);}public KgBombType kind(){return type;}}''',
 PACKAGE+'munitions/kg/KgLoadedRackBlock.java':'''package com.yourname.radaraddon.munitions.kg;public class KgLoadedRackBlock{public KgBombType type=new KgBombType(500);}''',
 PACKAGE+'munitions/kg/KgBayBlock.java':'''package com.yourname.radaraddon.munitions.kg;public class KgBayBlock{public static Object BOMB_TYPE=new Object();}''',
 'net/minecraft/world/level/block/state/BlockState.java':'''package net.minecraft.world.level.block.state;public class BlockState{public Object getBlock(){return null;}public com.yourname.radaraddon.munitions.kg.KgBombType getValue(Object key){return null;}}''',
})
STUBS['net/minecraft/world/level/Level.java']=STUBS['net/minecraft/world/level/Level.java'].replace('public boolean isClientSide;', 'public boolean hasChunkAt(net.minecraft.core.BlockPos p){return true;}public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return new net.minecraft.world.level.block.state.BlockState();}public boolean isClientSide;')
STUBS[PACKAGE+'vs2/VS2ReflectionHelper.java']=STUBS[PACKAGE+'vs2/VS2ReflectionHelper.java'].replace('isLiveMinecraftLevel(ServerLevel l){return l.live;}', 'isLiveMinecraftLevel(net.minecraft.world.level.Level l){return !(l instanceof ServerLevel s)||s.live;}')
STUBS['ClusterEntryTest.java']=STUBS['ClusterEntryTest.java'].replace('  System.out.println(', '''  for(int kg:new int[]{250,500,1000}){
    reset();l.now=100;var tierBomb=new com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity(l,kg);
    ClusterSubOps.openCanister(l,100,80,-40,tierBomb);check(TestReceipts.blasts.size()==1&&!tierBomb.alive,"special parent detonates once");
    tick(s,l,150,TickEvent.Phase.END);check(TestReceipts.blasts.size()==1+kg*16/500,"tier children count "+kg);
    ClusterSubOps.openCanister(l,100,80,-40,tierBomb);tick(s,l,200,TickEvent.Phase.END);check(TestReceipts.blasts.size()==1+kg*16/500,"no duplicate children");
  }
  System.out.println(''')

STUBS['net/minecraft/util/RandomSource.java'] = STUBS['net/minecraft/util/RandomSource.java'].replace(
    'private int i,j;', 'private int i,j;public void reset(){i=j=0;}')


def run(legacy=None, mode=None):
    with tempfile.TemporaryDirectory(prefix='cluster-entry-') as folder:
        root = Path(folder)
        files = dict(STUBS)
        for name in SOURCES:
            files[name] = (JAVA / name).read_text(encoding='utf-8')
        if legacy is not None:
            files[PACKAGE+'munitions/ClusterSubOps.java'] = legacy
        paths=[]
        for name,source in files.items():
            path=root/name;path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text(source,encoding='utf-8');paths.append(str(path))
        built=subprocess.run([shutil.which('javac'),'-J-Duser.language=en','-encoding','UTF-8','-d',folder,*paths],capture_output=True,text=True,encoding='utf-8')
        assert built.returncode==0,built.stderr
        return subprocess.run([shutil.which('java'),'-cp',folder,'ClusterEntryTest',*([mode] if mode else [])],
                              capture_output=True,text=True,encoding='utf-8',timeout=30)


if __name__ == '__main__':
    result=run();assert result.returncode==0,result.stdout+result.stderr
    print(result.stdout,end='')
    old=subprocess.run(['git','show','4722ce01:src/main/java/'+PACKAGE+'munitions/ClusterSubOps.java'],
                       cwd=ROOT,capture_output=True,text=True,encoding='utf-8',check=True).stdout
    for mode,expected in [('old_delay','future cluster children must not run'),('old_coords','shipyard center must convert')]:
        result=run(old,mode)
        assert result.returncode!=0 and expected in result.stderr,result.stdout+result.stderr
        print('Old-code counterexample CONFIRMED: '+mode)
