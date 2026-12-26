#!/usr/bin/env python3
"""Compile actual terrain/lease sources against small Minecraft/Forge stubs.

This validates conservative traversal, lease bookkeeping and pressure-based prefetch. It does not
validate Forge loading, VS collisions, native terrain generation or game TPS.
No game build/deployment; requires Java 17+ javac/java (JAVA_HOME or PATH).
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

STUBS = {'TerrainHarness.java': 'import com.yourname.radaraddon.munition.terrain.*; import '
                        'com.yourname.radaraddon.vs2.*; import net.minecraft.server.level.*; '
                        'import net.minecraft.world.phys.*; import net.minecraft.world.level.*; '
                        'import net.minecraft.world.level.chunk.*; import java.util.*;\n'
                        'public class TerrainHarness {\n'
                        ' static int cases; static void check(boolean b,String s){if(!b)throw new '
                        'AssertionError(s);cases++;}\n'
                        ' static void load(ServerLevel l,int x,int '
                        'z){l.source.chunks.put(ChunkPos.asLong(x,z),new LevelChunk());}\n'
                        ' static TerrainResult q(ServerLevel l,double x,double z,double y,double '
                        'tx,double tz){return AmmoTerrainProvider.query(l,new Vec3(x,y,z),new '
                        'Vec3(tx,y,tz),0);}\n'
                        ' public static void main(String[] a){\n'
                        ' ServerLevel l=new '
                        'ServerLevel();load(l,0,0);load(l,1,0);l.source.chunks.get(ChunkPos.asLong(1,0)).sections[0].air=false;TerrainResult '
                        'r=q(l,0,0,100,31,0); check(r.exact()&&!r.hasHit(),"loaded '
                        'exact");check(WorldShipRayClip.calls==1,"one exact ray");\n'
                        ' l.source.chunks.remove(ChunkPos.asLong(1,0)); '
                        'r=q(l,0,0,10,31,0);check(r.confidence()==TerrainConfidence.UNKNOWN,"missing '
                        'not air");check(Math.abs(r.knownEnd().x-16)<1e-8,"known '
                        'prefix");check(r.requiredChunks().size()==1&&r.requiredChunks().get(0).x==1,"missing '
                        'chunk");\n'
                        ' WorldShipRayClip.forced=new '
                        'Vec3(5,10,0);r=q(l,0,0,10,31,0);check(r.exact()&&r.hasHit(),"known hit '
                        'before unknown");WorldShipRayClip.forced=null;\n'
                        ' '
                        'r=q(l,0,0,100,31,0);check(r.confidence()==TerrainConfidence.APPROXIMATE,"cached '
                        'empty ceiling '
                        'approximation");l.time=201;r=q(l,0,0,100,31,0);check(r.confidence()==TerrainConfidence.UNKNOWN,"stale '
                        'snapshot unknown");\n'
                        ' ServerLevel corner=new '
                        'ServerLevel();load(corner,0,0);load(corner,1,1);load(corner,0,1);r=q(corner,0,0,10,31,31);check(r.confidence()==TerrainConfidence.UNKNOWN&&r.requiredChunks().get(0).x==1&&r.requiredChunks().get(0).z==0,"corner '
                        'side conservative");\n'
                        ' r=q(new '
                        'ServerLevel(),0,0,10,0,0);check(r.confidence()==TerrainConfidence.UNKNOWN,"zero '
                        'length missing");\n'
                        ' ServerLevel neg=new '
                        'ServerLevel();load(neg,-1,0);load(neg,-2,0);r=q(neg,-1,1,10,-17,1);check(r.exact(),"negative '
                        'traversal");\n'
                        ' r=AmmoTerrainProvider.query(l,new '
                        'Vec3(Double.NaN,0,0),Vec3.ZERO,0);check(r.confidence()==TerrainConfidence.UNKNOWN,"invalid '
                        'rejected");\n'
                        ' ServerLevel leases=new ServerLevel();UUID '
                        'u=UUID.randomUUID(),v=UUID.randomUUID();ChunkPos p=new '
                        'ChunkPos(0,0);AmmoChunkLeases.request(leases,u,p,LeasePurpose.COLLISION);AmmoChunkLeases.request(leases,v,p,LeasePurpose.COLLISION);check(leases.source.adds==0,"request '
                        'does not '
                        'load");AmmoChunkLeases.tick(leases);check(leases.source.adds==1&&AmmoChunkLeases.active(leases)==1,"shared '
                        'ticket");AmmoChunkLeases.release(leases,u);check(leases.source.removes==0,"first '
                        'owner retains '
                        'ticket");check(AmmoChunkLeases.report(leases).contains("租约票=1"),"lease '
                        'report");AmmoChunkLeases.release(leases,v);check(leases.source.removes==1,"last '
                        'owner removes ticket");\n'
                        ' ServerLevel budget=new ServerLevel();for(int '
                        'i=0;i<10;i++)AmmoChunkLeases.request(budget,u,new '
                        'ChunkPos(i,0),LeasePurpose.COLLISION);AmmoChunkLeases.tick(budget);check(budget.source.adds==8&&AmmoChunkLeases.pending(budget)==2,"add '
                        'budget");AmmoChunkLeases.tick(budget);check(budget.source.adds==8,"one '
                        'pump per '
                        'tick");budget.time=1;AmmoChunkLeases.tick(budget);check(budget.source.adds==10,"queue '
                        'carries '
                        'over");budget.time=40;AmmoChunkLeases.tick(budget);check(AmmoChunkLeases.active(budget)==0&&budget.source.removes==10,"expiry '
                        'drops all");\n'
                        ' ServerLevel cap=new ServerLevel();int accepted=0;for(int '
                        'i=0;i<2300;i++)if(AmmoChunkLeases.request(cap,u,new '
                        'ChunkPos(i,0),LeasePurpose.COLLISION))accepted++;check(accepted==2048,"bounded '
                        'pending");check(AmmoChunkLeases.rejected(cap)==252,"rejection '
                        'counter");for(int t=0;t<72;t++){cap.time=t;for(int '
                        'i=0;i<2048;i++)AmmoChunkLeases.request(cap,u,new '
                        'ChunkPos(i,0),LeasePurpose.COLLISION);AmmoChunkLeases.tick(cap);}check(AmmoChunkLeases.active(cap)==512,"active '
                        'cap");check(AmmoChunkLeases.pending(cap)==1536,"pending cap remains '
                        'finite");AmmoChunkLeases.clear(cap);check(cap.source.removes==512,"unload '
                        'removes active");\n'
                        ' ServerLevel event=new ServerLevel();for(int '
                        't=0;t<24;t++){event.time=t;for(int x=-6;x<=6;x++)for(int '
                        'z=-6;z<=6;z++)AmmoChunkLeases.request(event,u,new '
                        'ChunkPos(x,z),LeasePurpose.EVENT);AmmoChunkLeases.tick(event);}check(AmmoChunkLeases.active(event)==169,"large '
                        'event is admissible");check(!AmmoChunkLeases.ready(event,u),"tickets do '
                        'not imply readiness");for(int x=-6;x<=6;x++)for(int '
                        'z=-6;z<=6;z++)load(event,x,z);check(AmmoChunkLeases.ready(event,u),"event '
                        'ready after all chunks '
                        'loaded");AmmoChunkLeases.release(event,u);check(event.source.removes==169,"event '
                        'release all");\n'
                        ' check(AmmoChunkLeases.eventTicketRadius(96)==6,"blast 96 is one ticket of radius 6");\n'
                        ' ServerLevel idx=new ServerLevel();UUID ownerA=UUID.randomUUID(),ownerB=UUID.randomUUID();for(int i=0;i<80;i++)AmmoChunkLeases.request(idx,ownerB,new ChunkPos(i,2),LeasePurpose.COLLISION);AmmoChunkLeases.request(idx,ownerA,new ChunkPos(0,0),LeasePurpose.EVENT);AmmoChunkLeases.release(idx,ownerA,LeasePurpose.COLLISION);check(AmmoChunkLeases.lastRetainWalks()==0,"collision release skips owners without collision keys");AmmoChunkLeases.request(idx,ownerA,new ChunkPos(3,3),LeasePurpose.COLLISION);AmmoChunkLeases.release(idx,ownerA,LeasePurpose.COLLISION);check(AmmoChunkLeases.lastRetainWalks()<=2,"indexed collision release walks owner keys not the table");AmmoChunkLeases.clear(idx);\n'
                        ' ServerLevel renew=new ServerLevel();UUID job=UUID.randomUUID();com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardCalls=0;'
                        'check(AmmoChunkLeases.request(renew,job,new ChunkPos(5,5),LeasePurpose.EVENT)&&com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardCalls==1,"BLAST-3: a new lease runs the shipyard check");'
                        'for(int i=0;i<5;i++)AmmoChunkLeases.request(renew,job,new ChunkPos(5,5),LeasePurpose.EVENT);check(com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardCalls==1,"BLAST-3: renewing the same lease skips the VS shipyard reflection");'
                        'AmmoChunkLeases.request(renew,UUID.randomUUID(),new ChunkPos(5,5),LeasePurpose.EVENT);check(com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardCalls==1&&AmmoChunkLeases.pending(renew)==1,"BLAST-3: a second owner joins the checked lease");'
                        'AmmoChunkLeases.request(renew,job,new ChunkPos(5,5),LeasePurpose.EVENT,4);check(com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardCalls==2,"BLAST-3: a wider radius is checked again");'
                        'com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyard=true;check(!AmmoChunkLeases.request(renew,job,new ChunkPos(9,9),LeasePurpose.EVENT),"BLAST-3: a chunk touching the shipyard is still refused");'
                        'com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyard=false;AmmoChunkLeases.clear(renew);\n'
                        ' AmmoChunkLeases.clearAll();BaseHeightHarness.run();System.out.println("PASS "+cases+" '
                        'terrain/lease assertions; stubbed Minecraft/Forge, not an integration '
                        'test");\n'
                        ' }\n'
                        '}',
 'com/yourname/radaraddon/RadarAddonMod.java': 'package com.yourname.radaraddon; public class '
                                               'RadarAddonMod {public static final String '
                                               'MOD_ID="radaraddon"; public static final Log LOGGER=new Log(); public static class Log{public void info(String s,Object... args){}}}',
 'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2; '
                                                         'import '
                                                         'net.minecraft.server.level.ServerLevel; '
                                                         'public class VS2ReflectionHelper {public '
                                                         'static boolean '
                                                         'isLiveMinecraftLevel(ServerLevel '
                                                         'l){return true;} public static boolean '
                                                         'chunkRegionTouchesShipyard(ServerLevel '
                                                         'l,int x,int z,int r){shipyardCalls++;return shipyard;} '
                                                         'public static int shipyardCalls; public static boolean shipyard;}',
 'com/yourname/radaraddon/vs2/WorldShipRayClip.java': 'package com.yourname.radaraddon.vs2; import '
                                                      'net.minecraft.world.phys.Vec3; import '
                                                      'net.minecraft.server.level.ServerLevel; '
                                                      'public class WorldShipRayClip {public '
                                                      'static Vec3 forced; public static int '
                                                      'calls; public static WorldShipRayHit '
                                                      'clip(ServerLevel l,Vec3 a,Vec3 b,long '
                                                      'id){calls++; return forced!=null && '
                                                      'a.distanceToSqr(forced)<=a.distanceToSqr(b)?new '
                                                      'WorldShipRayHit(forced,false):null;}}',
 'com/yourname/radaraddon/vs2/WorldShipRayHit.java': 'package com.yourname.radaraddon.vs2; import '
                                                     'net.minecraft.world.phys.Vec3; public record '
                                                     'WorldShipRayHit(Vec3 location, boolean '
                                                     'miss){}',
 'javax/annotation/Nullable.java': 'package javax.annotation; public @interface Nullable {}',
 'net/minecraft/server/MinecraftServer.java': 'package net.minecraft.server; public class '
                                              'MinecraftServer {public boolean isRunning(){return true;} public boolean isDedicatedServer(){return false;} '
                                              'public MinecraftServer getPlayerList(){return this;} '
                                              'public java.util.List<net.minecraft.server.level.ServerPlayer> getPlayers(){return java.util.List.of();} '
                                              'public boolean '
                                              'isSameThread(){return true;}}',
 'net/minecraft/server/level/ServerChunkCache.java': 'package net.minecraft.server.level; import '
                                                     'java.util.*; import '
                                                     'net.minecraft.world.level.ChunkPos; import '
                                                     'net.minecraft.world.level.chunk.LevelChunk; '
                                                     'public class ServerChunkCache {public '
                                                     'Map<Long,LevelChunk> chunks=new HashMap<>(); '
                                                     'public int adds,removes; public '
                                                     'net.minecraft.world.level.chunk.ChunkGenerator generator; public '
                                                     'net.minecraft.world.level.levelgen.RandomState random=new '
                                                     'net.minecraft.world.level.levelgen.RandomState(); public LevelChunk '
                                                     'getChunkNow(int x,int z){net.minecraft.server.level.ServerLevel.touch();return '
                                                     'chunks.get(ChunkPos.asLong(x,z));} public '
                                                     'net.minecraft.world.level.chunk.ChunkGenerator getGenerator(){return generator;} public '
                                                     'net.minecraft.world.level.levelgen.RandomState randomState(){return random;} public '
                                                     '<T> void addRegionTicket(TicketType<T> '
                                                     't,ChunkPos c,int r,T k,boolean f){adds++;} '
                                                     'public <T> void '
                                                     'removeRegionTicket(TicketType<T> t,ChunkPos '
                                                     'c,int r,T k,boolean f){removes++;}}',
 'net/minecraft/server/level/ServerLevel.java': 'package net.minecraft.server.level; public class '
                                                'ServerLevel extends net.minecraft.world.level.Level {public Object dimension(){touch();return OVERWORLD;} '
                                                'public static int workerTouches; public static void touch(){if(Thread.currentThread().getName().startsWith("radaraddon-base-height"))workerTouches++;} '
                                                'public long time; public long seed=1L; public '
                                                'ServerChunkCache source=new ServerChunkCache(); '
                                                'public net.minecraft.server.MinecraftServer '
                                                'server=new '
                                                'net.minecraft.server.MinecraftServer(); public '
                                                'long getSeed(){touch();return seed;} public int getSeaLevel(){touch();return 63;} public '
                                                'long getGameTime(){touch();return time;} public int '
                                                'getMinBuildHeight(){touch();return 0;} public int getHeight(){touch();return 384;} public '
                                                'ServerChunkCache getChunkSource(){touch();return source;} '
                                                'public net.minecraft.server.MinecraftServer '
                                                'getServer(){touch();return server;} public java.util.List<ServerPlayer> players(){return java.util.List.of();}}',
 'net/minecraft/server/level/TicketType.java': 'package net.minecraft.server.level; import '
                                               'java.util.Comparator; public class TicketType<T> '
                                               '{public static <T> TicketType<T> create(String '
                                               's,Comparator<T> c,int timeout){return new '
                                               'TicketType<>();}}',
 'net/minecraft/world/level/ChunkPos.java': 'package net.minecraft.world.level; public class '
                                            'ChunkPos {public final int x,z; public ChunkPos(int '
                                            'x,int z){this.x=x;this.z=z;} public ChunkPos(long '
                                            'p){x=(int)p;z=(int)(p>>>32);} public long '
                                            'toLong(){return asLong(x,z);} public static long '
                                            'asLong(int x,int z){return '
                                            '(x&0xffffffffL)|((long)z<<32);} }',
 'net/minecraft/world/level/chunk/LevelChunk.java': 'package net.minecraft.world.level.chunk; '
                                                    'public class LevelChunk {public '
                                                    'LevelChunkSection[] sections={new '
                                                    'LevelChunkSection()}; public '
                                                    'LevelChunkSection[] getSections(){return '
                                                    'sections;} }',
 'net/minecraft/world/level/chunk/LevelChunkSection.java': 'package '
                                                           'net.minecraft.world.level.chunk; '
                                                           'public class LevelChunkSection {public '
                                                           'boolean air=true; public boolean '
                                                           'hasOnlyAir(){return air;} }',
 'net/minecraft/world/phys/Vec3.java': 'package net.minecraft.world.phys; public class Vec3 { '
                                       'public final double x,y,z; public static final Vec3 '
                                       'ZERO=new Vec3(0,0,0); public Vec3(double x,double y,double '
                                       'z){this.x=x;this.y=y;this.z=z;} public Vec3 lerp(Vec3 '
                                       'b,double t){return new '
                                       'Vec3(x+(b.x-x)*t,y+(b.y-y)*t,z+(b.z-z)*t);} public double '
                                       'distanceToSqr(Vec3 b){return '
                                       '(x-b.x)*(x-b.x)+(y-b.y)*(y-b.y)+(z-b.z)*(z-b.z);} }',
 'net/minecraftforge/event/TickEvent.java': 'package net.minecraftforge.event; public class '
                                            'TickEvent {public enum Phase {START,END} public '
                                            'static class ServerTickEvent {public Phase phase=Phase.END; '
                                            'final net.minecraft.server.MinecraftServer server=new net.minecraft.server.MinecraftServer(); '
                                            'public net.minecraft.server.MinecraftServer getServer(){return server;}} '
                                            'public static class LevelTickEvent {public Phase phase; '
                                            'public Object level;}}',
 'net/minecraftforge/event/entity/player/PlayerEvent.java': 'package '
                                                            'net.minecraftforge.event.entity.player; '
                                                            'public class PlayerEvent {public '
                                                            'static class PlayerLoggedOutEvent '
                                                            '{public DummyEntity '
                                                            'getEntity(){return new '
                                                            'DummyEntity();}} public static class '
                                                            'DummyEntity {public java.util.UUID '
                                                            'getUUID(){return '
                                                            'java.util.UUID.randomUUID();}}}',
 'net/minecraftforge/event/level/LevelEvent.java': 'package net.minecraftforge.event.level; public '
                                                   'class LevelEvent {public static class Unload '
                                                   '{public Object getLevel(){return null;}}}',
 'net/minecraftforge/event/server/ServerStoppedEvent.java': 'package '
                                                            'net.minecraftforge.event.server; '
                                                            'public class ServerStoppedEvent {}',
 'net/minecraftforge/eventbus/api/SubscribeEvent.java': 'package net.minecraftforge.eventbus.api; '
                                                        'public @interface SubscribeEvent {}',
 'net/minecraftforge/fml/common/Mod.java': 'package net.minecraftforge.fml.common; public '
                                           '@interface Mod {public @interface EventBusSubscriber '
                                           '{enum Bus {FORGE} String modid(); Bus bus() default Bus.FORGE;}}',
 'net/minecraft/core/Holder.java': '''package net.minecraft.core;
public class Holder<T> {
    public static final class Reference<T> extends Holder<T> {
        public Reference(T value) { super(value); }
        public net.minecraft.resources.ResourceKey<T> key(){return new net.minecraft.resources.ResourceKey<T>(id);}
    }
    public String id = "minecraft:overworld";
    private final T value;
    public Holder(T value) { this.value = value; }
    public T value() { return value; }
    public java.util.Optional<net.minecraft.resources.ResourceKey<T>> unwrapKey() {
        if (id == null) return java.util.Optional.empty();
        return java.util.Optional.of(new net.minecraft.resources.ResourceKey<T>(id));
    }
}
''',
 'net/minecraft/resources/ResourceKey.java': '''package net.minecraft.resources;
public final class ResourceKey<T> {
    private final String id;
    public ResourceKey(String id) { this.id = id; }
    public ResourceLocation location() { return new ResourceLocation(id); }
}
''',
 'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public final class ResourceLocation {
    private final String id;
    public ResourceLocation(String id) { this.id = id; }
    public String getNamespace() { return id.split(":")[0]; }
    public String getPath() { return id.split(":")[1]; }
    public int hashCode() { return id.hashCode(); }
    public String toString() { return id; }
}
''',
 'net/minecraft/world/level/LevelHeightAccessor.java': '''package net.minecraft.world.level;
public interface LevelHeightAccessor {
    int getHeight();
    int getMinBuildHeight();
    static LevelHeightAccessor create(int min, int height) { return new Simple(min, height); }
    final class Simple implements LevelHeightAccessor {
        private final int min, height;
        Simple(int min, int height) { this.min = min; this.height = height; }
        public int getHeight() { return height; }
        public int getMinBuildHeight() { return min; }
    }
}
''',
 'net/minecraft/world/level/chunk/ChunkGenerator.java': '''package net.minecraft.world.level.chunk;
public class ChunkGenerator {}
''',
 'net/minecraft/world/level/levelgen/Heightmap.java': '''package net.minecraft.world.level.levelgen;
public class Heightmap { public enum Types { WORLD_SURFACE_WG, OCEAN_FLOOR_WG } }
''',
 'net/minecraft/world/level/levelgen/DensityFunction.java': '''package net.minecraft.world.level.levelgen;
public interface DensityFunction {
    DensityFunction mapAll(Visitor visitor);
    interface Visitor { DensityFunction apply(DensityFunction function); }
}
''',
 'net/minecraft/world/level/levelgen/DensityFunctions.java': '''package net.minecraft.world.level.levelgen;
public class DensityFunctions {
    public static class Constant implements DensityFunction {
        public DensityFunction mapAll(Visitor visitor) { return visitor.apply(this); }
    }
}
''',
 'net/minecraft/world/level/levelgen/NoiseRouter.java': '''package net.minecraft.world.level.levelgen;
public class NoiseRouter {
    public DensityFunction fn = new DensityFunctions.Constant();
    public DensityFunction barrierNoise() { return fn; }
    public DensityFunction fluidLevelFloodednessNoise() { return fn; }
    public DensityFunction fluidLevelSpreadNoise() { return fn; }
    public DensityFunction lavaNoise() { return fn; }
    public DensityFunction temperature() { return fn; }
    public DensityFunction vegetation() { return fn; }
    public DensityFunction continents() { return fn; }
    public DensityFunction erosion() { return fn; }
    public DensityFunction depth() { return fn; }
    public DensityFunction ridges() { return fn; }
    public DensityFunction initialDensityWithoutJaggedness() { return fn; }
    public DensityFunction finalDensity() { return fn; }
    public DensityFunction veinToggle() { return fn; }
    public DensityFunction veinRidged() { return fn; }
    public DensityFunction veinGap() { return fn; }
}
''',
 'net/minecraft/world/level/levelgen/RandomState.java': '''package net.minecraft.world.level.levelgen;
public class RandomState {
    public NoiseRouter router = new NoiseRouter();
    public NoiseRouter router() { return router; }
}
''',
 'net/minecraft/world/level/levelgen/NoiseSettings.java': '''package net.minecraft.world.level.levelgen;
public class NoiseSettings {
    public int minY() { return -64; }
    public int height() { return 384; }
}
''',
 'net/minecraft/world/level/levelgen/NoiseGeneratorSettings.java': '''package net.minecraft.world.level.levelgen;
public class NoiseGeneratorSettings {
    public int sea = 63;
    public int calls, fixed=40;
    public boolean boom;
    public int minX=Integer.MAX_VALUE,maxX=Integer.MIN_VALUE,minZ=Integer.MAX_VALUE,maxZ=Integer.MIN_VALUE;
    public final NoiseSettings noise = new NoiseSettings();
    public int seaLevel() { return sea; }
    public NoiseSettings noiseSettings() { return noise; }
}
''',
 'net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.java': '''package net.minecraft.world.level.levelgen;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
public class NoiseBasedChunkGenerator extends ChunkGenerator {
    public static volatile boolean hold;
    public int calls;
    public int fixed = 40;
    public boolean boom;
    public int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
    public final NoiseGeneratorSettings settings;
    public final Holder<NoiseGeneratorSettings> holder;
    public NoiseBasedChunkGenerator(){settings=new NoiseGeneratorSettings();holder=new Holder<>(settings);}
    public NoiseBasedChunkGenerator(net.minecraft.world.level.biome.BiomeSource b,Holder<NoiseGeneratorSettings> h){settings=h.value();holder=h;}
    public net.minecraft.world.level.biome.BiomeSource getBiomeSource(){return new net.minecraft.world.level.biome.BiomeSource();}
    public Holder<NoiseGeneratorSettings> generatorSettings() { return holder; }
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState random) {
        while (hold && Thread.currentThread().getName().startsWith("radaraddon-base-height")) {
            try { Thread.sleep(1); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
        }
        calls++;settings.calls++;
        if (settings.boom) throw new IllegalStateException("height failed");
        if (x < settings.minX) settings.minX = x;
        if (x > settings.maxX) settings.maxX = x;
        if (z < settings.minZ) settings.minZ = z;
        if (z > settings.maxZ) settings.maxZ = z;
        int originX = x >> 4 << 4;
        int originZ = z >> 4 << 4;
        return (x == originX + 15 && z == originZ + 15) ? settings.fixed + 9 : settings.fixed;
    }
}
''',
 'BaseHeightHarness.java': r'''import com.yourname.radaraddon.munition.terrain.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.phys.Vec3;

import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.world.TerrainPacing;
import net.minecraftforge.event.TickEvent;

public class BaseHeightHarness {
    static void run() {
        try {
            body();
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AssertionError(ex);
        } finally {
            NoiseBasedChunkGenerator.hold = false;
            AmmoBaseHeightService.setEnabled(false);
            AmmoBaseHeightService.discardAll();
        }
    }

    static void body() throws Exception {
        TerrainHarness.check(!AmmoBaseHeightService.enabled(), "base height default off");
        ServerLevel disabled = noise();
        TerrainHarness.check(!AmmoBaseHeightService.offer(disabled, 0, 0), "disabled offer");
        TerrainHarness.check(AmmoBaseHeightService.prefetch(disabled, new Vec3(0, 100, 0), new Vec3(16, 0, 0)) == 0, "disabled prefetch");
        TerrainHarness.check(AmmoBaseHeightService.lookup(disabled, 0, 0) == null, "disabled lookup");
        TerrainHarness.check(AmmoBaseHeightService.workers() == 0, "workers stay down while disabled");
        TerrainHarness.check(AmmoBaseHeightService.confidence(disabled, 0, 0) == TerrainConfidence.UNKNOWN, "disabled confidence stays unknown");
        for (String name : new String[]{
                "com.yourname.radaraddon.munition.terrain.AmmoHeightJob",
                "com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightColumn",
                "com.yourname.radaraddon.munition.terrain.AmmoHeightSample",
                "com.yourname.radaraddon.munition.terrain.AmmoHeightCapture",
                "com.yourname.radaraddon.munition.terrain.AmmoHeightWorker",
                "com.yourname.radaraddon.munition.terrain.AmmoHeightDimension"}) {
            Class<?> type = Class.forName(name);
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                TerrainHarness.check(!ServerLevel.class.isAssignableFrom(field.getType()), "no level in " + type.getSimpleName());
            }
        }

        AmmoBaseHeightService.setEnabled(true);
        TerrainHarness.check(AmmoBaseHeightService.workers() == 2, "two workers");
        ServerLevel bare = new ServerLevel();
        TerrainHarness.check(!AmmoBaseHeightService.offer(bare, 0, 0), "null generator rejected");
        TerrainHarness.check(AmmoBaseHeightService.unsupported(bare) >= 1, "null generator counted");
        ServerLevel flat = new ServerLevel();
        flat.source.generator = new ChunkGenerator();
        TerrainHarness.check(!AmmoBaseHeightService.offer(flat, 0, 0), "flat generator rejected");
        ServerLevel modded = new ServerLevel();
        modded.source.generator = new ModNoise();
        TerrainHarness.check(!AmmoBaseHeightService.offer(modded, 0, 0), "subclass generator rejected");
        TerrainHarness.check(((NoiseBasedChunkGenerator) modded.source.generator).calls == 0, "subclass did not sample");
        ServerLevel foreign = noise();
        ((NoiseBasedChunkGenerator) foreign.source.generator).holder.id = "modpack:hills";
        TerrainHarness.check(!AmmoBaseHeightService.offer(foreign, 0, 0), "unlisted settings rejected");
        ServerLevel custom = noise();
        custom.source.random.router.fn = new CustomDensity();
        TerrainHarness.check(!AmmoBaseHeightService.offer(custom, 0, 0), "custom density rejected");
        TerrainHarness.check(((NoiseBasedChunkGenerator) custom.source.generator).calls == 0, "custom density did not sample");
        ServerLevel brokenRouter = noise();
        brokenRouter.source.random.router.fn = new ThrowingDensity();
        TerrainHarness.check(!AmmoBaseHeightService.offer(brokenRouter, 0, 0), "density failure stays unsupported");

        NoiseBasedChunkGenerator.hold = true;
        ServerLevel dup = noise();
        NoiseBasedChunkGenerator dupGen = (NoiseBasedChunkGenerator) dup.source.generator;
        int merged = 0;
        for (int i = 0; i < 30; i++) if (AmmoBaseHeightService.offer(dup, 4, 4)) merged++;
        TerrainHarness.check(merged == 30, "duplicate keys are not rejected");
        TerrainHarness.check(AmmoBaseHeightService.pending(dup) == 1, "duplicate occupies one slot");
        TerrainHarness.check(dupGen.calls == 0, "held workers do not sample");
        NoiseBasedChunkGenerator.hold = false;
        AmmoHeightSample sampled = awaitSample(dup, 4, 4);
        awaitIdle();
        TerrainHarness.check(sampled != null, "sample arrived");
        TerrainHarness.check(AmmoBaseHeightService.confidence(dup, 4, 4) == TerrainConfidence.APPROXIMATE, "sample is approximate");
        TerrainHarness.check(sampled.maxHeight() == 49, "sample keeps the max column");
        TerrainHarness.check(dupGen.calls == 0 && dupGen.settings.calls == 81, "one 9x9 pass");
        for (int repeat = 0; repeat < 100; repeat++) AmmoBaseHeightService.offer(dup, 4, 4);
        awaitIdle();
        TerrainHarness.check(dupGen.calls == 0 && dupGen.settings.calls == 81, "100 cached requests do not resample");
        TerrainHarness.check(AmmoBaseHeightService.cached(dup) == 1, "cache hits do not append entries");
        TerrainHarness.check(dupGen.settings.minX >= 64 && dupGen.settings.maxX <= 79 && dupGen.settings.minZ >= 64 && dupGen.settings.maxZ <= 79, "samples stay inside the chunk");
        AmmoBaseHeightService.setChunkFreeEnabled(true);
        com.yourname.radaraddon.world.ChunkDemand.fresh = true;
        double top = sampled.maxHeight();
        TerrainResult touch = AmmoTerrainProvider.queryChunkFree(dup,
                new Vec3(65,top+3,65),new Vec3(65,top-3,65),0,false,java.util.List.of());
        TerrainHarness.check(touch.waitReason()==TerrainWaitReason.UNGENERATED_SURFACE && !touch.exact()
                && !touch.hasHit() && touch.knownEnd().y==top, "ungenerated cosmetic contact at sampled surface");
        TerrainResult clear = AmmoTerrainProvider.queryChunkFree(dup,
                new Vec3(65,top+6,65),new Vec3(66,top+5,65),0,false,java.util.List.of());
        TerrainHarness.check(!clear.exact() && clear.waitReason()==TerrainWaitReason.NONE
                && clear.knownEnd().x==66,"ungenerated high flight continues");
        com.yourname.radaraddon.world.ChunkDemand.fresh = false;
        AmmoBaseHeightService.setChunkFreeEnabled(false);
        long generation = sampled.generation();

        dup.seed = dup.seed + 17;
        AmmoBaseHeightService.prepare(dup);
        TerrainHarness.check(AmmoBaseHeightService.lookup(dup, 4, 4) == null, "config change drops the old sample");
        TerrainHarness.check(AmmoBaseHeightService.offer(dup, 4, 4), "recapture after config change");
        AmmoHeightSample refreshed = awaitSample(dup, 4, 4);
        TerrainHarness.check(refreshed != null && refreshed.generation() > generation, "config change bumps generation");
        awaitIdle();

        // Simulate an old result arriving after a replacement job for the SAME chunk.
        NoiseBasedChunkGenerator.hold = true;
        dup.seed++;
        TerrainHarness.check(AmmoBaseHeightService.offer(dup, 4, 4), "replacement job accepted");
        java.lang.reflect.Method apply = AmmoBaseHeightService.class.getDeclaredMethod("apply", AmmoHeightSample.class);
        apply.setAccessible(true);
        apply.invoke(null, refreshed);
        TerrainHarness.check(AmmoBaseHeightService.pending(dup) == 1, "old result cannot clear new generation pending key");
        NoiseBasedChunkGenerator.hold = false;
        TerrainHarness.check(awaitSample(dup, 4, 4) != null, "new generation completes after stale result");
        awaitIdle();

        dup.source.generator = new NoiseBasedChunkGenerator();
        TerrainHarness.check(AmmoBaseHeightService.lookup(dup, 4, 4) == null, "same-settings generator replacement revokes old sampler");
        AmmoBaseHeightService.offer(dup, 4, 4);
        TerrainHarness.check(awaitSample(dup, 4, 4) != null, "replacement generator publishes its own result");
        awaitIdle();
        TerrainHarness.check(((NoiseBasedChunkGenerator) dup.source.generator).settings.calls == 81 && ((NoiseBasedChunkGenerator) dup.source.generator).calls == 0, "replacement settings sampled only by a detached generator");
        dup.source.generator = new ChunkGenerator();
        TerrainHarness.check(AmmoBaseHeightService.lookup(dup, 4, 4) == null, "unsupported replacement revokes cache without another offer");
        TerrainHarness.check(!AmmoBaseHeightService.offer(dup, 4, 4), "unsupported replacement cannot use old sampler");

        java.lang.reflect.Field queueField = AmmoBaseHeightService.class.getDeclaredField("QUEUE");
        java.lang.reflect.Field resultsField = AmmoBaseHeightService.class.getDeclaredField("RESULTS");
        queueField.setAccessible(true); resultsField.setAccessible(true);
        java.util.concurrent.BlockingQueue<?> jobs = (java.util.concurrent.BlockingQueue<?>) queueField.get(null);
        java.util.concurrent.BlockingQueue<?> results = (java.util.concurrent.BlockingQueue<?>) resultsField.get(null);
        TerrainHarness.check(jobs.size() + jobs.remainingCapacity() == 128, "job queue has a physical cap");
        TerrainHarness.check(results.size() + results.remainingCapacity() == 128, "result queue has a physical cap");
        NoiseBasedChunkGenerator.hold = true;
        ServerLevel priority = noise();
        for (int column = 0; column < 100; column++) AmmoBaseHeightService.offer(priority, column, 0);
        AmmoBaseHeightService.setChunkFreeEnabled(true);
        AmmoBaseHeightService.offerChunkFree(priority, 99, 0);
        TerrainHarness.check(((AmmoHeightJob) jobs.peek()).chunkX() == 99,
                "actual collision column overtakes old flight lookahead without duplicating the job");
        TerrainHarness.check(AmmoBaseHeightService.pending(priority) == 100, "promotion preserves pending accounting");
        AmmoBaseHeightService.discard(priority);
        ServerLevel reserve = noise();
        AmmoBaseHeightService.prefetch(reserve, new Vec3(0, 500, 0), new Vec3(10000, 0, 0));
        TerrainHarness.check(AmmoBaseHeightService.pending(reserve) <= 112, "speculative corridor reserves collision slots");
        TerrainHarness.check(AmmoBaseHeightService.offerChunkFree(reserve, -100, -100), "actual curved trajectory admitted under prefetch pressure");
        TerrainHarness.check(((AmmoHeightJob) jobs.peek()).chunkX() == -100, "new critical column precedes speculative work");
        AmmoBaseHeightService.discard(reserve);
        AmmoBaseHeightService.setChunkFreeEnabled(false);
        NoiseBasedChunkGenerator.hold = false;
        awaitIdle();
        NoiseBasedChunkGenerator.hold = true;
        ServerLevel churn = noise();
        for (int round = 0; round < 20; round++) {
            churn.seed++;
            for (int chunk = 0; chunk < 128; chunk++) AmmoBaseHeightService.offer(churn, chunk, 0);
            TerrainHarness.check(jobs.size() <= 128, "reconfiguration cannot accumulate cancelled jobs");
        }
        AmmoBaseHeightService.discard(churn);
        TerrainHarness.check(jobs.isEmpty(), "unload releases queued sampler references");
        NoiseBasedChunkGenerator.hold = false;
        awaitIdle();

        NoiseBasedChunkGenerator.hold = true;
        ServerLevel stale = noise();
        TerrainHarness.check(AmmoBaseHeightService.offer(stale, 2, 2), "stale job queued");
        AmmoTerrainProvider.clear(stale);
        NoiseBasedChunkGenerator.hold = false;
        awaitIdle();
        TerrainHarness.check(AmmoBaseHeightService.lookup(stale, 2, 2) == null, "cleared dimension does not publish");

        ServerLevel broken = noise();
        ((NoiseBasedChunkGenerator) broken.source.generator).settings.boom = true;
        TerrainHarness.check(AmmoBaseHeightService.offer(broken, 1, 1), "failing column still queues");
        awaitIdle();
        TerrainHarness.check(AmmoBaseHeightService.lookup(broken, 1, 1) == null, "failed sample stays unknown");
        TerrainHarness.check(AmmoBaseHeightService.discarded(broken) >= 1, "failure counted");
        ((NoiseBasedChunkGenerator) broken.source.generator).settings.boom = false;
        TerrainHarness.check(AmmoBaseHeightService.offer(broken, 1, 1), "worker survives a failure");
        TerrainHarness.check(awaitSample(broken, 1, 1) != null, "later sample still arrives");
        awaitIdle();

        NoiseBasedChunkGenerator.hold = true;
        ServerLevel budget = noise();
        int accepted = 0;
        long started = System.nanoTime();
        for (int i = 0; i < 200; i++) if (AmmoBaseHeightService.offer(budget, i, 3)) accepted++;
        TerrainHarness.check(System.nanoTime() - started < 1_000_000_000L, "full queue does not block");
        TerrainHarness.check(accepted == 128, "pending cap");
        TerrainHarness.check(AmmoBaseHeightService.pending(budget) == 128, "pending stays at 128");
        TerrainHarness.check(AmmoBaseHeightService.rejected(budget) >= 72, "overflow counted");
        TerrainHarness.check(((NoiseBasedChunkGenerator) budget.source.generator).calls == 0, "paused queue does not sample");
        NoiseBasedChunkGenerator.hold = false;
        awaitIdle();

        ServerLevel cache = noise();
        int queued = 0;
        long fillDeadline = System.nanoTime() + 20_000_000_000L;
        for (int i = 0; i < 1100 && System.nanoTime() < fillDeadline; ) {
            if (AmmoBaseHeightService.offer(cache, i, 9)) queued = ++i;
            else queuedSleep();
        }
        TerrainHarness.check(queued == 1100, "cache population finished");
        awaitIdle();
        TerrainHarness.check(AmmoBaseHeightService.cached(cache) == 1024, "per dimension cache cap");
        TerrainHarness.check(AmmoBaseHeightService.lookup(cache, 0, 9) == null, "oldest chunk evicted");
        TerrainHarness.check(AmmoBaseHeightService.lookup(cache, 1099, 9) != null, "newest chunk kept");

        NoiseBasedChunkGenerator.hold = true;
        settle();
        ServerLevel.workerTouches = 0;
        ServerLevel look = noise();
        TerrainResult ahead = AmmoTerrainProvider.query(look, new Vec3(0, 120, 0), new Vec3(16, 120, 0), 0L);
        TerrainHarness.check(ahead.confidence() == TerrainConfidence.UNKNOWN, "prefetch does not clear unknown terrain");
        TerrainHarness.check(!ahead.hasHit(), "prefetch does not invent a hit");
        int depth = AmmoBaseHeightService.pending(look);
        TerrainHarness.check(depth > 8 && depth <= 128, "two second lookahead stays bounded: " + depth);
        NoiseBasedChunkGenerator.hold = false;
        awaitIdle();
        TerrainHarness.check(AmmoBaseHeightService.confidence(look, 0, 0) == TerrainConfidence.APPROXIMATE, "lookahead result is approximate");
        checkPredictionPressure();
        TerrainHarness.check(ServerLevel.workerTouches == 0, "workers did not touch the level");
    }

    static void checkPredictionPressure() {
        // Half-chunk start avoids ambiguous endpoint rounding. At 128 blocks/s
        // the normal two seconds span sixteen boundaries, plus the start key.
        Vec3 origin = new Vec3(8, 160, -8);
        Vec3 east = new Vec3(128, 0, 0);
        double[] fractions = {1.0, 0.5, 0.125};
        int[] counts = {17, 9, 3};
        AmmoBaseHeightService.setChunkFreeEnabled(true);
        try {
            for (int tier = 0; tier < counts.length; ++tier) {
                int expected = counts[tier];
                ServerLevel logical = noise(), nativeFlight = noise(), motion = noise();
                AmmoBaseHeightService.prepareChunkFreePass(motion);
                NoiseBasedChunkGenerator.hold = true;
                FlightWorkPressure.onServerStopped(null);
                TerrainPacing.input = tier;
                FlightWorkPressure.onServerTick(new TickEvent.ServerTickEvent());
                TerrainHarness.check(FlightWorkPressure.predictionFraction() == fractions[tier], "tier " + tier + " prediction fraction");
                TerrainHarness.check(AmmoBaseHeightService.prefetch(logical, origin, east) == expected, "logical near prefix");
                TerrainHarness.check(AmmoBaseHeightService.prefetchChunkFree(nativeFlight, origin, east) == expected, "native near prefix");
                TerrainHarness.check(AmmoBaseHeightService.surfaceForMotion(motion,origin,new Vec3(0,0,-6.4)) == null
                        && AmmoBaseHeightService.pending(motion) == expected, "per-tick negative Z prediction stays unknown");
                TerrainHarness.check(AmmoBaseHeightService.prefetch(logical, origin, east) == 0, "duplicate prefix reuses keys");
                TerrainHarness.check(AmmoBaseHeightService.prefetch(logical, new Vec3(29999960,160,0), east) == 0,
                        "validate absolute endpoint before shortening lookahead");
                TerrainHarness.check(AmmoBaseHeightService.offerChunkFree(nativeFlight, 20, -1)
                        && AmmoBaseHeightService.pending(nativeFlight) == expected + 1, "urgent sample unaffected by prediction tier");
                TerrainHarness.check(AmmoBaseHeightService.confidence(logical,0,-1) == TerrainConfidence.UNKNOWN,
                        "pending prefetch still unknown under pressure");
                NoiseBasedChunkGenerator.hold = false;
                awaitIdle();
                TerrainHarness.check(AmmoBaseHeightService.confidence(logical,expected-1,-1) == TerrainConfidence.APPROXIMATE
                        && AmmoBaseHeightService.lookup(logical,expected,-1) == null, "exact extent of eastward prefix");
                TerrainHarness.check(AmmoBaseHeightService.lookupChunkFree(motion,0,-expected) != null
                        && AmmoBaseHeightService.lookupChunkFree(motion,0,-expected-1) == null, "exact extent of negative Z prefix");
                AmmoHeightSample urgent = AmmoBaseHeightService.lookupChunkFree(nativeFlight,20,-1);
                TerrainHarness.check(urgent != null && urgent.maxHeight() == 49, "urgent sample retains full grid edge");
            }
        } finally {
            NoiseBasedChunkGenerator.hold = false;
            TerrainPacing.input = 0;
            FlightWorkPressure.onServerStopped(null);
            AmmoBaseHeightService.setChunkFreeEnabled(false);
        }
        TerrainHarness.check(FlightWorkPressure.predictionFraction() == 1.0, "new session starts with full lookahead");
    }

    static ServerLevel noise() {
        ServerLevel level = new ServerLevel();
        level.source.generator = new NoiseBasedChunkGenerator();
        return level;
    }

    static void settle() {
        try { Thread.sleep(40); }
        catch (InterruptedException ex) { throw new AssertionError(ex); }
    }

    static void queuedSleep() {
        try { Thread.sleep(1); }
        catch (InterruptedException ex) { throw new AssertionError(ex); }
    }

    static void awaitIdle() {
        long deadline = System.nanoTime() + 15_000_000_000L;
        while (System.nanoTime() < deadline && !AmmoBaseHeightService.idle()) {
            AmmoBaseHeightService.drain(null);
            queuedSleep();
        }
        TerrainHarness.check(AmmoBaseHeightService.idle(), "queue drained");
    }

    static AmmoHeightSample awaitSample(ServerLevel level, int x, int z) {
        long deadline = System.nanoTime() + 8_000_000_000L;
        AmmoHeightSample sample = null;
        while (System.nanoTime() < deadline && sample == null) {
            sample = AmmoBaseHeightService.lookup(level, x, z);
            if (sample == null) queuedSleep();
        }
        return sample;
    }

    public static class CustomDensity implements DensityFunction {
        public DensityFunction mapAll(DensityFunction.Visitor visitor) { return visitor.apply(this); }
    }

    public static class ThrowingDensity implements DensityFunction {
        public DensityFunction mapAll(DensityFunction.Visitor visitor) { throw new IllegalStateException("density walk failed"); }
    }

    public static class ModNoise extends NoiseBasedChunkGenerator {}
}
'''}

from munition_farflight_stubs import extend
extend(STUBS)

STUBS['com/yourname/radaraddon/world/ChunkDemand.java'] = """package com.yourname.radaraddon.world;
public class ChunkDemand {
 public static boolean fresh;
 public static boolean ungeneratedForFlight(net.minecraft.server.level.ServerLevel level,int x,int z) {
  return fresh && level.getChunkSource().getChunkNow(x,z)==null;
 }
}"""

# Vanilla worlds have no terrain overlay. Reject every unknown density node, just
# as the live gate must when it cannot obtain a matching immutable snapshot.
STUBS.update({
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
public class Level { public static final Object OVERWORLD = new Object(); }""",
    "com/yourname/radaraddon/worldgen/zone/TerrainWorldSnapshot.java": """
package com.yourname.radaraddon.worldgen.zone;
import net.minecraft.server.MinecraftServer;
public class TerrainWorldSnapshot {
    public static TerrainWorldSnapshot capture(MinecraftServer server, long seed) { return null; }
    public static TerrainWorldScope bind(TerrainWorldSnapshot snapshot) { throw new AssertionError("not vanilla"); }
    public boolean isCurrent() { return false; }
    public boolean isCurrent(MinecraftServer server, long seed) { return false; }
    public Object table() { return null; }
    public Object guide() { return null; }
}""",
    "com/yourname/radaraddon/worldgen/zone/TerrainWorldScope.java": """
package com.yourname.radaraddon.worldgen.zone;
public interface TerrainWorldScope extends AutoCloseable { void close(); }""",
    "com/yourname/radaraddon/worldgen/zone/ZoneFieldFunction.java": """
package com.yourname.radaraddon.worldgen.zone; public class ZoneFieldFunction {}""",
    "com/yourname/radaraddon/worldgen/continent/ContinentField.java": """
package com.yourname.radaraddon.worldgen.continent; public class ContinentField {}""",
    "com/yourname/radaraddon/worldgen/continent/ContinentRegionDensity.java": """
package com.yourname.radaraddon.worldgen.continent;
public class ContinentRegionDensity {
    public static boolean belongsTo(Object fn,Object terrain) { return false; }
}""",
    "com/yourname/radaraddon/worldgen/continent/ContinentWorldOverlay.java": """
package com.yourname.radaraddon.worldgen.continent;
import net.minecraft.world.level.levelgen.*;
public class ContinentWorldOverlay {
    public static net.minecraft.core.Holder<NoiseGeneratorSettings> originalSettings(NoiseBasedChunkGenerator gen) {
        return gen.generatorSettings();
    }
}""",
    # Keep the original deterministic height function, sampling counters, holds
    # and injected failures. Never expose the live generator to a worker.
    "com/yourname/radaraddon/worldgen/continent/ContinentNativeColumns.java": """
package com.yourname.radaraddon.worldgen.continent;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.LevelHeightAccessor;
public record ContinentNativeColumns(NoiseBasedChunkGenerator detached, RandomState state, LevelHeightAccessor height) {
    public static ContinentNativeColumns evenAndEdgeGrid(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height) {
        return new ContinentNativeColumns(new NoiseBasedChunkGenerator(null,new net.minecraft.core.Holder<>(settings)),state,height);
    }
    public int floorHeight(int x,int z) {
        return detached.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,height,state);
    }
}""",
    # Drive the actual FlightWorkPressure server event on an integrated server
    # without riders. Only the observed input tier is supplied by the fixture.
    "com/yourname/radaraddon/world/TerrainPacing.java": """package com.yourname.radaraddon.world;
public class TerrainPacing {
    public static volatile int input;
    public static int integrated(long now) { return input; }
    public static boolean streaming(long now) { return false; }
    public static boolean contended(long now) { return false; }
}""",
    "com/yourname/radaraddon/dhground/DhGroundMemoryGuard.java": """
package com.yourname.radaraddon.dhground;
public class DhGroundMemoryGuard { public static int pressure() { return 0; } public static boolean emergency() { return false; } }""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity; public class Entity {}""",
    "net/minecraft/server/level/ServerPlayer.java": """package net.minecraft.server.level;
public class ServerPlayer extends net.minecraft.world.entity.Entity {
    public boolean isSpectator(){return false;}
    public net.minecraft.world.level.Level level(){throw new AssertionError();}
    public net.minecraft.world.entity.Entity getVehicle(){throw new AssertionError();}
}""",
    "com/yourname/radaraddon/vs2/VsPhysics.java": """package com.yourname.radaraddon.vs2;
public class VsPhysics { public static net.minecraft.world.phys.Vec3 viewerPosition(Object p){throw new AssertionError();} }""",
    "com/yourname/radaraddon/world/RiderWorldHeight.java": """package com.yourname.radaraddon.world;
public class RiderWorldHeight { public static boolean isFlightSeat(Object e){throw new AssertionError();} }""",
    "com/yourname/radaraddon/world/RiderChunkGate.java": """package com.yourname.radaraddon.world;
public class RiderChunkGate {
    public static boolean movingSeat(Object p,Object e){throw new AssertionError();}
    public static boolean tooFast(Object p){throw new AssertionError();}
}""",
})

# Stand-ins for the same primitive-key collections bundled with the game.
STUBS["it/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap.java"] = """package it.unimi.dsi.fastutil.longs;
public class Long2ObjectLinkedOpenHashMap<V> extends java.util.LinkedHashMap<Long,V> {
    public Long2ObjectLinkedOpenHashMap(){super(16,.75f,true);}
    public V getAndMoveToLast(long key){return get(key);}
    public V putAndMoveToLast(long key,V value){return put(key,value);}
    public V removeFirst(){return remove(keySet().iterator().next());}
}"""
STUBS["it/unimi/dsi/fastutil/longs/LongOpenHashSet.java"] = """package it.unimi.dsi.fastutil.longs;
public class LongOpenHashSet extends java.util.HashSet<Long> {}"""


def java_tools():
    homes = [os.environ.get("JAVA_HOME"), "C:/Program Files/BellSoft/LibericaJDK-17"]
    suffix = ".exe" if os.name == "nt" else ""
    for home in homes:
        if home:
            javac = Path(home) / "bin" / ("javac" + suffix)
            java = Path(home) / "bin" / ("java" + suffix)
            if javac.is_file() and java.is_file():
                return str(javac), str(java)
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        raise SystemExit("Java 17+ javac/java required; set JAVA_HOME")
    return javac, java


def main():
    repo = Path(__file__).resolve().parents[2]
    sources = sorted((repo / "src/main/java/com/yourname/radaraddon/munition/terrain").glob("*.java"))
    if not sources:
        raise SystemExit("terrain sources missing")
    world = repo / "src/main/java/com/yourname/radaraddon/world"
    sources += [world / (name + ".java") for name in ("FlightLoadWindow", "FlightFramePressure", "FlightWorkPressure", "BackgroundBudget")]
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="ammo-terrain-test-") as directory:
        work = Path(directory)
        for name, content in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        sources += sorted(work.rglob("*.java"))
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out")]
                       + [str(p) for p in sources], check=True)
        subprocess.run([java, "-cp", str(work / "out"), "TerrainHarness"], check=True)


if __name__ == "__main__":
    main()
