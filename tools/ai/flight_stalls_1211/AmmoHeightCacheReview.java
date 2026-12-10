import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.util.KeyDispatchDataCodec;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Real MC getBaseHeight oracle and genuine before/after projectile sampler benchmark. No game/FPS claim. */
public class AmmoHeightCacheReview {
 static final long SEED=12345;static int checks;static volatile long sink;
 static HolderLookup.Provider lookup;static BiomeSource biomes;
 static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static int[][] points={{0,0},{1,1},{-1,-1},{-17,15},{16,-16},{128,128},{4096,-4096},{12345,54321},{-33175,3825},{-32781,2761},{100000,100000},{30000000,-30000000}};
 static AmmoVanillaHeightColumn column(NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snap){return new AmmoVanillaHeightColumn(biomes,Holder.direct(s),lookup.lookupOrThrow(Registries.NOISE),SEED,h,snap);}
 static AmmoHeightColumn before(NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snap){return new AmmoVanillaHeightColumnBefore(biomes,Holder.direct(s),lookup.lookupOrThrow(Registries.NOISE),SEED,h,snap);}
 static int oracle(NoiseBasedChunkGenerator gen,RandomState random,LevelHeightAccessor h,TerrainWorldSnapshot snap,int x,int z){try(var ignored=snap==null?null:TerrainWorldSnapshot.bind(snap)){return gen.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,h,random);}}
 static void exact(String name,NoiseGeneratorSettings settings,LevelHeightAccessor h,TerrainWorldSnapshot snap,int[][] pts)throws Exception{
  NoiseBasedChunkGenerator gen=new NoiseBasedChunkGenerator(biomes,Holder.direct(settings));RandomState random;
  try(var ignored=snap==null?null:TerrainWorldSnapshot.bind(snap)){random=RandomState.create(settings,lookup.lookupOrThrow(Registries.NOISE),SEED);}
  var actual=column(settings,h,snap);int[] expected=new int[pts.length];int sea=0,land=0;
  for(int i=0;i<pts.length;i++){
   int x=pts[i][0],z=pts[i][1];expected[i]=oracle(gen,random,h,snap,x,z);int got=actual.sample(x,z);
   check(got==expected[i],name+" exact at "+x+","+z+" expected="+expected[i]+" got="+got);
   if(expected[i]<settings.seaLevel())sea++;else land++;
  }
  for(int i=pts.length-1;i>=0;i--)check(actual.sample(pts[i][0],pts[i][1])==expected[i],name+" cached reverse result");
  check(bufferCount(actual)<=64,name+" cache bound");
  if(name.equals("minecraft:overworld"))check(sea>0&&land>0,"real overworld must contain both submerged floor and land; avoid uninitialized BlockState false equivalence");
  System.out.printf("EXACT recipe=%s min=%d height=%d points=%d belowSea=%d aboveSea=%d actualRange=[%d,%d]%n",name,h.getMinBuildHeight(),h.getHeight(),pts.length,sea,land,Arrays.stream(expected).min().orElseThrow(),Arrays.stream(expected).max().orElseThrow());
 }
 static Object nativeColumns(AmmoVanillaHeightColumn column)throws Exception{
  Field field=AmmoVanillaHeightColumn.class.getDeclaredField("samplers");field.setAccessible(true);Map<?,?> m=(Map<?,?>)field.get(column);Object sampler=m.get(Thread.currentThread());
  if(sampler==null)return null;Field columns=sampler.getClass().getDeclaredField("columns");columns.setAccessible(true);return columns.get(sampler);
 }
 static int bufferCount(AmmoVanillaHeightColumn column)throws Exception{Object n=nativeColumns(column);if(n==null)return 0;Method m=n.getClass().getDeclaredMethod("bufferCount");m.setAccessible(true);return (int)m.invoke(n);}
 static long builds(AmmoVanillaHeightColumn column)throws Exception{Object n=nativeColumns(column);Method m=n.getClass().getDeclaredMethod("builds");m.setAccessible(true);return (long)m.invoke(n);}
 static void evictionAndThreads(NoiseGeneratorSettings settings)throws Exception{
  LevelHeightAccessor h=LevelHeightAccessor.create(-64,384);var c=column(settings,h,null);var gen=new NoiseBasedChunkGenerator(biomes,Holder.direct(settings));var r=RandomState.create(settings,lookup.lookupOrThrow(Registries.NOISE),SEED);
  for(int i=0;i<67;i++){int x=-30000+i*32;check(c.sample(x,-17)==oracle(gen,r,h,null,x,-17),"eviction stream exact");check(bufferCount(c)<=64,"64 buffer cap during stream");}
  long count=builds(c);check(c.sample(-30000,-17)==oracle(gen,r,h,null,-30000,-17),"evicted negative tile exact");check(builds(c)==count+1,"evicted native buffer rebuilt");
  var shared=column(settings,h,null);int reference=oracle(gen,r,h,null,7,-7);var pool=Executors.newFixedThreadPool(2,task->new Thread(task,"radaraddon-base-height-review-worker"));
  try{var tasks=new ArrayList<Future<Integer>>();for(int i=0;i<2;i++)tasks.add(pool.submit(()->{if(shared.sample(7,-7)!=reference)throw new AssertionError("worker exact mismatch");return bufferCount(shared);}));for(var task:tasks)check(task.get()==1,"each actual worker owns one independent buffer");}
  finally{pool.shutdown();pool.awaitTermination(10,TimeUnit.SECONDS);}check(bufferCount(shared)==0,"workers do not populate main sampler");
  String name=Thread.currentThread().getName();Thread.currentThread().setName("wrong-worker");try{check(shared.sample(7,-7)==Integer.MIN_VALUE,"nonworker gate retained");}finally{Thread.currentThread().setName(name);}
  check(shared.sample(30000001,0)==Integer.MIN_VALUE&&shared.sample(Integer.MIN_VALUE,0)==Integer.MIN_VALUE,"world coordinate gate retained");
  System.out.println("BOUNDARIES eviction=67 tiles cap=64 separateWorkers=2 threadAndCoordinateGates=true");
 }
 static NoiseGeneratorSettings withFinal(NoiseGeneratorSettings s,DensityFunction f){var r=s.noiseRouter();return new NoiseGeneratorSettings(s.noiseSettings(),s.defaultBlock(),s.defaultFluid(),new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),f,r.veinToggle(),r.veinRidged(),r.veinGap()),s.surfaceRule(),s.spawnTarget(),s.seaLevel(),s.disableMobGeneration(),s.isAquifersEnabled(),s.oreVeinsEnabled(),s.useLegacyRandomSource());}
 static final class ActionDensity implements DensityFunction{
  final AtomicReference<Runnable> once;ActionDensity(AtomicReference<Runnable> action){once=action;}
  public double compute(FunctionContext c){Runnable action=once.getAndSet(null);if(action!=null)action.run();return c.blockY()<64?1:-1;}
  public void fillArray(double[] values,ContextProvider p){p.fillAllDirectly(values,this);}public DensityFunction mapAll(Visitor v){return v.apply(this);}
  public double minValue(){return -1;}public double maxValue(){return 1;}public KeyDispatchDataCodec<? extends DensityFunction> codec(){throw new UnsupportedOperationException("failure fixture only");}
 }
 static void failureAndEpoch(NoiseGeneratorSettings settings)throws Exception{
  Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,null,null);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
  var action=new AtomicReference<Runnable>();var controlled=withFinal(settings,new ActionDensity(action));var h=LevelHeightAccessor.create(-64,384);var c=column(controlled,h,snapshot);
  action.set(()->{throw new IllegalStateException("deliberate density failure");});check(c.sample(-17,-17)==Integer.MIN_VALUE,"density failure stays unsupported");check(bufferCount(c)==0,"failed native buffer discarded");check(TerrainWorldSnapshot.bound()==null,"failure scope restored");
  int height=c.sample(-17,-17);check(height!=Integer.MIN_VALUE,"same tile retries after failure");
  action.set(()->TerrainWorldSnapshot.end(owner));check(c.sample(10000,10000)==Integer.MIN_VALUE,"mid-sample world end rejects computed result");check(TerrainWorldSnapshot.bound()==null,"invalidated sample scope restored");
  check(c.sample(-17,-17)==Integer.MIN_VALUE,"stale warm cache never publishes old result");
  TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,null,null);var next=TerrainWorldSnapshot.capture(owner,SEED);
  check(next!=snapshot&&column(controlled,h,next).sample(-17,-17)==height,"same-owner same-seed new epoch receives fresh cache");check(c.sample(-17,-17)==Integer.MIN_VALUE,"old epoch remains rejected");TerrainWorldSnapshot.end(owner);
  System.out.println("SNAPSHOT failure retry and pre/post-sample epoch gates verified");
 }
 static void regional(Path pack,NoiseGeneratorSettings vanilla)throws Exception{
  // A real compact polygon/production guide keeps this correctness probe small; not a copy of a player's save.
  double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};
  var table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();
  Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
  var loaded=PrivateTerrainFixture.load(pack);var sampler=new ContinentTransitionSampler(vanilla,loaded.settings(),biomes,lookup.lookupOrThrow(Registries.NOISE),SEED,snapshot);var regional=ContinentWorldOverlay.combine(vanilla,loaded.settings(),sampler);
  // Bound snapshot must work even when the global getters have been emptied by another lifecycle stage.
  ZoneTerrain.set(null);ContinentTerrain.set(null);int[][] pts={{0,0},{-1,-1},{1000,1000},{4095,0},{4096,0},{4160,0},{4256,0},{4352,0},{-4097,-1},{-4161,-1},{-4257,-1},{-4353,-1},{8192,8192}};
  exact("actual-private-pack-region",regional,LevelHeightAccessor.create(-64,384),snapshot,pts);
  var c=column(regional,LevelHeightAccessor.create(-64,384),snapshot);int value=c.sample(4160,0);check(value!=Integer.MIN_VALUE,"regional sample exists");
  Object nextOwner=new Object();TerrainWorldSnapshot.begin(nextOwner,SEED);TerrainWorldSnapshot.publish(nextOwner,SEED,null,null);check(c.sample(4160,0)==Integer.MIN_VALUE,"cached regional sample rejects replaced world");TerrainWorldSnapshot.end(nextOwner);
  System.out.println("REGION actual private pack codec + production guide/router snapshot tested; standalone registry registration fixture");
 }
 static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static long[] measure(AmmoHeightColumn c,int x0){long tid=Thread.currentThread().getId(),cpu=MX.getCurrentThreadCpuTime(),allocation=MX.getThreadAllocatedBytes(tid);long hash=0;for(int tile=0;tile<4;tile++)for(int ix=0;ix<9;ix++)for(int iz=0;iz<9;iz++){int x=x0+tile*16+(ix==8?15:ix*2),z=-10000+(iz==8?15:iz*2);hash=hash*31+c.sample(x,z);}sink=hash;return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(tid)-allocation,hash};}
 static void benchmark(NoiseGeneratorSettings s)throws Exception{
  MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);var h=LevelHeightAccessor.create(-64,384);
  // Warm JIT and worker random state before separately measuring cold destination tiles and warm cache hits.
  for(int i=0;i<2;i++){var a=before(s,h,null);var b=column(s,h,null);measure(a,2000+i*128);measure(b,2000+i*128);}
  for(int round=0;round<3;round++){
   AmmoHeightColumn old=before(s,h,null);var fresh=column(s,h,null);old.sample(1234,5678);fresh.sample(1234,5678);int start=10000+round*128;
   long[] a,b;if((round&1)==0){a=measure(old,start);b=measure(fresh,start);}else{b=measure(fresh,start);a=measure(old,start);}check(a[2]==b[2],"benchmark exact 9x9 grid checksum");long[] warm=measure(fresh,start);check(warm[2]==a[2],"warm benchmark exact checksum");
   System.out.printf(Locale.ROOT,"BENCH round=%d points=324 beforeCPUms=%.3f afterColdCPUms=%.3f afterWarmCPUms=%.3f beforeBytes=%d afterColdBytes=%d afterWarmBytes=%d buffers=%d%n",round,a[0]/1e6,b[0]/1e6,warm[0]/1e6,a[1],b[1],warm[1],bufferCount(fresh));
  }
 }
 public static void main(String[] args)throws Exception{
  Thread.currentThread().setName("radaraddon-base-height-review-main");SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  // Forge defers this vanilla cache initialization until registry setup, absent from standalone Bootstrap.
  // Without it, blocksMotion falsely rejects stone and both samplers trivially return min height.
  int initialized=0;for(var block:BuiltInRegistries.BLOCK)for(var state:block.getStateDefinition().getPossibleStates()){state.initCache();initialized++;}
  check(Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(Blocks.STONE.defaultBlockState()),"real stone initialized as solid");
  check(!Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(Blocks.WATER.defaultBlockState())&&!Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(Blocks.AIR.defaultBlockState()),"water and air excluded from ocean floor");
  System.out.println("STANDALONE_FORGE_FIXTURE realBlockStateInitCache="+initialized+" stoneSolid=true waterSolid=false");
  lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
  NoiseGeneratorSettings overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
  for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END,NoiseGeneratorSettings.CAVES,NoiseGeneratorSettings.FLOATING_ISLANDS)){
   var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();
   exact(key.location().toString(),s,LevelHeightAccessor.create(n.minY(),n.height()),null,points);
   exact(key.location()+"-clipped",s,LevelHeightAccessor.create(n.minY()+7,37),null,points);
   exact(key.location()+"-empty-range",s,LevelHeightAccessor.create(n.minY(),0),null,new int[][]{{-1,-1},{16,16}});
  }
  evictionAndThreads(overworld);failureAndEpoch(overworld);regional(Path.of(args[0]),overworld);benchmark(overworld);
  System.out.println("PASS "+checks+" actual Minecraft ammo native-height checks; no live Level, chunk loading, Forge/Mixin launch or FPS claim");
 }
}
