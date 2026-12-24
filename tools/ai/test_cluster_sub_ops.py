"""Production cluster entry/queue + real world-point boundary, external APIs stubbed.

This executes Java, not Minecraft. The previous production scheduler must fail
the high-altitude no-contact regression; lifecycle and world coordinates remain covered.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'src/main/java'
PACKAGE = 'com/yourname/radaraddon/'
SOURCES = [PACKAGE+'munitions/ClusterSubOps.java', PACKAGE+'munitions/ClusterSubDetonation.java',
           PACKAGE+'munitions/ClusterSubPop.java', PACKAGE+'destruction/BlastWorldPoint.java',
           PACKAGE+'munition/ClusterBombletKinematics.java',  # NB-1 R14: bomblet constants shared with the bombsight / CCIP
           PACKAGE+'munition/ClusterHobFuze.java']  # CLU-1: height-of-burst fuze rule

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
 public class TestReceipts {public static final java.util.List<Vec3> blasts=new java.util.ArrayList<>(),fx=new java.util.ArrayList<>(),audio=new java.util.ArrayList<>(),ai=new java.util.ArrayList<>(),bomblets=new java.util.ArrayList<>();
 public static final java.util.List<Boolean> blocks=new java.util.ArrayList<>();
 public static boolean allowed=true;public static void clear(){blasts.clear();fx.clear();audio.clear();ai.clear();bomblets.clear();blocks.clear();allowed=true;}}''',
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
 public static void onBurst(LevelAccessor l,double x,double y,double z,float p,Entity e){TestReceipts.ai.add(new Vec3(x,y,z));}
 public static void onBomblet(LevelAccessor l,double x,double y,double z,float p){TestReceipts.bomblets.add(new Vec3(x,y,z));}}''',
 PACKAGE+'bread/procedures/BreadBoomSounds.java': '''package com.yourname.radaraddon.bread.procedures;
 import net.minecraft.world.level.LevelAccessor;import net.minecraft.world.phys.Vec3;import com.yourname.radaraddon.munitions.TestReceipts;
 public class BreadBoomSounds {public static void heavyBomb(LevelAccessor l,double x,double y,double z){TestReceipts.audio.add(new Vec3(x,y,z));}}''',

}
# CLU-1: the HOB fuze's ground read is a world boundary (heightmap); tickAirburst is not driven here.
STUBS[PACKAGE+'munitions/ClusterHobGround.java']='''package com.yourname.radaraddon.munitions;public final class ClusterHobGround{public static double groundY(net.minecraft.server.level.ServerLevel l,double x,double z){return Double.NaN;}}'''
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
STUBS['net/minecraft/util/RandomSource.java'] = STUBS['net/minecraft/util/RandomSource.java'].replace(
    'private int i,j;', 'private int i,j;public void reset(){i=j=0;}')


# Contact regression: run actual production scheduler/flight against controlled world/ship/fluid planes.
STUBS['net/minecraft/world/phys/Vec3.java']="""package net.minecraft.world.phys;public class Vec3 {
 public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;
 public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public double distanceToSqr(Vec3 v){return (x-v.x)*(x-v.x)+(y-v.y)*(y-v.y)+(z-v.z)*(z-v.z);}
 public double lengthSqr(){return distanceToSqr(ZERO);}public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
 public Vec3 normalize(){return scale(1/Math.sqrt(lengthSqr()));}}
"""
STUBS['net/minecraft/world/entity/Entity.java']=STUBS['net/minecraft/world/entity/Entity.java'].replace('public boolean alive=',
 'public net.minecraft.world.phys.Vec3 motion=net.minecraft.world.phys.Vec3.ZERO;public net.minecraft.world.phys.Vec3 getDeltaMovement(){return motion;} public boolean alive=')
STUBS['net/minecraft/server/level/ServerLevel.java']=STUBS['net/minecraft/server/level/ServerLevel.java'].replace('public long now=100;',
 'public double ground=0,deck=Double.NEGATIVE_INFINITY,water=Double.NEGATIVE_INFINITY;public int traces;public int getMinBuildHeight(){return -64;}public boolean hasChunkAt(BlockPos p){return loaded;}public void sendParticles(Object p,double x,double y,double z,int n,double a,double b,double c,double speed){traces++;}public long now=100;')
STUBS['net/minecraft/core/particles/ParticleTypes.java']='package net.minecraft.core.particles;public class ParticleTypes{public static final Object SMOKE=new Object();}'
STUBS[PACKAGE+'BreadMissileVsSafety.java']='package com.yourname.radaraddon;public class BreadMissileVsSafety{public static long launchShipId(net.minecraft.world.entity.Entity e){return 7;}}'
STUBS[PACKAGE+'munitions/ClusterCarrier.java']=('package com.yourname.radaraddon.munitions;public final class ClusterCarrier{public static boolean NEAR;'
 'public static boolean near(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 at,float p){return NEAR&&e!=null;}}')
STUBS['net/minecraft/world/phys/HitResult.java']='package net.minecraft.world.phys;public class HitResult{public enum Type{MISS,BLOCK}}'
STUBS['net/minecraft/world/phys/BlockHitResult.java']='package net.minecraft.world.phys;public record BlockHitResult(Vec3 p){public HitResult.Type getType(){return HitResult.Type.BLOCK;}public Vec3 getLocation(){return p;}}'
STUBS[PACKAGE+'vs2/WorldShipRayHit.java']='package com.yourname.radaraddon.vs2;public record WorldShipRayHit(net.minecraft.world.phys.Vec3 location,boolean miss){}'
STUBS[PACKAGE+'vs2/WorldShipRayClip.java']="""package com.yourname.radaraddon.vs2;
 import net.minecraft.world.phys.*;import net.minecraft.server.level.ServerLevel;
 public class WorldShipRayClip{
 static Vec3 cross(Vec3 a,Vec3 b,double y){if(!Double.isFinite(y)||a.y<y||b.y>y)return null;double t=(a.y-y)/(a.y-b.y);return new Vec3(a.x+(b.x-a.x)*t,y,a.z+(b.z-a.z)*t);}
 public static WorldShipRayHit clip(ServerLevel l,Vec3 a,Vec3 b,long skip){Vec3 p=cross(a,b,Math.max(l.ground,l.deck));return new WorldShipRayHit(p==null?b:p,p==null);}
 public static BlockHitResult clipFluid(ServerLevel l,Vec3 a,Vec3 b){Vec3 p=cross(a,b,l.water);return p==null?null:new BlockHitResult(p);}}
"""
STUBS[PACKAGE+'vs2/WorldShipRayCheck.java']='package com.yourname.radaraddon.vs2;public record WorldShipRayCheck(WorldShipRayHit hit,boolean complete){}'
STUBS[PACKAGE+'pbk/PbkTrace.java']='package com.yourname.radaraddon.pbk;import com.yourname.radaraddon.vs2.*;import net.minecraft.world.phys.Vec3;import net.minecraft.server.level.ServerLevel;public class PbkTrace{public static boolean complete=true;public static WorldShipRayCheck contact(ServerLevel l,Vec3 a,Vec3 b,long skip){return new WorldShipRayCheck(WorldShipRayClip.clip(l,a,b,skip),complete);}}'
STUBS['net/minecraft/world/level/ChunkPos.java']='package net.minecraft.world.level; public record ChunkPos(int x,int z) {}'
STUBS[PACKAGE+'munition/terrain/LeasePurpose.java']='package com.yourname.radaraddon.munition.terrain; public enum LeasePurpose { COLLISION }'
STUBS[PACKAGE+'munition/terrain/AmmoChunkLeases.java']="""package com.yourname.radaraddon.munition.terrain;
import java.util.*;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.ChunkPos;
public class AmmoChunkLeases {
 public static final Set<UUID> owners=new HashSet<>();public static int tries;
 public static boolean request(ServerLevel l,UUID id,ChunkPos p,LeasePurpose purpose){tries++;owners.add(id);return true;}
 public static void release(ServerLevel l,UUID id){owners.remove(id);}
}
"""
STUBS['ClusterEntryTest.java']="""
import com.yourname.radaraddon.munitions.*;import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;import net.minecraftforge.event.TickEvent;import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
public class ClusterEntryTest {
 static int checks;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static void reset(){ClusterSubOps.stop(new ServerStoppedEvent());TestReceipts.clear();VsPhysics.transform=true;}
 static void tick(MinecraftServer s,ServerLevel l,long t){l.now=t;ClusterSubOps.tick(new TickEvent.ServerTickEvent(s,TickEvent.Phase.END));}
 static void fly(MinecraftServer s,ServerLevel l,int n){for(int j=0;j<n;j++)tick(s,l,l.now+1);}
 public static void main(String[]args){
  reset();var s=new MinecraftServer();var l=new ServerLevel(s,"world");
  ClusterSubOps.scatter(l,100,1000,-40,6);s.drain();fly(s,l,60);
  check(TestReceipts.blasts.isEmpty(),"no airborne explosions at high altitude after old delay/fuse");
  fly(s,l,400);check(TestReceipts.blasts.size()==6,"all children eventually hit ground");
  check(TestReceipts.bomblets.size()==6&&TestReceipts.ai.isEmpty(),"CBU-AT: every child contact is a bomblet hit (AiCombatMass.onBomblet), none an ordinary burst");
  for(Vec3 p:TestReceipts.blasts)check(p.y==0,"contact point on terrain");
  check(l.traces>0,"falling children visible");fly(s,l,50);check(TestReceipts.blasts.size()==6,"contact once only");
  for(int kg:new int[]{250,500,1000}){
   reset();l.now=100;var e=new com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity(l,kg);
   ClusterSubOps.openCanister(l,100,300,-40,e);check(!e.alive&&TestReceipts.blasts.size()==1,"parent opens once");
   fly(s,l,20);check(TestReceipts.blasts.size()==1,"parent airburst separate from child contact");
   fly(s,l,200);check(TestReceipts.blasts.size()==1+kg*16/500,"tier contact count");
   ClusterSubOps.openCanister(l,100,300,-40,e);fly(s,l,200);check(TestReceipts.blasts.size()==1+kg*16/500,"no duplicate parent");
  }
  // CL-OWN: opened next to the ship that dropped it: no HE opening blast, no AI-bar debit; the bomblets still fall and burst
  reset();l.now=100;com.yourname.radaraddon.munitions.ClusterCarrier.NEAR=true;var own=new com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity(l,500);
  for(int k=0;k<29;k++)ClusterSubOps.tickAirburst(l,100,300,-40,own);
  check(own.alive&&TestReceipts.fx.isEmpty(),"CL-OWN: the timer still holds the canister for 29 ticks");
  ClusterSubOps.tickAirburst(l,100,300,-40,own);
  check(!own.alive&&TestReceipts.blasts.isEmpty()&&TestReceipts.ai.isEmpty(),"CL-OWN: opened in flight next to its carrier: no HE opening blast, no AI-bar debit");
  check(!TestReceipts.fx.isEmpty(),"CL-OWN: the opening still flashes / sounds");
  fly(s,l,200);check(TestReceipts.blasts.size()==16&&TestReceipts.bomblets.size()==16,"CL-OWN: all 16 bomblets of a 500 kg canister still burst on contact");
  // a canister that touched its own hull keeps the old path (the own-ship guards decline that blast; nothing scattered there)
  reset();l.now=100;var touch=new com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity(l,500);
  ClusterSubOps.openCanister(l,100,300,-40,touch);
  check(TestReceipts.blasts.size()==1&&TestReceipts.ai.size()==1,"CL-OWN: a contact opening is not the dispenser rule (old blast path)");
  com.yourname.radaraddon.munitions.ClusterCarrier.NEAR=false;
  reset();l.now=100;var away=new com.yourname.radaraddon.munitions.kg.KgClusterBombtansheEntity(l,500);
  for(int k=0;k<30;k++)ClusterSubOps.tickAirburst(l,100,300,-40,away);
  check(!away.alive&&TestReceipts.blasts.size()==1&&TestReceipts.ai.size()==1,"CL-OWN: opened in flight away from its carrier: the HE opening blast as before");
  reset();l.deck=80;ClusterSubOps.scatter(l,0,100,0,6);fly(s,l,100);
  check(TestReceipts.blasts.size()==6,"thin ship deck swept");for(Vec3 p:TestReceipts.blasts)check(p.y==80,"ship surface contact not ground");l.deck=Double.NEGATIVE_INFINITY;
  reset();l.water=63;ClusterSubOps.scatter(l,0,100,0,6);fly(s,l,100);
  check(TestReceipts.blasts.size()==6,"water contact");for(Vec3 p:TestReceipts.blasts)check(p.y==63,"nearest water before seabed");l.water=Double.NEGATIVE_INFINITY;
  reset();com.yourname.radaraddon.pbk.PbkTrace.complete=false;ClusterSubOps.scatter(l,0,10,0,6);fly(s,l,50);check(TestReceipts.blasts.isEmpty(),"missing ship geometry waits instead of passing through");com.yourname.radaraddon.pbk.PbkTrace.complete=true;fly(s,l,60);check(TestReceipts.blasts.size()==6,"resume on geometry ready");
  reset();l.ground=Double.NEGATIVE_INFINITY;ClusterSubOps.scatter(l,0,100000,0,6);fly(s,l,1300);
  check(TestReceipts.blasts.isEmpty(),"cleanup is not an airburst");l.ground=99999;fly(s,l,100);check(TestReceipts.blasts.isEmpty(),"expired children removed");l.ground=0;
  reset();l.loaded=false;ClusterSubOps.scatter(l,0,10,0,6);fly(s,l,50);check(TestReceipts.blasts.isEmpty(),"unloaded column not hit");l.loaded=true;fly(s,l,60);check(TestReceipts.blasts.size()==6,"resume when terrain available");
  reset();l.loaded=false;AmmoChunkLeases.tries=0;
  ClusterSubOps.scatter(l,0,10,0,6);fly(s,l,1300);
  check(TestReceipts.blasts.isEmpty(),"waiting beyond flight age never invents a contact");
  check(AmmoChunkLeases.owners.size()==6,"each pending child owns its short lease");
  check(AmmoChunkLeases.tries>6&&AmmoChunkLeases.tries<720,"cold terrain retries are throttled");
  l.loaded=true;fly(s,l,80);
  check(TestReceipts.blasts.size()==6&&TestReceipts.bomblets.size()==6,"cold children resume only once each");
  check(AmmoChunkLeases.owners.isEmpty(),"every finished child releases its own lease");
  reset();var e=new Entity(l);e.n.putBoolean("noGrief",true);e.motion=new Vec3(1,-1,0);ClusterSubOps.openCanister(l,28000000,40,28000000,e);e.n.putBoolean("noGrief",false);
  check(TestReceipts.blasts.get(0).x==100&&TestReceipts.blasts.get(0).y==80,"shipyard converted before offsets");fly(s,l,150);
  check(TestReceipts.blasts.size()==17,"world-space children survive parent discard");for(boolean b:TestReceipts.blocks)check(!b,"captured no-grief preserved");
  check(TestReceipts.blasts.stream().skip(1).allMatch(p->p.x>110&&p.y==0),"inherit parent velocity");
  reset();TestReceipts.allowed=false;ClusterSubOps.openCanister(l,0,80,0,new Entity(l));fly(s,l,100);check(TestReceipts.fx.isEmpty(),"cancelled parent no effects");
  reset();VsPhysics.transform=false;ClusterSubOps.scatter(l,28000000,40,28000000);ClusterSubOps.scatter(l,Double.NaN,100,0);fly(s,l,100);check(TestReceipts.blasts.isEmpty(),"missing transform/nonfinite rejected");
  reset();ClusterSubOps.scatter(l,0,80,0);ClusterSubOps.unload(new LevelEvent.Unload(l));fly(s,l,100);check(TestReceipts.blasts.isEmpty(),"unload clears children");
  reset();ClusterSubOps.scatter(l,0,80,0);new ServerLevel(s,"world");fly(s,l,100);check(TestReceipts.blasts.isEmpty(),"world replacement clears children");s.levels.put(l.dim,l);
  reset();ClusterSubOps.scatter(l,0,80,0);ClusterSubOps.stop(new ServerStoppedEvent());fly(s,l,100);check(TestReceipts.blasts.isEmpty(),"stop clears children");
  reset();ClusterSubOps.scatter(l,0,80,0,100);fly(s,l,100);check(TestReceipts.blasts.size()==40,"count bounded");
  // CLU-1: a canister opened by its height-of-burst fuze ("cl_hob" set by the bombsight) throws its bomblets outward along their
  // pattern offset (this stub's random draw puts every bomblet at +x, -z); the timer canister (no key, old saves) does not.
  reset();var tm=new Entity(l);tm.motion=new Vec3(1,-1,0);ClusterSubOps.openCanister(l,0,200,0,tm);fly(s,l,400);
  Vec3 timerHit=TestReceipts.blasts.get(1);
  reset();var hb=new Entity(l);hb.motion=new Vec3(1,-1,0);hb.n.putInt("cl_hob",200);ClusterSubOps.openCanister(l,0,200,0,hb);fly(s,l,400);
  Vec3 hobHit=TestReceipts.blasts.get(1);
  check(hobHit.x-timerHit.x>5&&timerHit.z-hobHit.z>5,"HOB opening throws bomblets outward ("+(hobHit.x-timerHit.x)+")");
  check(TestReceipts.blasts.size()==17,"HOB opening keeps the bomblet count");
  System.out.println("PASS "+checks+" production cluster flight/contact assertions");
 }}
"""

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
    old=subprocess.run(['git','show','c1a658624:src/main/java/'+PACKAGE+'munitions/ClusterSubOps.java'],
                       cwd=ROOT,capture_output=True,text=True,encoding='utf-8',check=True).stdout
    result=run(old)
    assert result.returncode!=0 and 'no airborne explosions' in result.stderr,result.stdout+result.stderr
    print('CONFIRMED old production code explodes at high altitude')
