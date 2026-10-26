"""Compile production seed capture/sampler against worldgen boundary doubles.

Checks isolation and rejection policy, not vanilla's terrain algorithm or modded worlds.
"""
from pathlib import Path
import os, shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
GPS=ROOT/'src/main/java/com/yourname/radaraddon/gps'
STUBS={
'net/minecraft/resources/ResourceLocation.java': 'package net.minecraft.resources;public record ResourceLocation(String id){public String toString(){return id;}}',
'net/minecraft/resources/ResourceKey.java': 'package net.minecraft.resources;public record ResourceKey<T>(String id){public ResourceLocation location(){return new ResourceLocation(id);}}',
'net/minecraft/core/Holder.java': '''package net.minecraft.core;import java.util.*;import net.minecraft.resources.*;public class Holder<T>{public String id="minecraft:overworld";public Set<String> tags=new HashSet<>();private final T value;public Holder(T v){value=v;}public T value(){return value;}public Optional<ResourceKey<T>> unwrapKey(){return id==null?Optional.empty():Optional.of(new ResourceKey<T>(id));}public boolean is(String tag){return tags.contains(tag);}}''',
'net/minecraft/core/HolderGetter.java': 'package net.minecraft.core;public interface HolderGetter<T>{}',
'net/minecraft/core/registries/Registries.java': 'package net.minecraft.core.registries;public class Registries{public static final String NOISE="noise";}',
'net/minecraft/tags/BiomeTags.java': 'package net.minecraft.tags;public class BiomeTags{public static final String IS_OCEAN="ocean",IS_RIVER="river",IS_BEACH="beach";}',
'net/minecraft/world/level/LevelHeightAccessor.java': '''package net.minecraft.world.level;public interface LevelHeightAccessor{int getHeight();int getMinBuildHeight();default int getMaxBuildHeight(){return getMinBuildHeight()+getHeight();}static LevelHeightAccessor create(int min,int h){return new Fixed(min,h);}record Fixed(int min,int h)implements LevelHeightAccessor{public int getHeight(){return h;}public int getMinBuildHeight(){return min;}}}''',
'net/minecraft/world/level/biome/Biome.java': 'package net.minecraft.world.level.biome;public class Biome{public int getWaterColor(){return 0x336699;}public int getGrassColor(double x,double z){return 0x22aa55;}}',
'net/minecraft/world/level/biome/BiomeSource.java': '''package net.minecraft.world.level.biome;import net.minecraft.core.Holder;public class BiomeSource{public Holder<Biome> biome=new Holder<>(new Biome());public int lastX,lastY,lastZ;public Holder<Biome> getNoiseBiome(int x,int y,int z,Object sampler){lastX=x;lastY=y;lastZ=z;return biome;}}''',
'net/minecraft/world/level/biome/MultiNoiseBiomeSource.java': 'package net.minecraft.world.level.biome;public class MultiNoiseBiomeSource extends BiomeSource{}',
'net/minecraft/world/level/biome/FixedBiomeSource.java': 'package net.minecraft.world.level.biome;public class FixedBiomeSource extends BiomeSource{}',
'net/minecraft/world/level/biome/CheckerboardColumnBiomeSource.java': 'package net.minecraft.world.level.biome;public class CheckerboardColumnBiomeSource extends BiomeSource{}',
'net/minecraft/world/level/levelgen/synth/NormalNoise.java': 'package net.minecraft.world.level.levelgen.synth;public class NormalNoise{public static class NoiseParameters{}}',
'net/minecraft/world/level/levelgen/DensityFunction.java': 'package net.minecraft.world.level.levelgen;public interface DensityFunction{DensityFunction mapAll(Visitor v);interface Visitor{DensityFunction apply(DensityFunction f);}}',
'net/minecraft/world/level/levelgen/DensityFunctions.java': '''package net.minecraft.world.level.levelgen;public class DensityFunctions{public static class Constant implements DensityFunction{public int repeats=1;public DensityFunction mapAll(Visitor v){for(int i=0;i<repeats;i++)v.apply(this);return this;}}}''',
'net/minecraft/world/level/levelgen/NoiseRouter.java': '''package net.minecraft.world.level.levelgen;public class NoiseRouter{public DensityFunction f=new DensityFunctions.Constant();''' + ''.join('public DensityFunction '+n+'(){return f;}' for n in ('barrierNoise','fluidLevelFloodednessNoise','fluidLevelSpreadNoise','lavaNoise','temperature','vegetation','continents','erosion','depth','ridges','initialDensityWithoutJaggedness','finalDensity','veinToggle','veinRidged','veinGap'))+'}',
'net/minecraft/world/level/levelgen/NoiseGeneratorSettings.java': 'package net.minecraft.world.level.levelgen;public class NoiseGeneratorSettings{public int available=91;}',
'net/minecraft/world/level/levelgen/Heightmap.java': 'package net.minecraft.world.level.levelgen;public class Heightmap{public enum Types{WORLD_SURFACE_WG}}',
'net/minecraft/world/level/levelgen/RandomState.java': '''package net.minecraft.world.level.levelgen;import net.minecraft.core.*;import net.minecraft.world.level.levelgen.synth.NormalNoise;public class RandomState{public static int created;public static long lastSeed;public NoiseRouter router=new NoiseRouter();public NoiseRouter router(){return router;}public Object sampler(){return this;}public static RandomState create(NoiseGeneratorSettings s,HolderGetter<NormalNoise.NoiseParameters> n,long seed){created++;lastSeed=seed;return new RandomState();}}''',
'net/minecraft/world/level/levelgen/NoiseBasedChunkGenerator.java': '''package net.minecraft.world.level.levelgen;import net.minecraft.core.*;import net.minecraft.world.level.*;import net.minecraft.world.level.biome.*;public class NoiseBasedChunkGenerator{public static int created;public int calls;public final Holder<NoiseGeneratorSettings> settings;public BiomeSource biomes;public NoiseBasedChunkGenerator(){this(new MultiNoiseBiomeSource(),new Holder<>(new NoiseGeneratorSettings()));}public NoiseBasedChunkGenerator(BiomeSource b,Holder<NoiseGeneratorSettings>s){created++;biomes=b;settings=s;}public Holder<NoiseGeneratorSettings> generatorSettings(){return settings;}public BiomeSource getBiomeSource(){return biomes;}public int getBaseHeight(int x,int z,Heightmap.Types t,LevelHeightAccessor h,RandomState r){calls++;return settings.value().available;}}''',
'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;import net.minecraft.core.*;import net.minecraft.world.level.*;import net.minecraft.world.level.levelgen.*;import net.minecraft.world.level.levelgen.synth.NormalNoise;public class ServerLevel implements LevelHeightAccessor{public boolean live=true;public int min=-64,height=384;public long seed=123456789L;public Source source=new Source();public Source getChunkSource(){return source;}public int getHeight(){return height;}public int getMinBuildHeight(){return min;}public int getSeaLevel(){return 63;}public long getSeed(){return seed;}public Registry registryAccess(){return new Registry();}public static class Source{public Object generator=new NoiseBasedChunkGenerator();public RandomState random=new RandomState();public Object getGenerator(){return generator;}public RandomState randomState(){return random;}}public static class Registry{public HolderGetter<NormalNoise.NoiseParameters> lookupOrThrow(String key){return new HolderGetter<NormalNoise.NoiseParameters>(){};}}}''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': 'package com.yourname.radaraddon.vs2;import net.minecraft.server.level.ServerLevel;public class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(ServerLevel l){return l!=null&&l.live;}}',
}
JAVA=r'''package com.yourname.radaraddon.gps;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.levelgen.*;import net.minecraft.world.level.biome.*;import net.minecraft.tags.BiomeTags;
public class GpsCaptureProbe{
 static int n;static void ok(boolean b,String s){n++;if(!b)throw new AssertionError(s);}static NoiseBasedChunkGenerator gen(ServerLevel l){return (NoiseBasedChunkGenerator)l.source.generator;}
 static class ModGenerator extends NoiseBasedChunkGenerator{}static class ModBiomes extends BiomeSource{}
 static class ModDensity implements DensityFunction{public DensityFunction mapAll(Visitor v){return v.apply(this);}}
 public static void main(String[] args){
  ServerLevel l=new ServerLevel();GpsSeedBlueprint p=GpsSeedCapture.capture(l);ok(p!=null,"vanilla overworld captures");ok(p.height()!=l,"blueprint does not retain live height accessor");ok(p.seed()==l.seed,"world seed retained only internally");
  l.live=false;ok(GpsSeedCapture.capture(l)==null,"fake worlds rejected");l.live=true;
  for(int h:new int[]{0,4097}){l.height=h;ok(GpsSeedCapture.capture(l)==null,"invalid height rejected");}l.height=384;
  l.min=Short.MIN_VALUE-1;ok(GpsSeedCapture.capture(l)==null,"wire height underflow rejected");l.min=Short.MAX_VALUE;ok(GpsSeedCapture.capture(l)==null,"wire height overflow rejected");l.min=-64;
  l.source.generator=new Object();ok(GpsSeedCapture.capture(l)==null,"flat/non-noise generator explicit unavailable");l.source.generator=new ModGenerator();ok(GpsSeedCapture.capture(l)==null,"modded generator subclass not run offthread");l.source.generator=new NoiseBasedChunkGenerator();
  for(String id:new String[]{"minecraft:overworld","minecraft:large_biomes","minecraft:amplified"}){gen(l).settings.id=id;ok(GpsSeedCapture.capture(l)!=null,"supported noise settings "+id);}
  for(String id:new String[]{null,"minecraft:nether","minecraft:end","example:custom"}){gen(l).settings.id=id;ok(GpsSeedCapture.capture(l)==null,"unsupported/no-key settings rejected");}gen(l).settings.id="minecraft:overworld";
  for(BiomeSource b:new BiomeSource[]{new MultiNoiseBiomeSource(),new FixedBiomeSource(),new CheckerboardColumnBiomeSource()}){gen(l).biomes=b;ok(GpsSeedCapture.capture(l)!=null,"known immutable biome-source accepted");}
  gen(l).biomes=new ModBiomes();ok(GpsSeedCapture.capture(l)==null,"mod biome-source rejected");gen(l).biomes=new MultiNoiseBiomeSource();
  l.source.random=null;ok(GpsSeedCapture.capture(l)==null,"missing random-state rejected");l.source.random=new RandomState();l.source.random.router.f=null;ok(GpsSeedCapture.capture(l)==null,"missing density rejected");
  l.source.random.router.f=new ModDensity();ok(GpsSeedCapture.capture(l)==null,"unknown density rejected");DensityFunctions.Constant huge=new DensityFunctions.Constant();huge.repeats=16385;l.source.random.router.f=huge;ok(GpsSeedCapture.capture(l)==null,"density traversal capped");l.source.random=new RandomState();
  p=GpsSeedCapture.capture(l);int before=NoiseBasedChunkGenerator.created,randomBefore=RandomState.created;GpsSeedSampler sampler=new GpsSeedSampler(p);ok(NoiseBasedChunkGenerator.created==before+1&&RandomState.created==randomBefore+1,"worker owns fresh generator and randomstate");ok(RandomState.lastSeed==l.seed,"detached random-state uses snapshot seed");
  GpsMapSample s=sampler.sample(-5,-9,128);ok(s.wx()==-5&&s.wz()==-9&&s.step()==128&&s.y()==90,"height is highest surface block rather than first free block");ok(gen(l).calls==0,"live generator never sampled");ok(gen(l).biomes.lastX==-2&&gen(l).biomes.lastZ==-3,"negative biome coordinates use floor division");ok(s.argb()==0xff22aa55,"land preview has opaque grass tint");
  l.height=1;l.min=500;ok(sampler.sample(0,0,16).y()==90,"detached height snapshot survives live accessor changes");
  gen(l).settings.value().available=-1000;ok(sampler.sample(0,0,16).y()==-64,"sample clamped to minimum build height");gen(l).settings.value().available=99999;ok(sampler.sample(0,0,16).y()==319,"sample clamped to maximum build height");
  gen(l).settings.value().available=63;gen(l).biomes.biome.tags.add(BiomeTags.IS_OCEAN);s=sampler.sample(0,0,16);ok(s.y()==62&&s.argb()!=0xff22aa55&&(s.argb()>>>24)==255,"ocean surface uses opaque water tint");
  gen(l).biomes.biome.tags.clear();gen(l).biomes.biome.tags.add(BiomeTags.IS_BEACH);gen(l).settings.value().available=64;s=sampler.sample(0,0,16);ok(s.y()==63&&s.argb()!=0xff22aa55,"dry beach uses shore tint");
  gen(l).biomes.biome.tags.clear();gen(l).settings.value().available=200;ok(sampler.sample(0,0,16).argb()!=0xff22aa55,"high terrain uses elevation tint");
  System.out.println("PASS: "+n+" GPS production capture/sampler policy checks (worldgen math double; real terrain NOT_RUN)");
 }
}'''
def main():
 home=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'));javac=home/'bin/javac.exe';java=home/'bin/java.exe'
 if not javac.exists():javac=shutil.which('javac');java=shutil.which('java')
 with tempfile.TemporaryDirectory(prefix='gps-capture-') as tmp:
  work=Path(tmp);files=[]
  for name,content in STUBS.items():
   p=work/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content,encoding='utf8');files.append(p)
  probe=work/'GpsCaptureProbe.java';probe.write_text(JAVA,encoding='utf8');files.append(probe)
  files.extend(GPS/n for n in ['GpsMapSample.java','GpsSeedBlueprint.java','GpsSeedCapture.java','GpsSeedSampler.java','GpsDensityReview.java'])
  classes=work/'classes';classes.mkdir()
  subprocess.run([str(javac),'-encoding','UTF-8','-d',str(classes),*map(str,files)],check=True)
  subprocess.run([str(java),'-Xmx256m','-cp',str(classes),'com.yourname.radaraddon.gps.GpsCaptureProbe'],check=True)
if __name__=='__main__':main()
