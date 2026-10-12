"""Minecraft boundary doubles and far-flight cases for test_munition_terrain.py."""
def extend(stubs):
    stubs.update({
        'net/minecraft/core/HolderGetter.java': 'package net.minecraft.core; public interface HolderGetter<T>{}',
        'net/minecraft/core/registries/Registries.java': 'package net.minecraft.core.registries; public class Registries {public static final Object NOISE=new Object();}',
        'net/minecraft/core/RegistryAccess.java': 'package net.minecraft.core; public class RegistryAccess {public <T> HolderGetter<T> lookupOrThrow(Object key){return new HolderGetter<T>(){};}}',
        'net/minecraft/world/level/biome/BiomeSource.java': 'package net.minecraft.world.level.biome; public class BiomeSource {}',
        'net/minecraft/world/level/levelgen/synth/NormalNoise.java': 'package net.minecraft.world.level.levelgen.synth; public class NormalNoise {public static class NoiseParameters{}}',
        'net/minecraft/core/BlockPos.java': 'package net.minecraft.core; import net.minecraft.world.phys.Vec3; public record BlockPos(int x,int y,int z){public static BlockPos containing(Vec3 p){return new BlockPos((int)Math.floor(p.x),(int)Math.floor(p.y),(int)Math.floor(p.z));} public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}}',
        'net/minecraft/world/level/material/FluidState.java': 'package net.minecraft.world.level.material; import net.minecraft.server.level.ServerLevel; import net.minecraft.core.BlockPos; public class FluidState {public boolean empty=true; public boolean isEmpty(){return empty;} public float getHeight(ServerLevel l,BlockPos p){return .8f;}}',
        'net/minecraft/world/phys/BlockHitResult.java': 'package net.minecraft.world.phys; public record BlockHitResult(Vec3 location){public Vec3 getLocation(){return location;}}',
        'com/yourname/radaraddon/vs2/WorldShipRayTarget.java': 'package com.yourname.radaraddon.vs2; public record WorldShipRayTarget(Object ship,long id,Object bounds){}',
        'com/yourname/radaraddon/vs2/WorldShipRayCheck.java': 'package com.yourname.radaraddon.vs2; import net.minecraft.world.phys.Vec3; public record WorldShipRayCheck(WorldShipRayHit hit,boolean complete,Vec3 knownEnd){}',
    })
    def augment(name, text):
        old=stubs[name]; at=old.rfind('}'); stubs[name]=old[:at]+text+old[at:]
    augment('net/minecraft/world/phys/Vec3.java',' public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);} public Vec3 add(double a,double b,double c){return new Vec3(x+a,y+b,z+c);} public Vec3 scale(double t){return new Vec3(x*t,y*t,z*t);}')
    augment('net/minecraft/server/level/ServerLevel.java',' public net.minecraft.core.RegistryAccess registryAccess(){touch();return new net.minecraft.core.RegistryAccess();}')
    augment('net/minecraft/world/level/levelgen/RandomState.java',' public static RandomState create(NoiseGeneratorSettings s,net.minecraft.core.HolderGetter<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> n,long seed){return new RandomState();}')
    augment('net/minecraft/world/level/chunk/LevelChunk.java',' public net.minecraft.world.level.ChunkPos pos=new net.minecraft.world.level.ChunkPos(0,0); public net.minecraft.world.level.ChunkPos getPos(){return pos;} public net.minecraft.world.level.material.FluidState fluid=new net.minecraft.world.level.material.FluidState(); public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos p){return fluid;}')
    augment('com/yourname/radaraddon/vs2/WorldShipRayClip.java', '''
 public static boolean shipReady=true; public static Vec3 fluid;
 public static WorldShipRayCheck clipMunition(ServerLevel l,Vec3 a,Vec3 b,long id,java.util.List<WorldShipRayTarget> ships){return new WorldShipRayCheck(clip(l,a,b,id),shipReady,shipReady?b:a);}
 public static net.minecraft.world.phys.BlockHitResult clipFluid(ServerLevel l,Vec3 a,Vec3 b){return fluid==null?null:new net.minecraft.world.phys.BlockHitResult(fluid);}
''')
    stubs['TerrainHarness.java']=stubs['TerrainHarness.java'].replace('BaseHeightHarness.run();','BaseHeightHarness.run();FarFlightHarness.run();')
    stubs['FarFlightHarness.java']=HARNESS

HARNESS=r'''
import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import java.util.*;
public class FarFlightHarness {
 static void check(boolean v,String msg){TerrainHarness.check(v,msg);}
 static TerrainResult flight(ServerLevel l,Vec3 a,Vec3 b,boolean far){return AmmoTerrainProvider.queryFlight(l,a,b,0,far,List.of());}
 static void run(){try{body();}catch(Exception e){throw new AssertionError(e);}finally{AmmoChunkLeases.clearAll();AmmoBaseHeightService.setEnabled(false);}}
 static void body() throws Exception {
  ServerLevel l=new ServerLevel();TerrainHarness.load(l,0,0);TerrainHarness.load(l,1,0);
  Vec3 a=new Vec3(1,100,1),b=new Vec3(31,100,1);
  flight(l,a,b,true);l.source.chunks.remove(ChunkPos.asLong(1,0));
  var r=flight(l,a,b,true);
  check(r.confidence()==TerrainConfidence.APPROXIMATE&&r.waitReason()==TerrainWaitReason.NONE&&r.knownEnd().x==31&&r.requiredChunks().isEmpty(),"observed far corridor authorizes full path");
  r=flight(l,a,b,false);check(r.waitReason()==TerrainWaitReason.PRECISE_REGION&&r.knownEnd().x==16,"near region cannot use approximate corridor");
  WorldShipRayClip.shipReady=false;r=flight(l,a,b,true);check(r.waitReason()==TerrainWaitReason.SHIP_GEOMETRY&&!r.exact(),"missing ship geometry revokes far authorization");WorldShipRayClip.shipReady=true;
  AmmoTerrainProvider.invalidate(l,1,0);r=flight(l,a,b,true);check(r.confidence()==TerrainConfidence.UNKNOWN&&r.waitReason()==TerrainWaitReason.NO_DATA,"invalidated observed data does not become air");
  AmmoBaseHeightService.setEnabled(true);ServerLevel base=BaseHeightHarness.noise();
  AmmoBaseHeightService.offer(base,0,0);AmmoBaseHeightService.offer(base,1,0);
  BaseHeightHarness.awaitSample(base,0,0);BaseHeightHarness.awaitSample(base,1,0);
  r=flight(base,a,b,true);check(r.confidence()==TerrainConfidence.APPROXIMATE&&r.knownEnd().x==31&&r.waitReason()==TerrainWaitReason.NONE,"base height far flight only approximate");
  r=flight(base,new Vec3(1,70,1),new Vec3(31,70,1),true);check(r.waitReason()==TerrainWaitReason.PRECISE_REGION&&!r.hasHit(),"near surface requests exact and never invents an impact");
  r=flight(new ServerLevel(),a,b,true);check(r.confidence()==TerrainConfidence.UNKNOWN,"unsupported dimension never free air");
  TerrainHarness.load(l,1,0);WorldShipRayClip.fluid=new Vec3(4,100,1);r=flight(l,a,b,false);check(r.fluidEntry()!=null&&r.fluidEntry().x==4,"ordered fluid boundary propagated");WorldShipRayClip.fluid=null;
  UUID u=UUID.randomUUID(),v=UUID.randomUUID();ChunkPos c=new ChunkPos(2,0);
  AmmoChunkLeases.request(l,u,c,LeasePurpose.COLLISION);AmmoChunkLeases.request(l,u,c,LeasePurpose.PREPARATION);AmmoChunkLeases.request(l,v,c,LeasePurpose.PREPARATION);AmmoChunkLeases.tick(l);
  int removes=l.source.removes;
  AmmoChunkLeases.release(l,u,LeasePurpose.COLLISION);check(l.source.removes==removes+1&&AmmoChunkLeases.active(l)==1,"successful step preserves preparation lease");
  AmmoChunkLeases.retain(l,u,LeasePurpose.PREPARATION,Set.of(c.toLong()));check(l.source.removes==removes+1,"retained preparation does not churn");
  AmmoChunkLeases.release(l,u);check(AmmoChunkLeases.active(l)==1,"one projectile cleanup retains other owner");
  AmmoChunkLeases.release(l,v);check(AmmoChunkLeases.active(l)==0,"last projectile cleanup releases preparation");
  ServerLevel busy=new ServerLevel();
  for(int t=0;t<64;t++){busy.time=t;for(int n=0;n<512;n++)AmmoChunkLeases.request(busy,u,new ChunkPos(n,0),LeasePurpose.PREPARATION);AmmoChunkLeases.tick(busy);}
  check(AmmoChunkLeases.active(busy)==512,"preparation can reach shared cap");
  ChunkPos event=new ChunkPos(-20,0);AmmoChunkLeases.request(busy,v,event,LeasePurpose.EVENT);busy.time++;AmmoChunkLeases.tick(busy);TerrainHarness.load(busy,-20,0);
  check(AmmoChunkLeases.ready(busy,v,event,LeasePurpose.EVENT)&&AmmoChunkLeases.active(busy)==512&&busy.source.removes>0,"event preempts preparation without exceeding cap");
  var modified=l.source.chunks.get(ChunkPos.asLong(1,0));modified.pos=new ChunkPos(1,0);modified.sections[0].air=false;
  AmmoTerrainProvider.rememberUnloading(l,modified);l.source.chunks.remove(ChunkPos.asLong(1,0));
  r=flight(l,new Vec3(17,20,1),new Vec3(18,20,1),true);check(r.waitReason()==TerrainWaitReason.PRECISE_REGION,"unload snapshot keeps latest occupied ceiling");
 }
}
'''
