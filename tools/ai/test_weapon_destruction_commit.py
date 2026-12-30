"""Execute production WeaponDestructionService sample/commit (not an extracted copy).

Minecraft, Forge, VS, and CBC are controlled fixtures. The CBC fixture re-reads
the raw material toughness and breaks at floor(total / rawT) >= 10, matching the
installed CBC 5.8.3 PartialBlockDamageManager bytecode. This is not game acceptance.
"""
from pathlib import Path
import subprocess
import tempfile
from test_weapon_destruction import STUBS as BASE, ROOT, tool

PKG = Path('com/yourname/radaraddon/destruction')
ACTUAL = ['WeaponDestructionService', 'DestructionJob', 'DestructionCell', 'DestructionCellIndex', 'AirframeLoss', 'CbcDamageUnloaded',
          'DamageCellRef', 'DestructionDomain', 'DestructionRequest', 'DestructionMath',
          'DestructionSchedule', 'DestructionTrace', 'DestructionDrops', 'DestructionExplosion',
          'DestructionRayHit', 'WarheadDestructionProfile', 'BackfaceMath', 'TaggedBlastTrace', 'DestructionHoldIndex', 'DestructionFrameIndex']

STUBS = dict(BASE)
pos_path='net/minecraft/core/BlockPos.java'
STUBS[pos_path]=STUBS[pos_path].replace('public record BlockPos(int x,int y,int z){','''public class BlockPos {
 protected int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public static class MutableBlockPos extends BlockPos {
  public MutableBlockPos(){super(0,0,0);}
  public void set(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 }
 @Override public int hashCode(){return Long.hashCode(asLong());}
 @Override public boolean equals(Object obj){return obj instanceof BlockPos p && p.asLong()==asLong();}
''')
STUBS.update({
'com/yourname/radaraddon/destruction/TerminalDiag.java':'package com.yourname.radaraddon.destruction; class TerminalDiag {static void note(String key,String text){}}',
'com/yourname/radaraddon/destruction/DiagThrottle.java':'package com.yourname.radaraddon.destruction; class DiagThrottle {static long allow(String key){return 0;}}',
'com/yourname/radaraddon/limb/damage/LimbArmor.java':'package com.yourname.radaraddon.limb.damage; public class LimbArmor {public static void heat(Object... args){}}',
'com/yourname/radaraddon/observer/ReplayCombatHooks.java':'package com.yourname.radaraddon.observer; public class ReplayCombatHooks {public static void blocks(Object... args){}}',
})
STUBS.pop(str(PKG / 'WeaponDestructionService.java').replace('\\', '/'))
STUBS.update({
'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public record ResourceLocation(String value){public String toString(){return value;}public String getPath(){return value;}}''',
'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries;
public class ForgeRegistries {public static final ForgeRegistries ENTITY_TYPES=new ForgeRegistries();
public net.minecraft.resources.ResourceLocation getKey(Object t){return null;}}''',
'com/yourname/radaraddon/testflight/craft/CraftSessions.java': '''package com.yourname.radaraddon.testflight.craft;
public class CraftSessions {public static boolean missileSource(String s){return false;}
public static int breaks,hits,lost;
public static boolean tracked;
public static void lostHull(Object... args){lost++;}
public static boolean tracksDamage(Object l,long id){return tracked&&id==7;}
public static boolean hostileDamage(Object l,long id,long attacker,Object owner){return tracksDamage(l,id)&&id!=attacker&&attacker!=8;}
public static void damage(com.yourname.radaraddon.combat.ShipDamageEvent hit){hits++;breaks+=hit.amount();}}''',
'com/yourname/radaraddon/combat/HitMarkerServer.java': '''package com.yourname.radaraddon.combat;
public class HitMarkerServer {public static void vehicle(Object level,java.util.UUID owner,long source,long target,boolean kill){}}''',
'com/yourname/radaraddon/combat/ShipDamageKind.java': '''package com.yourname.radaraddon.combat;public enum ShipDamageKind{BLOCKS}''',
'com/yourname/radaraddon/combat/ShipDamageEvent.java': '''package com.yourname.radaraddon.combat;
public record ShipDamageEvent(Object level,long id,long launch,Object player,String source,ShipDamageKind kind,double amount,long tick){}''',
'com/yourname/radaraddon/combat/LaunchIdentity.java': '''package com.yourname.radaraddon.combat;
public class LaunchIdentity {public static int stampCode(Object o){return 0;}public static long fromShip(Object o){return 0;}}''',
'com/yourname/radaraddon/combat/TargetIff.java': '''package com.yourname.radaraddon.combat;
public record TargetIff(long ship,int code){public boolean friendly(Object level,long target){return ship==target||code==77;}}''',
'com/yourname/radaraddon/campaign/CampaignCombat.java': '''package com.yourname.radaraddon.campaign;
public class CampaignCombat {public static java.util.UUID owner(Object shell){return null;}}''',
'com/yourname/radaraddon/vehicle/wheel/TrackShellScope.java': '''package com.yourname.radaraddon.vehicle.wheel;
import net.minecraft.world.entity.Entity;
public class TrackShellScope {public static Entity shell;public static boolean active(){return shell!=null;}
public static boolean active(Object l){return active();}
public static Entity broken(Object level,Object pos){return shell;}}''',
'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;
public record ResourceKey<T>(ResourceLocation location){public static <T> ResourceKey<T> create(Object r,ResourceLocation l){return new ResourceKey<T>(l);}}''',
'net/minecraft/core/registries/Registries.java': '''package net.minecraft.core.registries;
public class Registries {public static final Object BLOCK=new Object(),DIMENSION=new Object();}''',
'net/minecraft/world/level/saveddata/SavedData.java': '''package net.minecraft.world.level.saveddata;
public abstract class SavedData {public void setDirty(){} public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t);}''',
'net/minecraft/world/level/ChunkPos.java': '''package net.minecraft.world.level;
public class ChunkPos {public final int x,z;public ChunkPos(int x,int z){this.x=x;this.z=z;}
 public ChunkPos(net.minecraft.core.BlockPos p){this(p.getX()>>4,p.getZ()>>4);}public ChunkPos(long l){this(getX(l),getZ(l));}
 public long toLong(){return asLong(x,z);}public static long asLong(int x,int z){return (long)x&0xffffffffL|((long)z&0xffffffffL)<<32;}
 public static int getX(long l){return (int)(l&0xffffffffL);}public static int getZ(long l){return (int)(l>>>32&0xffffffffL);}}''',
'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer extends net.minecraft.world.entity.Entity {public final double x,z;public ServerPlayer(double x,double z){this.x=x;this.z=z;}public double getX(){return x;}public double getZ(){return z;}}''',
'net/minecraft/world/entity/Entity.java': 'package net.minecraft.world.entity; public class Entity { public Entity getType(){return this;} public String toShortString(){return "fixture";} }',
'net/minecraft/world/level/Explosion.java': '''package net.minecraft.world.level;
public class Explosion {public enum BlockInteraction {DESTROY} private final java.util.List<net.minecraft.core.BlockPos> blocks=new java.util.ArrayList<>();
public Explosion(Level l,net.minecraft.world.entity.Entity e,double x,double y,double z,float p,boolean f,BlockInteraction b){}
public java.util.List<net.minecraft.core.BlockPos> getToBlow(){return blocks;}}''',
'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;
public class Block {public float getExplosionResistance(){return 19;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(true);}}''',
'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;
public class Blocks {public static final Block AIR=new Block();
 public static double ironT=9;
 public static final Block IRON_BLOCK=new Block(){
  public net.minecraft.world.level.block.state.BlockState defaultBlockState(){
   var state=new net.minecraft.world.level.block.state.BlockState(false);state.toughness=ironT;return state;}
 };
}''',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
import java.util.*; import net.minecraft.world.phys.AABB;
public class BlockState {
 public boolean air,fluid; public double toughness=19,hardness=3;public float speed=1;
 public BlockState(boolean a){air=a;}public boolean isAir(){return air;}
 public Shape getCollisionShape(Object l,Object p){return new Shape(air||fluid);}public Shape getShape(Object l,Object p){return new Shape(air||fluid);}
 public Fluid getFluidState(){return new Fluid(!fluid);}public float getDestroySpeed(Object l,Object p){return speed;}
 public net.minecraft.world.level.block.Block getBlock(){return new net.minecraft.world.level.block.Block();}
 public record Shape(boolean empty){public List<AABB> toAabbs(){return empty?List.of():List.of(new AABB(0,0,0,1,1,1));}}
 public record Fluid(boolean empty){public boolean isEmpty(){return empty;}}
}''',
'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.block.state.BlockState;
public class Level {
 public enum ExplosionInteraction {NONE,BLOCK}public boolean isClientSide;public final Random random=new Random(1);
 public final Blocks blocks=new Blocks();public int destroyed;public boolean loaded=true;public long tick;
 /** The block map, counting non-air blocks per 16^3 section (LevelChunkSection.hasOnlyAir). Mutate it through put/remove/clear only. */
 public static class Blocks extends HashMap<Long,BlockState> {
  private final Map<Long,Integer> sections=new HashMap<>();
  private void count(Long k,BlockState s,int d){if(s==null||s.isAir())return;var p=BlockPos.of(k);sections.merge(new BlockPos(p.getX()>>4,p.getY()>>4,p.getZ()>>4).asLong(),d,Integer::sum);}
  @Override public BlockState put(Long k,BlockState v){BlockState o=super.put(k,v);count(k,o,-1);count(k,v,1);return o;}
  @Override public BlockState remove(Object k){BlockState o=super.remove(k);if(o!=null)count((Long)k,o,-1);return o;}
  @Override public void clear(){super.clear();sections.clear();}
  @Override public void putAll(Map<? extends Long,? extends BlockState> m){for(var e:m.entrySet())put(e.getKey(),e.getValue());}
  @Override public BlockState putIfAbsent(Long k,BlockState v){BlockState o=get(k);if(o==null)put(k,v);return o;}
  public boolean sectionEmpty(int sx,int sy,int sz){return sections.getOrDefault(new BlockPos(sx,sy,sz).asLong(),0)==0;}
 }
 public boolean isClientSide(){return isClientSide;}public boolean isOutsideBuildHeight(BlockPos p){return false;}
 public boolean isOutsideBuildHeight(int y){return false;}public int getSectionIndex(int y){return y>>4;}
 /** LevelChunkSection.hasOnlyAir for section index sy (= y>>4) of chunk (sx,sz); a generated test world overrides it with getBlockState. */
 public boolean sectionEmpty(int sx,int sy,int sz){return blocks.sectionEmpty(sx,sy,sz);}
 public BlockState getBlockState(BlockPos p){return blocks.getOrDefault(p.asLong(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
 public boolean destroyBlock(BlockPos p,boolean drop){if(blocks.remove(p.asLong())!=null){destroyed++;return true;}return false;}
 public net.minecraft.resources.ResourceKey<Level> dimension(){return net.minecraft.resources.ResourceKey.create(null,new net.minecraft.resources.ResourceLocation("test:world"));}
 public long getGameTime(){return tick;}public ChunkSource getChunkSource(){return new ChunkSource();}
 /** Chunk keys (x<<32|z) that read as unloaded even while {@code loaded} is true. */
 public final Set<Long> unloaded=new HashSet<>();
 public class ChunkSource implements net.minecraft.server.level.ServerChunkCache {public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z){return loaded&&!unloaded.contains((long)x<<32|z&0xffffffffL)?new net.minecraft.world.level.chunk.LevelChunk(Level.this,x,z):null;}}
}''',
'net/minecraft/server/level/ServerChunkCache.java': '''package net.minecraft.server.level;
public interface ServerChunkCache {net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x,int z);}''',
'com/yourname/radaraddon/destruction/TerrainRestoration.java': '''package com.yourname.radaraddon.destruction;
class TerrainRestoration {
 static void lostSupport(Object... args){}
 static void breakGround(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p,Object s,boolean drop){DestructionBreaker.breakBlock(l,p,drop);}
}''',
'com/yourname/radaraddon/destruction/DestructionBreaker.java': '''package com.yourname.radaraddon.destruction;
/** BLAST-6 stand-in: a break is the fixture's destroyBlock; settle records which cells told their neighbours. */
final class DestructionBreaker { static boolean lastVeto;static double after=1;
 static final java.util.List<Long> settled=new java.util.ArrayList<>();static int breaks;
 static boolean breakBlock(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,boolean drop){lastVeto=DestructionDrops.suppressShipSpill();
  breaks++;com.yourname.radaraddon.vs2.VsPhysics.mass=after;return l.destroyBlock(p,drop);}
 static void settle(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState old){settled.add(p.asLong());}
}''',
'net/minecraft/world/level/chunk/LevelChunk.java': '''package net.minecraft.world.level.chunk;
public class LevelChunk {private final net.minecraft.world.level.Level level;private final int x,z;
 public LevelChunk(net.minecraft.world.level.Level l,int x,int z){level=l;this.x=x;this.z=z;}
 public LevelChunkSection getSection(int index){return new LevelChunkSection(level.sectionEmpty(x,index,z));}}''',
'net/minecraft/world/level/chunk/LevelChunkSection.java': '''package net.minecraft.world.level.chunk;
public class LevelChunkSection {private final boolean empty;public LevelChunkSection(boolean e){empty=e;}public boolean hasOnlyAir(){return empty;}}''',
'net/minecraft/server/MinecraftServer.java': '''package net.minecraft.server;
public class MinecraftServer {public net.minecraft.server.level.ServerLevel level;public boolean isSameThread(){return true;}
 public net.minecraft.server.level.ServerLevel getLevel(Object k){return level;}public java.util.List<net.minecraft.server.level.ServerLevel> getAllLevels(){return java.util.List.of(level);}
 public Players getPlayerList(){return new Players();}public static class Players {public net.minecraft.world.entity.Entity getPlayer(java.util.UUID u){return null;}}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
 private final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer();public ServerLevel(){server.level=this;}
 public net.minecraft.server.MinecraftServer getServer(){return server;}public net.minecraft.world.entity.Entity getEntity(java.util.UUID u){return null;}
 public ServerLevel registryAccess(){return this;}public Object lookupOrThrow(Object r){return r;}
 public final java.util.List<ServerPlayer> players=new java.util.ArrayList<>();public java.util.List<ServerPlayer> players(){return players;}
 public Storage getDataStorage(){return new Storage();}public static class Storage {public <T>T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag,T> f,java.util.function.Supplier<T> s,String k){return s.get();}}
}''',
'net/minecraftforge/eventbus/api/EventPriority.java': 'package net.minecraftforge.eventbus.api; public enum EventPriority {HIGHEST,NORMAL}',
'net/minecraftforge/eventbus/api/SubscribeEvent.java': '''package net.minecraftforge.eventbus.api;
public @interface SubscribeEvent {EventPriority priority() default EventPriority.NORMAL;}''',
'net/minecraftforge/fml/common/Mod.java': '''package net.minecraftforge.fml.common; public @interface Mod {public @interface EventBusSubscriber {String modid();}}''',
'net/minecraftforge/event/TickEvent.java': '''package net.minecraftforge.event;
public class TickEvent {public enum Phase{START,END}public static class ServerTickEvent {public Phase phase;public net.minecraft.server.MinecraftServer getServer(){return new net.minecraft.server.MinecraftServer();}}}''',
'net/minecraftforge/event/server/ServerStoppedEvent.java': 'package net.minecraftforge.event.server; public class ServerStoppedEvent {}',
'net/minecraftforge/event/level/LevelEvent.java': '''package net.minecraftforge.event.level;public class LevelEvent {public static class Unload {public Object getLevel(){return null;}}}''',
'net/minecraftforge/event/level/ExplosionEvent.java': '''package net.minecraftforge.event.level;
public class ExplosionEvent {public static class Start {public Start(Object l,Object e){}}public static class Detonate {public final net.minecraft.world.level.Explosion explosion;public Detonate(Object l,net.minecraft.world.level.Explosion e,Object a){explosion=e;}}}''',
'net/minecraftforge/common/MinecraftForge.java': '''package net.minecraftforge.common;
public class MinecraftForge {public static final Bus EVENT_BUS=new Bus();public static class Bus {public boolean filter;public Runnable detonate;
 public boolean post(Object e){if(e instanceof net.minecraftforge.event.level.ExplosionEvent.Detonate d){
 if(detonate!=null)detonate.run();if(filter)d.explosion.getToBlow().clear();}return false;}}}''',
'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
public class RadarAddonMod {public static final String MOD_ID="radaraddon";public static final Logger LOGGER=new Logger();public static class Logger {public final java.util.List<String> infos=new java.util.ArrayList<>();public void info(String s){infos.add(s);}public void warn(String s,Object...a){}}}''',
'com/yourname/radaraddon/munitions/WeaponFxGate.java': '''package com.yourname.radaraddon.munitions;
public class WeaponFxGate {public static int depth;public static void enterBlockFx(){depth++;}public static void leaveBlockFx(){depth--;}}''',
'com/yourname/radaraddon/vs2/VsAheadConfig.java':'package com.yourname.radaraddon.vs2; public class VsAheadConfig {public static double onSpeed(){return 24;}}',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;
public class VsPhysics {
 public static double speed=100;
 public static Object loadedShipById(Object l,long n){return present&&id==n?SHIP:null;}
 public static double mass=1;
 public static double inertiaMassOrNaN(Object s){return mass;}
 public static Vec3 linearVelocity(Object ship){return new Vec3(speed,0,0);}
 public static Object seatedShip(Object player){return SHIP;}
 public static final Object SHIP=new Object();public static double shift;public static long id=7;public static boolean present=true,inDimension=true;
 public static boolean isLiveLevel(Object l){return l instanceof ServerLevel;}
 public static boolean isShipInDimension(net.minecraft.world.level.Level l,Object s){return s!=null&&inDimension;}
 public static Object shipAt(ServerLevel l,BlockPos p){return present&&p.getX()>=1000000?SHIP:null;}
 public static long shipId(Object s){return s==null?0:id;}public static Object shipById(ServerLevel l,long n){return present&&id==n?SHIP:null;}
 public static java.util.List<Object> allShips(ServerLevel l){return present?java.util.List.of(SHIP):java.util.List.of();}
 public static Vec3 pointToLocal(Object s,Vec3 p,boolean r){return new Vec3(p.x+1000000-shift,p.y,p.z);}
 public static Vec3 pointToWorld(Object s,Vec3 p,boolean r){return new Vec3(p.x-1000000+shift,p.y,p.z);}
 public static AABB localBounds(Object s){return new AABB(1000000,-64,-64,1000020,320,64);}
 public static AABB worldBounds(Object s){return new AABB(shift,-64,-64,shift+20,320,64);}
 public static ServerLevel shipLevel(ServerLevel l,Object s){return l;}
}''',
'com/yourname/radaraddon/destruction/DestructionShipIndex.java': '''package com.yourname.radaraddon.destruction;
final class DestructionShipIndex {java.util.List<Object> query(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.AABB a){return java.util.List.of();}}''',
'com/yourname/radaraddon/destruction/BackfaceEffect.java': '''package com.yourname.radaraddon.destruction;public class BackfaceEffect {static void fire(Object l,Object j){}}''',
'com/yourname/radaraddon/destruction/DestructionParticleBudget.java': '''package com.yourname.radaraddon.destruction;public class DestructionParticleBudget {static void enter(){}static void leave(){}}''',
'com/yourname/radaraddon/munition/terrain/LeasePurpose.java': 'package com.yourname.radaraddon.munition.terrain;public enum LeasePurpose {EVENT}',
'com/yourname/radaraddon/munition/terrain/AmmoChunkLeases.java': '''package com.yourname.radaraddon.munition.terrain;public class AmmoChunkLeases {public static final java.util.Set<Object> held=new java.util.HashSet<>();public static boolean request(Object l,Object id,Object pos,LeasePurpose p){held.add(id);return true;}public static void release(Object l,Object id,LeasePurpose p){held.remove(id);}}''',
'com/yourname/radaraddon/radionet/MiluStrikeOps.java': '''package com.yourname.radaraddon.radionet;
public class MiluStrikeOps {public static boolean allow=true;public static double lastX;public static boolean mayBreakAt(Object l,net.minecraft.world.phys.Vec3 p){lastX=p.x;return allow;}}''',
'com/yourname/radaraddon/strike/StrikeZoneOps.java': '''package com.yourname.radaraddon.strike;
public class StrikeZoneOps {public static boolean protect;public static boolean protectsBlocks(Object l,double x,double z){return protect;}public static void onForgeExplosion(Object l,Object e){}}''',
'com/yourname/radaraddon/combat/MunitionAirburst.java': '''package com.yourname.radaraddon.combat;public class MunitionAirburst {public static void onBlast(Object l,Object c,float p,Object s,long launch,Object owner){}}''',
'com/yourname/radaraddon/combat/ShipDamageEvents.java': '''package com.yourname.radaraddon.combat;
public class ShipDamageEvents {public static long launchShipOf(Object o){return 0;}public static void blocks(Object l,long ship,Object a,int n,long launch){}}''',
'com/yourname/radaraddon/deadlystrike/DsLearnHits.java': '''package com.yourname.radaraddon.deadlystrike;public class DsLearnHits {public static void shipBlocks(Object l,Object s,long ship,int n){}}''',
'com/yourname/radaraddon/ship/AirshipCombatHooks.java': '''package com.yourname.radaraddon.ship;public class AirshipCombatHooks {public static void onExplosionAffect(Object l,Object p,float d){}}''',
'com/yourname/radaraddon/magazine/MagazineBreakCause.java': '''package com.yourname.radaraddon.magazine;public class MagazineBreakCause {public static void markAp(Object p){}public static void markBlast(Object p){}}''',
'com/yourname/radaraddon/campaign/CampaignScars.java': '''package com.yourname.radaraddon.campaign;public class CampaignScars {public static void noteBreak(Object l,Object p,Object s){}}''',
# TR-4：履带格逐格提交时跳过（破甲射流按破甲扣履带耐久）；替身里没有履带
'com/yourname/radaraddon/vehicle/wheel/TrackArmor.java': '''package com.yourname.radaraddon.vehicle.wheel;public class TrackArmor {public static boolean isTrack(Object s){return false;}public static void heat(Object l,Object p){}public static void heat(Object l,Object p,Object e){}}''',
# WD-1：受保护的车轮 / 汽车轮胎 / 起落架机轮格同样跳过（射流按破甲扣车轮耐久）；替身里没有车轮
'com/yourname/radaraddon/vehicle/wheel/WheelArmor.java': '''package com.yourname.radaraddon.vehicle.wheel;public class WheelArmor {public static boolean protects(Object l,Object p){return false;}public static boolean heat(Object l,Object p,Object e){return false;}}''',
'rbasamoyai/createbigcannons/block_armor_properties/BlockArmorPropertiesHandler.java': '''package rbasamoyai.createbigcannons.block_armor_properties;
public class BlockArmorPropertiesHandler {public static Provider getProperties(net.minecraft.world.level.block.state.BlockState s){return new Provider();}public static class Provider {
public double toughness(Object l,net.minecraft.world.level.block.state.BlockState s,Object p,boolean f){return s.toughness;}
public double hardness(Object l,net.minecraft.world.level.block.state.BlockState s,Object p,boolean f){return s.hardness;}}}''',
'rbasamoyai/createbigcannons/CreateBigCannons.java': '''package rbasamoyai.createbigcannons;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.world.level.Level;import net.minecraft.world.level.block.state.BlockState;
public class CreateBigCannons {public static final Damage BLOCK_DAMAGE=new Damage();
public static class Damage {
 private final Map<Object,Map<BlockPos,Integer>> blockDamage=new HashMap<>();
 public int lastAdded,calls;public final Map<Long,Integer> accumulated=new HashMap<>();public void reset(){lastAdded=calls=0;accumulated.clear();blockDamage.clear();}
 public boolean damageBlock(BlockPos p,int added,BlockState s,Level l,java.util.function.BiConsumer<Level,BlockPos> destroy){
  if(com.yourname.radaraddon.munitions.WeaponFxGate.depth<=0)throw new AssertionError("CBC must run inside own-weapon context");
  calls++;lastAdded=added;var counters=blockDamage.computeIfAbsent(l.dimension(),k->new HashMap<>());
  int total=counters.merge(p,added,Integer::sum);accumulated.put(p.asLong(),total);
  double rawT=rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler.getProperties(s).toughness(l,s,p,true);
  if(Math.floor(total*(1/rawT))>=10){destroy.accept(l,p);counters.remove(p);accumulated.remove(p.asLong());return true;}return false;
 }}}
''',
'rbasamoyai/createbigcannons/config/CBCCfgMunitions.java': '''package rbasamoyai.createbigcannons.config;
public class CBCCfgMunitions {public enum GriefState {ALL,NO_DAMAGE;public net.minecraft.world.level.Level.ExplosionInteraction explosiveInteraction(){return this==ALL?net.minecraft.world.level.Level.ExplosionInteraction.BLOCK:net.minecraft.world.level.Level.ExplosionInteraction.NONE;}}}''',
'rbasamoyai/createbigcannons/config/CBCConfigs.java': '''package rbasamoyai.createbigcannons.config;
public class CBCConfigs {public static final Config SERVER=new Config();public static class Config {public final Munitions munitions=new Munitions();}public static class Munitions {public final Restriction damageRestriction=new Restriction();}public static class Restriction {public CBCCfgMunitions.GriefState value=CBCCfgMunitions.GriefState.ALL;public CBCCfgMunitions.GriefState get(){return value;}}}''',
})
STUBS['net/minecraft/world/phys/AABB.java'] = STUBS['net/minecraft/world/phys/AABB.java'].replace(
    ' public AABB inflate', ' public boolean intersects(AABB b){return maxX>b.minX&&minX<b.maxX&&maxY>b.minY&&minY<b.maxY&&maxZ>b.minZ&&minZ<b.maxZ;}\n public AABB inflate')
STUBS['net/minecraft/nbt/CompoundTag.java'] = STUBS['net/minecraft/nbt/CompoundTag.java'].replace(
    ' public void put(String', ' public void merge(CompoundTag other){values.putAll(other.values);}\n public void put(String')

HARNESS = r'''package com.yourname.radaraddon.destruction;
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vs2.VsPhysics;import com.yourname.radaraddon.radionet.MiluStrikeOps;import com.yourname.radaraddon.strike.StrikeZoneOps;import rbasamoyai.createbigcannons.CreateBigCannons;
public class CommitTest {
 static int checks;static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);checks++;}
 static ServerLevel level;static WeaponDestructionService service;static DestructionJob job;static DestructionCell cell;static BlockPos pos;
 static void scene(boolean ship){
  VsPhysics.shift=0;VsPhysics.id=7;VsPhysics.present=true;VsPhysics.inDimension=true;MiluStrikeOps.allow=true;StrikeZoneOps.protect=false;
  net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=false;
  rbasamoyai.createbigcannons.config.CBCConfigs.SERVER.munitions.damageRestriction.value=rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState.ALL;
  CreateBigCannons.BLOCK_DAMAGE.reset();level=new ServerLevel();service=new WeaponDestructionService();pos=new BlockPos(ship?1000004:4,60,4);
  level.blocks.put(pos.asLong(),new BlockState(false));newJob(ship);
 }
 static void newJob(boolean ship){
  var request=new DestructionRequest(UUID.randomUUID(),UUID.randomUUID(),null,1,new Vec3(4.5,60.5,4.5),new Vec3(1,0,0),WarheadDestructionProfile.he(6).withPenetration(28));
  job=new DestructionJob(request,0);var frame=ship?WeaponDestructionService.blastFrame(level,VsPhysics.SHIP,request.center()):DestructionDomain.terrain(level,request.center());
  job.domains.add(frame);cell=service.sample(level,job,frame,pos);
 }
 static void dose(double amount,boolean kinetic){cell.dose=amount;cell.kinetic=kinetic;check(service.commit(level,job,cell),"commit makes progress");}
 public static void main(String[]args)throws Exception{
  scene(true);VsPhysics.speed=0;cell.absolute=true;dose(0,false);
  check(DestructionBreaker.lastVeto,"fast ship retains spill policy after slowing");
  scene(true);cell.absolute=true;dose(0,false);
  check(!DestructionBreaker.lastVeto,"unoccupied slow hull inventory remains");
  scene(true);level.players.add(new net.minecraft.server.level.ServerPlayer(0,0));newJob(true);
  check(DestructionDomain.load(job.domains.get(0).save()).suppressSpills,"policy survives reload");
  level.players.clear();cell.absolute=true;dose(0,false);
  check(DestructionBreaker.lastVeto,"occupied at capture retains spill policy after dismount");
  VsPhysics.speed=100;
  scene(true);check(Math.abs(cell.toughness-3.8)<1e-9,"sample uses effective hull T=3.8 from raw T=19");
  job.hits.add(new DestructionRayHit(cell,0,1));var bore=DestructionJob.class.getDeclaredMethod("bore");bore.setAccessible(true);bore.invoke(job);
  check(cell.bored&&Math.abs(cell.dose-39)<1e-9,"production jet marks T19 hull bored at effective dose39");dose(cell.dose,false);
  check(level.getBlockState(pos).isAir(),"hull jet dose39 must break raw CBC T19 (old code gives39, requires190)");
  check(CreateBigCannons.BLOCK_DAMAGE.lastAdded==195,"hull effective dose converted to CBC units exactly once");
  scene(false);check(cell.toughness==19,"terrain raw toughness retained");dose(39,false);
  check(CreateBigCannons.BLOCK_DAMAGE.lastAdded==39&&!level.getBlockState(pos).isAir(),"terrain dose not amplified");
  scene(true);dose(39,true);check(CreateBigCannons.BLOCK_DAMAGE.lastAdded==39&&!level.getBlockState(pos).isAir(),"kinetic CBC units not amplified");
  scene(true);dose(190,true);check(level.getBlockState(pos).isAir(),"kinetic raw break line still works");
  scene(true);check(!WeaponDestructionService.damageCell(level,pos,39,true),"public immediate contact preserves raw damage units");
  check(CreateBigCannons.BLOCK_DAMAGE.lastAdded==39,"contact route never gets hull blast conversion");
  scene(true);cell.absolute=true;dose(0,false);check(level.getBlockState(pos).isAir()&&CreateBigCannons.BLOCK_DAMAGE.calls==0,"absolute bypasses CBC without needing dose");
  scene(true);StrikeZoneOps.protect=true;dose(1000,false);check(!level.getBlockState(pos).isAir()&&CreateBigCannons.BLOCK_DAMAGE.calls==0,"strike protection still blocks");
  scene(true);MiluStrikeOps.allow=false;dose(1000,false);check(CreateBigCannons.BLOCK_DAMAGE.calls==0,"claim protection still blocks");
  scene(true);level.blocks.put(pos.asLong(),new BlockState(false));dose(1000,false);check(service.stale==1&&CreateBigCannons.BLOCK_DAMAGE.calls==0,"replacement cannot inherit old blast dose");
  scene(true);VsPhysics.id=8;dose(1000,false);check(service.stale==1&&CreateBigCannons.BLOCK_DAMAGE.calls==0,"reassigned ship cell cannot inherit dose");
  scene(true);VsPhysics.inDimension=false;dose(1000,false);check(service.stale==1&&CreateBigCannons.BLOCK_DAMAGE.calls==0,"same ship ID in a different dimension cannot inherit dose");
  scene(true);VsPhysics.shift=1000;dose(39,false);check(level.getBlockState(pos).isAir()&&Math.abs(MiluStrikeOps.lastX-1004.5)<1e-9,"moving ship commits same local block with current world protection point");
  scene(true);dose(10,false);check(CreateBigCannons.BLOCK_DAMAGE.lastAdded==50&&!level.getBlockState(pos).isAir(),"first partial hit retained by CBC");
  newJob(true);dose(10,false);newJob(true);dose(10,false);check(!level.getBlockState(pos).isAir(),"three partial hits below raw 190");
  newJob(true);dose(10,false);check(level.getBlockState(pos).isAir(),"four hits accumulate in CBC and break");
  scene(true);cell.dose=1000;job.commits=new ArrayList<>(List.of(cell));net.minecraftforge.common.MinecraftForge.EVENT_BUS.filter=true;
  check(service.filterEvents(level,job)&&cell.committed&&job.filtered==1,"Forge affected-block filtering retained");
  check(CreateBigCannons.BLOCK_DAMAGE.calls==0&&!level.getBlockState(pos).isAir(),"filtered event does not commit damage");
  check(DestructionMath.cbcDamage(39,true)==195&&DestructionMath.cbcDamage(39,false)==39,"conversion helper matches production adapter");
  check(DestructionMath.cbcDamage(1.9,true)==9,"fractional dose converts before rounding");
  check(DestructionMath.cbcDamage(Double.MAX_VALUE,true)==Integer.MAX_VALUE/4,"large dose clamps after conversion");
  check(DestructionMath.cbcDamage(Double.NaN,true)==0&&DestructionMath.cbcDamage(-1,true)==0,"invalid dose rejected");
  check(com.yourname.radaraddon.munitions.WeaponFxGate.depth==0,"own-weapon context balanced");
  check(!DestructionDrops.suppressShipSpill(),"no spill veto after processing");
  scene(false);cell.absolute=true;dose(0,false);
  check(!DestructionBreaker.lastVeto && !DestructionDrops.suppressShipSpill(),"terrain retains normal loot");
  System.out.println("PASS "+checks+" production service/sample/commit assertions (CBC/Forge/VS fixtures)");
 }
}'''


def execute(old=False, harness=HARNESS, class_name='CommitTest', extra_stubs=None, args=(), old_rev='4722ce01', timeout=30, mutants=None):
    """mutants: {class name: source} replacing production classes (mutation checks)."""
    with tempfile.TemporaryDirectory(prefix='destruction-commit-') as tmp:
        root = Path(tmp)
        files = dict(STUBS)
        files.update(extra_stubs or {})
        for name in ACTUAL:
            source = (ROOT/'src/main/java'/PKG/(name+'.java')).read_text(encoding='utf-8')
            if old and name in ('WeaponDestructionService', 'DestructionJob', 'DestructionHoldIndex'):
                shown = subprocess.run(['git','show',old_rev+':src/main/java/'+PKG.as_posix()+'/'+name+'.java'],
                    cwd=ROOT,capture_output=True,text=True,encoding='utf-8')
                if shown.returncode:
                    continue  # BLAST-3 hold index: revisions before it have none
                source = shown.stdout
            files[(PKG/(name+'.java')).as_posix()] = (mutants or {}).get(name, source)
        files[(PKG/(class_name+'.java')).as_posix()] = harness
        for name, source in files.items():
            p = root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf-8')
        compile_run = subprocess.run([tool('javac'),'-encoding','UTF-8','-d',str(root/'out'),
                                     *map(str,root.rglob('*.java'))],capture_output=True,text=True,encoding='utf-8',errors='replace')
        if compile_run.returncode:
            raise RuntimeError(compile_run.stderr)
        return subprocess.run([tool('java'),'-cp',str(root/'out'),'com.yourname.radaraddon.destruction.'+class_name,*args],
                              capture_output=True,text=True,encoding='utf-8',timeout=timeout)


AIRFRAME = r'''
  CraftSessions.tracked=true;
  scene(true);
  check(WeaponDestructionService.cannonPenetrate(level,pos,100,false,10,null)<0 && CraftSessions.hits==0,"crack is not a removal");
  check(WeaponDestructionService.cannonPenetrate(level,pos,90,false,10,null)==90 && CraftSessions.breaks==1,"immediate cannon breach");
  check(WeaponDestructionService.cannonPenetrate(level,pos,190,false,10,null)<0 && CraftSessions.breaks==1,"air cannot count twice");
  for(long ship:new long[]{7,8}){
   scene(true);WeaponDestructionService.cannonPenetrate(level,pos,190,false,ship,null);
   check(CraftSessions.breaks==1,"own or allied hull excluded");
  }
  scene(true);WeaponDestructionService.heatCell(level,pos,200);
  var fire=WeaponDestructionService.get(level).jobs.getFirst();
  check(fire.weaponShip<0,"ambient fire never claims a weapon hit");
  WeaponDestructionService.damageCell(level,pos,200,false);
  var jobs=WeaponDestructionService.get(level).jobs;
  check(jobs.size()==2 && fire.weaponShip<0 && jobs.getLast().weaponShip==0,"same-cell CIWS and heat keep separate attribution");
  WeaponDestructionService.cookoff(level,pos,8,5,1,1);
  check(jobs.getLast().weaponShip<0 && jobs.getLast().deferredCookoff!=null,"secondary cook-off has no attacking weapon");
  scene(true);job.weaponShip=10;job.weaponIff=77;job.weaponType="test:round";
  var saved=DestructionJob.load(job.save(),level);
  check(saved.weaponShip==10 && saved.weaponIff==77 && saved.weaponType.equals("test:round"),"launcher survives delayed queue");
  dose(190,true);WeaponDestructionService.reportAirframe(level,job);
  check(CraftSessions.breaks==1,"friendly launch code excluded");
  scene(true);job.weaponShip=10;dose(190,true);
  pos=pos.offset(1,0,0);level.blocks.put(pos.asLong(),new BlockState(false));
  cell=service.sample(level,job,job.domains.get(0),pos);dose(190,true);
  WeaponDestructionService.reportAirframe(level,job);WeaponDestructionService.reportAirframe(level,job);
  check(CraftSessions.hits==2 && CraftSessions.breaks==3,"two actual breaks are grouped and drained once");
  scene(true);TrackShellScope.shell=new net.minecraft.world.entity.Entity();
  WeaponDestructionService.damageCell(level,pos,190,true);
  check(CraftSessions.breaks==3,"adapter defers to the native shell");
  WeaponDestructionService.blockChanged(level,pos);TrackShellScope.shell=null;
  check(CraftSessions.breaks==4,"native CBC success once");
  for(long ship:new long[]{-1,7,8,10}){
   scene(true);job.weaponShip=ship;VsPhysics.mass=1;DestructionBreaker.after=.28;
   dose(190,true);WeaponDestructionService.reportAirframe(level,job);
   check(CraftSessions.lost==(ship==10?1:0),"only hostile non-missile 72% loss is fatal");
  }
  VsPhysics.mass=DestructionBreaker.after=1;CraftSessions.tracked=false;
  System.out.println("PASS "+checks+" flight damage checks: true removals, attribution, CBC, queue, single-job loss");
  checks=0;
'''

CANNON = r'''
  var manager=CreateBigCannons.BLOCK_DAMAGE;
  var shots=new AircraftCannonProfile[]{SINGLE_75,SINGLE_57,SINGLE_40};
  for(boolean ship:new boolean[]{false,true}){
   scene(ship);
   check(WeaponDestructionService.cannonIronHealth(level,pos)==90,"unscaled iron");
   Blocks.ironT=12.25;
   check(WeaponDestructionService.cannonIronHealth(level,pos)==123,"reloaded iron");
   Blocks.ironT=9;
   for(int i=0;i<shots.length;i++)for(var ammo:List.of(API,APHE)){
    scene(ship); level.blocks.put(pos.asLong(),Blocks.IRON_BLOCK.defaultBlockState());
    int expected=new int[]{1,3,5}[i];
    double dose=shots[i].blockDamage(ammo,WeaponDestructionService.cannonIronHealth(level,pos));
    for(int hit=1;hit<=expected;hit++){
     double paid=WeaponDestructionService.cannonPenetrate(level,pos,dose);
     check(manager.calls==hit,"one CBC application per hit");
     check(paid==(hit==expected?90-(hit-1)*dose:-1),"partial damage & last HP "+shots[i]+"/"+ammo);
    }
    check(level.destroyed==1 && manager.accumulated.isEmpty(),"one breach");
    check(WeaponDestructionService.cannonPenetrate(level,pos,dose)<0 && manager.calls==expected,"no duplicate on air");
   }
   for(var gun:shots){
    scene(ship);level.tick=10;
    for(int n=0;n<3;n++)level.blocks.put(new BlockPos(pos.getX()+n,60,4).asLong(),Blocks.IRON_BLOCK.defaultBlockState());
    double shot=gun.blockDamage(APDS,WeaponDestructionService.cannonIronHealth(level,pos));
    check(shot==(gun==SINGLE_75?180:gun==SINGLE_57?135:117),"exact APDS dose "+gun);
    double left=shot;
    for(int n=0;n<3 && left>0;n++){
     double spent=WeaponDestructionService.cannonPenetrate(level,new BlockPos(pos.getX()+n,60,4),left,gun==SINGLE_57);
     if(spent<0)break;
     check(spent==90,"whole plate price");left-=spent;
    }
    int holes=gun==SINGLE_75?2:1;
    check(level.destroyed==holes && manager.calls==holes+(left>0?1:0),"layer count "+gun);
    var next=new BlockPos(pos.getX()+holes,60,4);
    check(CbcDamageUnloaded.accumulated(manager,level,next)==shot-90*holes,"only residual reaches next plate");
    if(gun==SINGLE_57){
     level.loaded=ship;level.tick=20;
     check(CbcDamageUnloaded.before(manager,level),"defer one repair for the new half-plate crack");
     CbcDamageUnloaded.after();level.loaded=true;
     double paid=WeaponDestructionService.cannonPenetrate(level,next,shot,true);
     check(paid==45 && shot-paid==90,"exact half-plate debit");
     check(WeaponDestructionService.cannonPenetrate(level,new BlockPos(pos.getX()+2,60,4),shot-paid,true)==90 &&
           level.destroyed==3 && manager.calls==4 && manager.accumulated.isEmpty(),"two shots spend exactly three plates");
    }
   }
   scene(ship);level.tick=10;
   var other=new BlockPos(pos.getX()+1,60,4);
   level.blocks.put(other.asLong(),new BlockState(false));
   WeaponDestructionService.cannonPenetrate(level,pos,45,true);
   WeaponDestructionService.cannonPenetrate(level,other,45);
   level.tick=20;
   check(!CbcDamageUnloaded.before(manager,level),"unrelated loaded cells still tick");
   check(CbcDamageUnloaded.accumulated(manager,level,pos)==0 && CbcDamageUnloaded.accumulated(manager,level,other)==45,
         "only the held cell was lifted");
   CbcDamageUnloaded.after();
   check(CbcDamageUnloaded.accumulated(manager,level,pos)==45,"held counter restored exactly");
   level.tick=40;level.loaded=false;
   check(CbcDamageUnloaded.before(manager,level),"unloaded repair");
   CbcDamageUnloaded.after();
   check(CbcDamageUnloaded.accumulated(manager,level,pos)==42,"subsequent repair not deferred");
   for(int mode=0;mode<4;mode++){
    scene(ship);level.tick=mode==0?9:10;
    WeaponDestructionService.cannonPenetrate(level,pos,45,true);
    if(mode==1)WeaponDestructionService.damageCell(level,pos,5,true);
    if(mode==2)WeaponDestructionService.blockChanged(level,pos);
    if(mode==3)CbcDamageUnloaded.unload(level);
    level.tick=20;level.loaded=false;
    check(CbcDamageUnloaded.before(manager,level),"unloaded repair after invalidation");
    CbcDamageUnloaded.after();
    check(CbcDamageUnloaded.accumulated(manager,level,pos)==(mode==1?47:42),"expire at 11 ticks, other hit, replacement or unload "+mode);
   }
   scene(ship); check(!WeaponDestructionService.damageCell(level,pos,110,true),"old contact path accumulated");
   check(WeaponDestructionService.cannonPenetrate(level,pos,99)==80 && manager.calls==2,"other weapon's damage counted");
   scene(ship);level.loaded=false;
   check(WeaponDestructionService.cannonIronHealth(level,pos)==0 &&
         WeaponDestructionService.cannonPenetrate(level,pos,999)<0 && manager.calls==0,"unloaded stop");
   level.loaded=true;var bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
   bus.detonate=()->level.loaded=false;
   check(WeaponDestructionService.cannonPenetrate(level,pos,999)<0 && manager.calls==0,"unload during filter");
   bus.detonate=null;level.loaded=true;bus.filter=true;
   check(WeaponDestructionService.cannonPenetrate(level,pos,999)<0 && manager.calls==0,"vetoed");
   bus.filter=false;StrikeZoneOps.protect=true;
   check(WeaponDestructionService.cannonPenetrate(level,pos,999)<0 && manager.calls==0,"protected");
   check(com.yourname.radaraddon.munition.terrain.AmmoChunkLeases.held.isEmpty(),"no contact tickets");
  }
  System.out.println("PASS "+checks+" cannon checks: terrain + ship, APDS 180/135/117, no third crack at 180, 2 x 135 = 3 plates, repair, unloaded and veto");
  checks=0;
'''

if __name__ == '__main__':
    cannon='com/yourname/radaraddon/cannon/'
    deps={cannon+name: (ROOT/'src/main/java'/cannon/name).read_text(encoding='utf-8')
          for name in ('CannonAmmo.java','AircraftCannonProfile.java')}
    test=HARNESS.replace('public class CommitTest', '''import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.vehicle.wheel.TrackShellScope;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;
import net.minecraft.world.level.block.Blocks;
public class CommitTest''')
    entry=' public static void main(String[]args)throws Exception{'
    result=execute(harness=test.replace(entry,entry+AIRFRAME+CANNON),extra_stubs=deps)
    print(result.stdout,end='');assert result.returncode==0,result.stderr
    # The historic adapter predates blastFrame. Exercise its original counterexample separately.
    legacy=HARNESS.replace("WeaponDestructionService.blastFrame(", "DestructionDomain.ship(")
    legacy=legacy[:legacy.index("  scene(true);VsPhysics.speed=0;")]+legacy[legacy.index("  scene(true);check(Math.abs(cell.toughness"):]
    old=execute(old=True,harness=legacy)
    assert old.returncode!=0 and 'hull jet dose39 must break raw CBC T19' in old.stderr,old.stdout+old.stderr
    print('Old production service counterexample CONFIRMED: dose39 does not break raw CBC T19')
