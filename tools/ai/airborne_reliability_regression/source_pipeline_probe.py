#!/usr/bin/env python3
"""Compile complete production SensorPlatform/EchoBake/ShipEchoProjector with explicit API fixtures.

The source collection, structural job, projection sampling and real radar kernel
are production code. Minecraft world/VS/registry/fastutil storage are boundary
fixtures, so this is deliberately not described as a Forge or live-world test.
"""
from pathlib import Path
import argparse
import tempfile
from kernel_probe import SENSOR, SOURCES, SEAL_STUB
from track_probe import compile_probe, run
from server_glue_probe import VECTOR


FIXTURES = {
"Vec3": VECTOR,
"BlockPos": r"""package net.minecraft.core; public final class BlockPos {
 public static final BlockPos ZERO=new BlockPos(0,0,0);public final int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public BlockPos immutable(){return this;}
 public long asLong(){return ((long)x<<32)^((long)y<<16)^z;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}
}""",
"ResourceLocation": r"""package net.minecraft.resources; public final class ResourceLocation {
 private final String value;public ResourceLocation(String s){value=s;}public String toString(){return value;}
 public int hashCode(){return value.hashCode();}public boolean equals(Object x){return x instanceof ResourceLocation r&&value.equals(r.value);}
}""",
"ResourceKey": r"""package net.minecraft.resources; public final class ResourceKey<T> {
 private final ResourceLocation location;public ResourceKey(String s){location=new ResourceLocation(s);}public ResourceLocation location(){return location;}
 public static <T> ResourceKey<T> create(Object ignored,ResourceLocation r){return new ResourceKey<T>(r.toString());}
}""",
"Registries": "package net.minecraft.core.registries; public final class Registries {public static final Object DIMENSION=new Object();}",
"Level": "package net.minecraft.world.level; public class Level {}",
"MinecraftServer": r"""package net.minecraft.server; public final class MinecraftServer {
 public int tick;public net.minecraft.server.level.ServerLevel level;public int getTickCount(){return tick;}
 public net.minecraft.server.level.ServerLevel overworld(){return level;}
 public net.minecraft.server.level.ServerLevel getLevel(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key){return level;}
 public net.minecraft.server.players.PlayerList getPlayerList(){return new net.minecraft.server.players.PlayerList();}
}""",
"ServerLevel": r"""package net.minecraft.server.level;
import net.minecraft.resources.*;import net.minecraft.world.level.*;import net.minecraft.core.*;import net.minecraft.server.*;
public final class ServerLevel extends Level {
 public long tick=100;public final MinecraftServer server=new MinecraftServer();public boolean chunks=true,solid=true;
 public int reads,terrainReads;public int solidXMax=Integer.MAX_VALUE;private final ResourceKey<Level> key=new ResourceKey<>("probe:world");
 public ServerLevel(){server.level=this;server.tick=100;}public long getGameTime(){return tick;}public long getSeed(){return 123;}
 public ResourceKey<Level> dimension(){return key;}public MinecraftServer getServer(){return server;}
 public java.util.List<net.minecraft.server.level.ServerPlayer> players(){return java.util.List.of();}
 public int getMinBuildHeight(){return -64;}public int getMaxBuildHeight(){return 320;}public boolean hasChunkAt(BlockPos p){return chunks;}
 public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos p){
  if(!chunks)throw new AssertionError("UNLOADED_CHUNK_READ");reads++;
  return new net.minecraft.world.level.block.state.BlockState(solid&&p.x<solidXMax);}
}""",
"BlockState": r"""package net.minecraft.world.level.block.state;public final class BlockState {
 private final boolean solid;public BlockState(boolean value){solid=value;}public boolean isAir(){return !solid;}public boolean blocksMotion(){return solid;}
 public net.minecraft.world.level.material.FluidState getFluidState(){return new net.minecraft.world.level.material.FluidState();}
 public net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(Object world,Object pos){return new net.minecraft.world.phys.shapes.VoxelShape(!solid);}
}""",
"FluidState": "package net.minecraft.world.level.material;public final class FluidState {public boolean isEmpty(){return true;}}",
"Fluids": "package net.minecraft.world.level.material;public final class Fluids {}",
"VoxelShape": "package net.minecraft.world.phys.shapes;public final class VoxelShape {private final boolean empty;public VoxelShape(boolean e){empty=e;}public boolean isEmpty(){return empty;}}",
"AABB": r"""package net.minecraft.world.phys;public final class AABB {
 public final double minX,minY,minZ,maxX,maxY,maxZ;
 public AABB(double x,double y,double z,double X,double Y,double Z){minX=x;minY=y;minZ=z;maxX=X;maxY=Y;maxZ=Z;}
 public double getXsize(){return maxX-minX;}public double getYsize(){return maxY-minY;}public double getZsize(){return maxZ-minZ;}
}""",
"VS2ReflectionHelper": r"""package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;
public final class VS2ReflectionHelper {
 public static final Map<Long,AABB> BOXES=new HashMap<>();public static boolean isVS2Present(){return true;}public static boolean isLiveMinecraftLevel(Object level){return true;}
 public static Object getShipById(ServerLevel sl,long id){return BOXES.containsKey(id)?Long.valueOf(id):null;}
 public static AABB getShipyardAABB(Object ship){return BOXES.get((Long)ship);}public static ServerLevel resolveShipyardLevel(Object ship,ServerLevel world){return world;}
 public static Vec3 getShipForward(Object ship){return new Vec3(1,0,0);}public static Vec3 transformDirectionToWorld(Object ship,double x,double y,double z){return new Vec3(x,y,z);}
 public static long MANAGING_ID=77;public static Object getShipManagingPos(Object level,Object pos){return MANAGING_ID==0?null:Long.valueOf(MANAGING_ID);}public static long getShipId(Object ship){return (Long)ship;}
}""",
"VsShipCache": r"""package com.yourname.radaraddon.vs2;import java.util.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.core.*;
public final class VsShipCache {
 public static final List<CachedShip> DATA=new ArrayList<>();public static int allCalls,localQueries;
 public record CachedShip(long id,Vec3 pos,Vec3 vel,double dx,double dy,double dz,long updateTick){}
 public static Collection<CachedShip> all(ServerLevel sl){allCalls++;return DATA;}
 public static List<CachedShip> queryAround(ServerLevel sl,Vec3 pos,double range,double min){localQueries++;throw new AssertionError("LOCAL_BODY_INGEST");}
 public static Optional<CachedShip> get(ServerLevel sl,long id){return DATA.stream().filter(s->s.id()==id).findFirst();}
 public static Vec3 getRadarWorldPos(ServerLevel sl,BlockPos p){return new Vec3(p.x,p.y,p.z);}
 public static double worldOffsetX;public static Vec3 getBlockWorldPos(ServerLevel sl,BlockPos p){return new Vec3(p.x+worldOffsetX,p.y,p.z);}
}""",
"IffRegistry": "package com.yourname.radaraddon;public final class IffRegistry {public static int get(Object level,long id){return 0;}}",
"RadarSeaMask": "package com.yourname.radaraddon;public final class RadarSeaMask {public static int seaLevel(Object level,Object origin){return 63;}}",
"SensorCore": r"""package com.yourname.radaraddon.sensor;import java.util.*;
public final class SensorCore {
 private static final Map<Long,SensorSnapshot> FRAMES=new HashMap<>();private static final Bank BANK=new Bank();public static int publishes;
 public static boolean enabled(){return true;}public static boolean iffInSnapshot(){return false;}public static Bank bank(){return BANK;}
 public static SensorSnapshot snapshot(long dim){return FRAMES.getOrDefault(dim,SensorSnapshot.empty(dim));}
 public static void publish(SensorSnapshot s){publishes++;FRAMES.put(s.dimKey,s);}
 public static final class Bank {long v;public long nextTerrain(){return ++v;}public long nextDynamic(){return ++v;}public long nextRadar(){return ++v;}}
}""",
"SeenTerrainAtlas": r"""package com.yourname.radaraddon.radar;import com.yourname.radaraddon.sensor.*;public final class SeenTerrainAtlas {
 public static int freezes;public static void stampAround(Object level,double x,double z,int sea,long tick){}public static void stampOccupants(Object level){}
 public static SeenTerrainSlice freeze(long dim){freezes++;return SeenTerrainSlice.EMPTY;}
}""",
"EmClimateAtlas": r"""package com.yourname.radaraddon.radar;import com.yourname.radaraddon.sensor.*;public final class EmClimateAtlas {
 public static int freezes;public static void sample(Object level,Object at,int sea,long tick){}public static EmClimateSlice freeze(long dim){freezes++;return EmClimateSlice.EMPTY;}
}""",
"RadarTerrainLos": "package com.yourname.radaraddon.radar;public final class RadarTerrainLos {public static int sampleLoadedHeight(net.minecraft.server.level.ServerLevel level,int x,int z,int sea){level.terrainReads++;return sea;}}",
"CampaignRuntime": "package com.yourname.radaraddon.campaign;public final class CampaignRuntime {public static CampaignUnit unit(Object level,long id){return null;}}",
"CampaignUnit": "package com.yourname.radaraddon.campaign;public final class CampaignUnit {public boolean alive(){return false;}}",
"CampaignIntel": "package com.yourname.radaraddon.campaign;public final class CampaignIntel {public static com.yourname.radaraddon.sensor.SensorBody body(CampaignUnit u,long t){throw new AssertionError(\"UNUSED_CAMPAIGN\");}}",
"JammingRegistry": r"""package com.yourname.radaraddon;import java.util.*;import com.yourname.radaraddon.ew.*;public final class JammingRegistry {
 public static final List<JammingEntry> NOISE=new ArrayList<>();public static final List<EwJamSpot> BEAMS=new ArrayList<>();
 public static Collection<JammingEntry> allActive(Object level){return NOISE;}public static Collection<EwJamSpot> allVictimSpots(Object level){return BEAMS;}
}""",
"EwPodIndex": r"""package com.yourname.radaraddon.ew;import java.util.*;public final class EwPodIndex {
 public static final Map<Long,EwShipState> STATES=new HashMap<>();public static EwShipState get(Object level,long id){return STATES.get(id);}
}""",
"EwMode": "package com.yourname.radaraddon.ew;public enum EwMode {OFF,EA,EP,GST;public int fePerTick(){return this==OFF?0:5;}}",
"EwPodSnap": "package com.yourname.radaraddon.ew;public final class EwPodSnap {public static final EwPodSnap EMPTY=new EwPodSnap();public EwPodSnap(Object... values){}}",
"EwEffectiveness": "package com.yourname.radaraddon.ew;public final class EwEffectiveness {public static int pct(float n){return (int)(100*n);}}",
"EwBurnThrough": "package com.yourname.radaraddon.ew;public final class EwBurnThrough {public static final double FAST_CLOSING=8;}",
"GroundEwIndex": r"""package com.yourname.radaraddon.ew;import java.util.*;public final class GroundEwIndex {
 public static final double DOME_M=480,BURN_THROUGH_M=80;public static final List<GroundEwSpot> DATA=new ArrayList<>();public static Collection<GroundEwSpot> all(Object level){return DATA;}
}""",
"Long2LongOpenHashMap": r"""package it.unimi.dsi.fastutil.longs;import java.util.*;public final class Long2LongOpenHashMap extends HashMap<Long,Long> {
 public long get(long key){return super.getOrDefault(key,0L);}public long put(long key,long v){Long old=super.put(key,v);return old==null?0:old;}
 public static final class Entry {final long key,value;Entry(long k,long v){key=k;value=v;}public long getLongKey(){return key;}public long getLongValue(){return value;}}
 public List<Entry> long2LongEntrySet(){List<Entry> out=new ArrayList<>();for(var e:entrySet())out.add(new Entry(e.getKey(),e.getValue()));return out;}
}""",
"Long2ObjectOpenHashMap": r"""package it.unimi.dsi.fastutil.longs;import java.util.*;public final class Long2ObjectOpenHashMap<V> extends HashMap<Long,V> {
 public static final class Entry<V> {final long key;final V value;Entry(long k,V v){key=k;value=v;}public long getLongKey(){return key;}public V getValue(){return value;}}
 public List<Entry<V>> long2ObjectEntrySet(){List<Entry<V>> out=new ArrayList<>();for(var e:entrySet())out.add(new Entry<>(e.getKey(),e.getValue()));return out;}
}""",
"LongArrayList": "package it.unimi.dsi.fastutil.longs;public final class LongArrayList extends java.util.ArrayList<Long> {public long getLong(int i){return get(i);}}",
"RamCoatLedger": r"""package com.yourname.radaraddon.radar;import it.unimi.dsi.fastutil.longs.*;import net.minecraft.server.*;
public final class RamCoatLedger {
 private static final RamCoatLedger INSTANCE=new RamCoatLedger();public static int coatingChecks;
 public static RamCoatLedger get(MinecraftServer s){return INSTANCE;}public static long now(MinecraftServer s){return s.getTickCount();}
 public boolean shipLive(long id,long now){return false;}public LongArrayList liveShips(long now){return new LongArrayList();}
 public String dim(long id){return null;}public boolean coated(long id,int x,int y,int z,long tick){coatingChecks++;return false;}
}""",
"SealLoad": SEAL_STUB,
"javax/annotation/Nullable": "package javax.annotation;public @interface Nullable {}",
"org/jetbrains/annotations/Nullable": "package org.jetbrains.annotations;public @interface Nullable {}",
"Player": r"""package net.minecraft.world.entity.player;import net.minecraft.world.phys.*;import net.minecraft.core.*;public class Player {
 public Vec3 position(){return Vec3.ZERO;}public BlockPos blockPosition(){return BlockPos.ZERO;}public java.util.UUID getUUID(){return new java.util.UUID(0,1);}
 public void displayClientMessage(Object component,boolean overlay){}public double distanceToSqr(double x,double y,double z){return x*x+y*y+z*z;}
}""",
"ServerPlayer": "package net.minecraft.server.level;public class ServerPlayer extends net.minecraft.world.entity.player.Player {}",
"FakePlayer": "package net.minecraftforge.common.util;public final class FakePlayer extends net.minecraft.server.level.ServerPlayer {}",
"PlayerList": "package net.minecraft.server.players;public final class PlayerList {public net.minecraft.server.level.ServerPlayer getPlayer(java.util.UUID id){return null;}}",
"BlockEntity": r"""package net.minecraft.world.level.block.entity;import net.minecraft.core.*;import net.minecraft.world.level.*;import net.minecraft.nbt.*;
public class BlockEntity {protected Level level;protected BlockPos worldPosition;public int changed;
 public BlockEntity(Object type,BlockPos pos,Object state){worldPosition=pos;}public void setLevel(Level l){level=l;}public void setChanged(){changed++;}public void setRemoved(){}
 protected void saveAdditional(CompoundTag tag){}public void load(CompoundTag tag){}
}""",
"RadarAddonMod": "package com.yourname.radaraddon;public final class RadarAddonMod {public static final Holder AI_GROUND_EW_BE=new Holder();public static final class Holder {public Object get(){return this;}}}",
"Component": "package net.minecraft.network.chat;public final class Component {public static Component literal(String s){return new Component();}}",
"CompoundTag": r"""package net.minecraft.nbt;import java.util.*;public final class CompoundTag {private final Map<String,Long> values=new HashMap<>();
 public void putInt(String k,int v){values.put(k,(long)v);}public int getInt(String k){return values.getOrDefault(k,0L).intValue();}
 public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){return values.getOrDefault(k,0L);}
}""",
"Mth": "package net.minecraft.util;public final class Mth {public static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}}",
"AiCombatMass": "package com.yourname.radaraddon.munitions;public final class AiCombatMass {public static boolean isTaovAi(long id){return id==77;}}",
"ExistingBlockEntities": r"""package com.yourname.radaraddon.world;import java.util.*;import net.minecraft.world.level.block.entity.*;import net.minecraft.server.level.*;import net.minecraft.core.*;
public final class ExistingBlockEntities {public static final Map<Long,BlockEntity> DATA=new HashMap<>();public static int gets;
 public static BlockEntity get(ServerLevel sl,BlockPos pos){gets++;return sl.hasChunkAt(pos)?DATA.get(pos.asLong()):null;}
}""",
}


PROBE = r"""
import com.yourname.radaraddon.*;import com.yourname.radaraddon.radar.*;import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.ew.*;import net.minecraft.server.level.*;
import net.minecraft.world.phys.*;import net.minecraft.core.*;import java.util.*;
public final class SourcePipelineProbe {
 static int checks;static void ok(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
 static void near(double a,double b,String name){ok(Math.abs(a-b)<1e-8,name+" "+a+" != "+b);}
 static void advance(ServerLevel sl,long tick){sl.tick=tick;sl.server.tick=(int)tick;}
 static RadarQuery q(ServerLevel sl){RadarQuery q=new RadarQuery();q.worldTick=sl.tick;q.ownId=999;q.ox=0;q.oy=63;q.oz=0;
  q.headingDeg=0;q.halfAzDeg=10;q.halfElDeg=6;q.elBelowDeg=6;q.elPattern=RadarQuery.EL_PENCIL;
  q.lambda=.03;q.referenceRangeM=10000;q.procGain=900;q.multiPrf=true;q.jamAirPlatform=true;return q;}
 static long modelCount(List<SensorJamSource> sources,int model){return sources.stream().filter(s->s.receiverModel==model).count();}
 static void sourceCases(ServerLevel sl){
  JammingRegistry.BEAMS.clear();GroundEwIndex.DATA.clear();EwPodIndex.STATES.clear();
  // The old source has zero power from the old high-speed effectiveness curve and a 480m beam.
  EwJamSpot old=new EwJamSpot(77,0,63,0,480,0,sl.tick+30,10000,63,0,12,480);
  JammingRegistry.BEAMS.add(old);EwShipState pod=new EwShipState();pod.shipId=77;pod.fe=100;pod.mode=EwMode.EA;
  pod.beamLive=true;pod.updatedTick=sl.tick;pod.effect=0;EwPodIndex.STATES.put(77L,pod);
  List<SensorJamSource> on=SensorPlatform.collectJams(sl);ok(modelCount(on,SensorJamSource.MODEL_UNIFIED)==1,"powered_solved_pod_has_unified_source");
  ok(modelCount(on,SensorJamSource.MODEL_LEGACY)==1,"old_pod_source_preserved_separately");
  RadarQuery q=q(sl);SensorSnapshot snap=new SensorSnapshot(1,1,1,1,sl.tick,123,63,new SensorBody[0],SensorHeightGrid.empty(63),on.toArray(new SensorJamSource[0]));
  near(RadarNoiseModel.noise(snap,q),2.8,"real_source_at_10km_not_480m_or_speed_gated");
  q.ox=2000;near(RadarNoiseModel.noise(snap,q),2.8*Math.pow(10000.0/8000.0,2),"same_source_recomputed_for_second_receiver_origin");q.ox=0;
  q.referenceRangeM=0;RadarJamVerdict legacy=RadarKernel.jamVerdict(on.toArray(new SensorJamSource[0]),q);
  ok(!legacy.inBeam&&legacy.strength==0,"new_long_range_source_not_leaked_to_legacy_receiver");
  q.peakPower=.35;q.gain=18;q.maxRange=8000;q.trace=new RadarDetectionTrace(42);
  SensorBody target=new SensorBody(42,1000,63,0,80,0,0,12,4,12,sl.tick,null,false,false,false,"probe");
  RadarKernel.query(new SensorSnapshot(1,1,1,1,sl.tick,123,63,new SensorBody[]{target},SensorHeightGrid.empty(63),new SensorJamSource[0]),q);
  double clearSnr=q.trace.snr;
  RadarKernel.query(new SensorSnapshot(1,1,1,1,sl.tick,123,63,new SensorBody[]{target},SensorHeightGrid.empty(63),on.toArray(new SensorJamSource[0])),q);
  near(q.trace.snr,clearSnr,"long_range_unified_source_cannot_change_legacy_signal_equation");
  q.referenceRangeM=10000;q.lambda=.3;near(RadarNoiseModel.noise(snap,q),0,"pod_frequency_window_enforced");
  pod.fe=0;List<SensorJamSource> off=SensorPlatform.collectJams(sl);ok(modelCount(off,SensorJamSource.MODEL_UNIFIED)==0,"power_off_cannot_reuse_lingering_victim_spot");
  pod.fe=100;pod.updatedTick=sl.tick-3;ok(modelCount(SensorPlatform.collectJams(sl),SensorJamSource.MODEL_UNIFIED)==0,"stale_pod_is_not_active_source");
  pod.updatedTick=sl.tick;pod.mode=EwMode.EP;ok(modelCount(SensorPlatform.collectJams(sl),SensorJamSource.MODEL_UNIFIED)==0,"deception_not_merged_into_noise_power");
  pod.mode=EwMode.EA;pod.beamLive=false;ok(modelCount(SensorPlatform.collectJams(sl),SensorJamSource.MODEL_UNIFIED)==0,"unsolved_unpointed_pod_does_not_emit_beam");
  JammingRegistry.BEAMS.clear();GroundEwIndex.DATA.add(new GroundEwSpot(new BlockPos(10000,63,0),new Vec3(10000,63,0),7,0));
  List<SensorJamSource> ground=SensorPlatform.collectJams(sl);q=q(sl);
  snap=new SensorSnapshot(1,1,1,1,sl.tick,123,63,new SensorBody[0],SensorHeightGrid.empty(63),ground.toArray(new SensorJamSource[0]));
  near(RadarNoiseModel.noise(snap,q),3.2,"ground_station_has_separate_unified_propagation");
  q.jamOwnIff=7;near(RadarNoiseModel.noise(snap,q),0,"ground_iff_exemption_preserved");GroundEwIndex.DATA.clear();
 }
 static int bits(byte[] bytes){int n=0;for(byte b:bytes)n+=Integer.bitCount(b&255);return n;}
 static void aiSourceCases(ServerLevel sl)throws Exception{
  AiGroundEwIndex.clearDimension(sl.dimension());advance(sl,3000);VsShipCache.worldOffsetX=-990000;
  BlockPos yard=new BlockPos(1000000,63,0);var state=new net.minecraft.world.level.block.state.BlockState(true);
  var station=new com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity(yard,state);station.setLevel(sl);
  com.yourname.radaraddon.world.ExistingBlockEntities.DATA.put(yard.asLong(),station);
  com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity.tick(sl,yard,state,station);
  ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"idle_ai_station_has_no_noise");
  AiGroundEwSpot compatibility=new AiGroundEwSpot(yard,new Vec3(10000,63,0),77);
  ok(!compatibility.noiseActive&&compatibility.updatedTick==Long.MIN_VALUE,"old_station_spot_constructor_compatible");
  AiGroundEwIndex.markJam(sl,888,null,400);ok(AiGroundEwIndex.isJammed(sl,888,null),"legacy_victim_timer_still_supported");
  ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"victim_timer_cannot_create_physical_jammer");
  AiGroundEwIndex.activateNoiseForLock(sl,999,77);
  ok(AiGroundEwIndex.noiseSources(sl).size()==1,"actual_station_trigger_publishes_source");
  ok(!AiGroundEwIndex.isJammed(sl,999,null),"unified_trigger_does_not_write_victim_blind");
  near(AiGroundEwIndex.noiseSources(sl).get(0).world.x,10000,"station_source_uses_transformed_world_position");
  var sources=SensorPlatform.collectJams(sl);ok(modelCount(sources,SensorJamSource.MODEL_UNIFIED)==1&&modelCount(sources,SensorJamSource.MODEL_LEGACY)==0,"ai_station_not_double_counted_as_legacy_noise");
  RadarQuery q=q(sl);SensorSnapshot snap=new SensorSnapshot(1,1,1,1,sl.tick,123,63,new SensorBody[0],SensorHeightGrid.empty(63),sources.toArray(new SensorJamSource[0]));
  near(RadarNoiseModel.noise(snap,q),3.2,"ai_station_real_range_10km");q.ox=5000;
  near(RadarNoiseModel.noise(snap,q),12.8,"ai_station_jammer_distance_recomputed_for_receiver");
  advance(sl,3003);ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"unupdated_station_expires_after_two_ticks");
  for(int i=1;i<=400;i++){advance(sl,3003+i);com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity.tick(sl,yard,state,station);}
  ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"emission_ends_after_real_400_tick_lifecycle");
  AiGroundEwIndex.activateNoiseForLock(sl,999,77);ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"cooling_station_cannot_restart_on_repeated_capture");
  var save=station.getClass().getDeclaredMethod("saveAdditional",net.minecraft.nbt.CompoundTag.class);save.setAccessible(true);
  var tag=new net.minecraft.nbt.CompoundTag();save.invoke(station,tag);
  ok(tag.getInt("jamLeft")==0&&tag.getInt("coolLeft")==6000,"original_20second_300second_lifecycle_preserved");
  for(int i=1;i<=6000;i++){advance(sl,3403+i);com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity.tick(sl,yard,state,station);}
  AiGroundEwIndex.activateNoiseForLock(sl,999,77);ok(AiGroundEwIndex.noiseSources(sl).size()==1,"station_can_emit_after_cooldown");
  station.setRemoved();ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"removed_station_emits_nothing");
  var oldStation=new com.yourname.radaraddon.block.entity.AiGroundEwBlockEntity(yard,state);oldStation.setLevel(sl);
  ok(oldStation.triggerJam(sl,998,null)&&AiGroundEwIndex.isJammed(sl,998,null),"legacy_scripted_trigger_preserved");
  AiGroundEwIndex.clearDimension(sl.dimension());ok(AiGroundEwIndex.noiseSources(sl).isEmpty(),"unloaded_dimension_drops_physical_source");
  VsShipCache.worldOffsetX=0;
 }
 static void structureCases(ServerLevel sl)throws Exception{
  SensorPlatform.clearDimension(sl.dimension());VsShipCache.DATA.clear();VS2ReflectionHelper.BOXES.clear();
  VS2ReflectionHelper.BOXES.put(42L,new AABB(0,0,0,24,4,6));sl.solid=true;sl.solidXMax=Integer.MAX_VALUE;sl.chunks=true;
  EchoBake.interest(42,"probe:world",200);int maxReads=0,maxChecks=0;
  for(int tick=200;tick<400&&!EchoRingCache.has(42);tick++){
   advance(sl,tick);int read=sl.reads,coats=RamCoatLedger.coatingChecks;EchoBake.tick(sl);
   maxReads=Math.max(maxReads,sl.reads-read);maxChecks=Math.max(maxChecks,RamCoatLedger.coatingChecks-coats);
  }
  EchoRing original=EchoRingCache.get(42);ok(original!=null&&original.complete&&!original.radar,"ordinary_uncoated_interest_reaches_real_baker");
  ok(maxReads<=24*8&&maxChecks<=24*8,"background_structural_fill_budget_retained");int initialHash=original.volumeHash;
  ok(maxChecks==0,"uncoated_background_structure_skips_coating_cube_scan");
  sl.solidXMax=8;EchoBake.interest(42,"probe:world",sl.server.tick);
  for(int tick=400;tick<800;tick++){advance(sl,tick);EchoBake.tick(sl);}
  ok(EchoRingCache.get(42).volumeHash!=initialHash,"same_aabb_damage_rebakes_structural_hash");
  var grid=EchoBake.class.getDeclaredMethod("gridOf",AABB.class);grid.setAccessible(true);
  for(double extent:new double[]{12,200,2000,20000}){
   int[] g=(int[])grid.invoke(null,new AABB(0,0,0,extent,100,extent*.6));
   ok((long)g[4]*g[5]*g[6]<=EchoVolume.CAP,"large_hull_coarsens_within_cell_budget_"+extent);
   ok(g[4]*(long)g[3]>=extent&&g[5]*(long)g[3]>=100&&g[6]*(long)g[3]>=extent*.6,"large_hull_not_cropped_"+extent);
  }
  EchoBake.clearDimension("probe:world");VS2ReflectionHelper.BOXES.put(99L,new AABB(0,0,0,16,4,8));
  sl.chunks=false;EchoBake.interest(99,"probe:world",800);int reads=sl.reads;
  for(int tick=800;tick<850;tick++){advance(sl,tick);EchoBake.tick(sl);}
  ok(sl.reads==reads&&!EchoRingCache.has(99),"unloaded_structure_never_forces_chunk_or_publishes_empty_ring");
  sl.chunks=true;sl.solidXMax=Integer.MAX_VALUE;
  for(int tick=900;tick<920;tick++){advance(sl,tick);ShipEchoProjector.tick(sl,99);}
  var first=ShipEchoProjector.get(99);ok(first.complete()&&first.hasBits(),"actual_projection_job_completes");int before=bits(first.top());
  sl.solidXMax=8;
  for(int tick=1120;tick<1140;tick++){advance(sl,tick);ShipEchoProjector.tick(sl,99);}
  var damaged=ShipEchoProjector.get(99);ok(damaged.complete()&&bits(damaged.top())<before,"same_aabb_projection_refreshes_without_dirty_event");
  ShipEchoProjector.clear(99);sl.chunks=false;reads=sl.reads;advance(sl,1200);ShipEchoProjector.tick(sl,99);
  ok(sl.reads==reads&&!ShipEchoProjector.get(99).complete(),"projection_does_not_read_unloaded_blocks");
  // Expiring an interest during its current job must not leave an ordinary completed cache behind.
  EchoBake.clearDimension("probe:world");EchoRing retained=new EchoRing();retained.complete=true;retained.radar=false;EchoRingCache.put(123,retained);
  VS2ReflectionHelper.BOXES.put(123L,new AABB(0,0,0,100,100,100));EchoBake.interest(123,"probe:world",1300);
  sl.chunks=true;advance(sl,1300);EchoBake.tick(sl);advance(sl,2501);EchoBake.tick(sl);
  ok(!EchoRingCache.has(123),"expired_current_job_drops_ordinary_cached_ring");
  sl.chunks=true;System.out.println("STRUCTURE maxBlockReadsPerBakeTick="+maxReads+" maxCoatingChecks="+maxChecks+" projectionBits="+before+"->"+bits(damaged.top()));
 }
 static void sharedBodies(ServerLevel sl){
  SensorPlatform.clearDimension(sl.dimension());VS2ReflectionHelper.BOXES.clear();VsShipCache.DATA.clear();
  advance(sl,2001);for(int i=0;i<12;i++)VsShipCache.DATA.add(new VsShipCache.CachedShip(100+i,new Vec3(i*10000,163,0),new Vec3(80,0,0),12,4,12,2000));
  int all=VsShipCache.allCalls;
  SensorPlatform.ingest(sl,new Vec3(0,163,0),2000);SensorSnapshot first=SensorCore.snapshot(SensorPlatform.dimKey(sl));
  SensorPlatform.ingest(sl,new Vec3(110000,163,0),2000);SensorSnapshot second=SensorCore.snapshot(SensorPlatform.dimKey(sl));
  ok(first.bodies.length==12&&second.bodies.length==12,"separated_local_radars_share_all_loaded_bodies");
  ok(first.bodies==second.bodies&&VsShipCache.allCalls==all+1&&VsShipCache.localQueries==0,"one_body_copy_per_dimension_tick");
  ok(second.bodies[0].gameTime==2000,"cache_sample_time_not_rewritten_to_publish_time");
  int terrain=sl.terrainReads,freezes=SeenTerrainAtlas.freezes,publishes=SensorCore.publishes;
  SensorPlatform.ingestShips(sl);SensorPlatform.ingestShips(sl);
  ok(SensorCore.publishes==publishes+1,"end_tick_ingest_is_idempotent");
  ok(sl.terrainReads==terrain&&SeenTerrainAtlas.freezes==freezes,"body_refresh_does_not_sample_or_refreeze_terrain_each_tick");
  advance(sl,2002);SensorPlatform.ingestShips(sl);
  ok(VsShipCache.allCalls==all+2&&SensorCore.snapshot(SensorPlatform.dimKey(sl)).bodies.length==12,"next_tick_body_frame_refreshes_globally");
  SensorPlatform.clearDimension(sl.dimension());SensorPlatform.ingestShips(sl);
  ok(VsShipCache.allCalls==all+3,"dimension_unload_clears_shared_frame");
  System.out.println("SOURCES loadedBodies="+second.bodies.length+" localQueries="+VsShipCache.localQueries+" sharedCopies="+(VsShipCache.allCalls-all));
 }
 public static void main(String[] args)throws Exception{ServerLevel sl=new ServerLevel();sourceCases(sl);aiSourceCases(sl);structureCases(sl);sharedBodies(sl);
  System.out.println("PASS "+checks+" full production source/structure pipeline assertions; explicit MC/VS/storage fixtures, not Forge");}
}
"""


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root",type=Path,default=Path(__file__).resolve().parents[3])
    args=parser.parse_args()
    base=args.root/"src/main/java/com/yourname/radaraddon"
    sources=[base/"sensor"/f"{name}.java" for name in SOURCES]
    sources += [base/path for path in ("radar/SensorPlatform.java","radar/EchoBake.java","vs2/ShipEchoProjector.java",
                                      "JammingEntry.java","ew/EwJamSpot.java","ew/GroundEwSpot.java","ew/EwShipState.java",
                                      "ew/AiGroundEwIndex.java","ew/AiGroundEwSpot.java","block/entity/AiGroundEwBlockEntity.java")]
    with tempfile.TemporaryDirectory(prefix="radar-source-pipeline-") as temporary:
        fixtures=dict(FIXTURES);fixtures["SourcePipelineProbe"]=PROBE
        for name in fixtures:(Path(temporary)/f"{name}.java").parent.mkdir(parents=True,exist_ok=True)
        output=compile_probe(Path(temporary),sources,fixtures)
        print(run(["java","-cp",str(output),"SourcePipelineProbe"]).stdout.strip())


if __name__=="__main__":main()
