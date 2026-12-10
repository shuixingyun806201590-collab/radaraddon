import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.util.KeyDispatchDataCodec;
import java.lang.reflect.*;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Actual production city sampler, real MC height oracle; no simulated Level or live Mixin claim. */
public class CityHeightCacheReview {
 static int checks;static final long SEED=12345;static HolderLookup.Provider lookup;static BiomeSource biomes;
 static final LevelHeightAccessor HEIGHT=LevelHeightAccessor.create(-64,384);
 static Class<?> city;static Constructor<?> ctor;static Method height,gen;static Field columns;
 static final Heightmap.Types FLOOR=Heightmap.Types.OCEAN_FLOOR_WG,SURFACE=Heightmap.Types.WORLD_SURFACE_WG;
 static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static volatile long sink;
 static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static Object sampler(NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snap,boolean rivers)throws Exception{return ctor.newInstance(s,lookup.lookupOrThrow(Registries.NOISE),SEED,h,snap,rivers);}
 static int sample(Object sampler,int x,int z,Heightmap.Types type)throws Exception{try{return (int)height.invoke(sampler,x,z,type);}catch(InvocationTargetException e){if(e.getCause() instanceof RuntimeException r)throw r;throw e;}}
 static class Before {
  final NoiseBasedChunkGenerator generator;final RandomState random;final LevelHeightAccessor h;final TerrainWorldSnapshot snap;final boolean rivers;
  Before(NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snap,boolean rivers){this.h=h;this.snap=snap;this.rivers=rivers;generator=new NoiseBasedChunkGenerator(biomes,Holder.direct(s));try(var scope=snap==null?null:TerrainWorldSnapshot.bind(snap)){random=RandomState.create(s,lookup.lookupOrThrow(Registries.NOISE),SEED);}}
  int height(int x,int z,Heightmap.Types type){try(var scope=snap==null?null:TerrainWorldSnapshot.bind(snap)){int v=generator.getBaseHeight(x,z,type,h,random);if(type==SURFACE&&rivers&&snap!=null&&snap.table()!=null&&snap.table().distance(x,z)<=ContinentRegion.INNER)v=ContinentSurface.height(snap.guide(),x,z,v);if(snap!=null&&!snap.isCurrent())throw new IllegalStateException("stale oracle");return v;}}
 }
 static int[][] points={{0,0},{-1,-1},{-17,15},{16,-16},{12345,54321},{-33175,3825},{-32781,2761},{100000,100000}};
 static void exact(String name,NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snap,boolean rivers)throws Exception{
  var before=new Before(s,h,snap,rivers);var after=sampler(s,h,snap,rivers);int wet=0;
  for(int[] p:points){int f=before.height(p[0],p[1],FLOOR),t=before.height(p[0],p[1],SURFACE);check(sample(after,p[0],p[1],SURFACE)==t,name+" surface first");check(sample(after,p[0],p[1],FLOOR)==f,name+" floor second");if(t>f)wet++;}
  for(int i=points.length-1;i>=0;i--){int[] p=points[i];check(sample(after,p[0],p[1],FLOOR)==before.height(p[0],p[1],FLOOR),name+" cached floor reverse");check(sample(after,p[0],p[1],SURFACE)==before.height(p[0],p[1],SURFACE),name+" cached surface reverse");}
  if(name.equals("overworld"))check(wet>0,"real nonempty water/land fixture");System.out.println("CITY_EXACT "+name+" wet="+wet);
 }
 static void lifecycleAndThreads(NoiseGeneratorSettings s)throws Exception{
  Constructor<?> g=ContinentGuide.class.getDeclaredConstructors()[0];g.setAccessible(true);double[] xs={-1024,1024,1024,-1024},zs={-1024,-1024,1024,1024};var guide=(ContinentGuide)g.newInstance(SEED,xs,zs,-1024d,-1024d,64,64,32f,new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[]{-16,0,16},new float[]{0,0,0},new float[]{16,16,16},new float[]{100,100,100},new int[]{0,3});var table=ZoneDistanceTable.build(guide.polygonX(),guide.polygonZ(),(x,z)->Math.max(Math.abs(x),Math.abs(z))-1024);Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide);var snap=TerrainWorldSnapshot.capture(owner,SEED);
  exact("river-overworld",s,HEIGHT,snap,true);exact("river-not-overworld",s,HEIGHT,snap,false);
  var shared=sampler(s,HEIGHT,snap,true);check(sample(shared,0,0,SURFACE)>=101,"actual river surface +1");var old=new Before(s,HEIGHT,snap,true);for(int z:new int[]{7,8,9,2048})check(sample(shared,0,z,SURFACE)==old.height(0,z,SURFACE),"river edge/outside");
  var pool=Executors.newFixedThreadPool(2);var barrier=new CyclicBarrier(2);try{List<Future<Boolean>> results=new ArrayList<>();for(int i=0;i<2;i++)results.add(pool.submit(()->{barrier.await();var oracle=new Before(s,HEIGHT,snap,true);for(int[] p:points)if(sample(shared,p[0],p[1],FLOOR)!=oracle.height(p[0],p[1],FLOOR)||sample(shared,p[0],p[1],SURFACE)!=oracle.height(p[0],p[1],SURFACE))return false;return TerrainWorldSnapshot.bound()==null;}));for(var r:results)check(r.get(),"simultaneous worker exact and scope released");}finally{pool.shutdown();}
  var map=(Map<?,?>)columns.get(shared);check(map.size()==3&&new HashSet<>(map.values()).size()==3,"main plus 2 workers have distinct native caches");
  try{sample(shared,0,0,Heightmap.Types.MOTION_BLOCKING);throw new AssertionError("unsupported height accepted");}catch(IllegalArgumentException good){checks++;}
  TerrainWorldSnapshot.end(owner);try{sample(shared,0,0,FLOOR);throw new AssertionError("stale hit accepted");}catch(IllegalStateException good){checks++;}check(TerrainWorldSnapshot.bound()==null,"stale scope clean");
  System.out.println("CITY_LIFECYCLE current/stale, river boundary, unsupported type, simultaneous separate workers pass");
 }
 record Action(AtomicReference<Runnable> once) implements DensityFunction {
  public double compute(FunctionContext c){Runnable r=once.getAndSet(null);if(r!=null)r.run();return c.blockY()<64?1:-1;}public void fillArray(double[] a,ContextProvider p){p.fillAllDirectly(a,this);}public DensityFunction mapAll(Visitor v){return v.apply(this);}public double minValue(){return -1;}public double maxValue(){return 1;}public KeyDispatchDataCodec<? extends DensityFunction> codec(){throw new UnsupportedOperationException("explicit callback fixture");}
 }
 static void interrupted(NoiseGeneratorSettings s)throws Exception{
  var action=new AtomicReference<Runnable>();var r=s.noiseRouter();var controlled=new NoiseGeneratorSettings(s.noiseSettings(),s.defaultBlock(),s.defaultFluid(),new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),new Action(action),r.veinToggle(),r.veinRidged(),r.veinGap()),s.surfaceRule(),s.spawnTarget(),s.seaLevel(),s.disableMobGeneration(),s.aquifersEnabled(),s.oreVeinsEnabled(),s.useLegacyRandomSource());
  Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,null,null);var snap=TerrainWorldSnapshot.capture(owner,SEED);var actual=sampler(controlled,HEIGHT,snap,false);
  action.set(()->{throw new IllegalStateException("intentional density fail");});try{sample(actual,0,0,FLOOR);throw new AssertionError("density failure swallowed");}catch(IllegalStateException good){checks++;}check(TerrainWorldSnapshot.bound()==null,"density failure releases binding");check(sample(actual,0,0,FLOOR)>HEIGHT.getMinBuildHeight(),"failure tile retries");
  action.set(()->TerrainWorldSnapshot.end(owner));try{sample(actual,10000,10000,SURFACE);throw new AssertionError("post-sample stale returned");}catch(IllegalStateException good){checks++;}check(TerrainWorldSnapshot.bound()==null,"post-sample stale releases binding");
  System.out.println("CITY_INTERRUPTED density exception retry and mid-sample world close rejected");
 }
 static void realMemo(NoiseGeneratorSettings s)throws Exception{
  Object actual=sampler(s,HEIGHT,null,false);var memo=new ConcurrentHashMap<Long,Integer>();var before=new Before(s,HEIGHT,null,false);
  for(int[] p:new int[][]{{-1,-1},{-8,-8},{-9,7},{0,0},{7,7},{8,8}}){int x=p[0],z=p[1];for(var type:new Heightmap.Types[]{FLOOR,SURFACE}){long tag=type==FLOOR?0:1L<<62;int got=(int)gen.invoke(null,null,actual,memo,x,z,type,tag);check(got==before.height(x&~7,z&~7,type),"actual CampaignCities.gen preserves negative grid, coordinates, type");}}
  check(memo.size()==8,"actual memo shares cells without merging floor/surface");System.out.println("CITY_ENTRY actual CampaignCities.gen 8-grid memo and floor/surface tags pass");
 }
 static void regional(NoiseGeneratorSettings vanilla,String pack)throws Exception{
  double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};var table=ZoneDistanceTable.build(xs,zs,(x,z)->Math.max(Math.abs(x),Math.abs(z))-4096);var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snap=TerrainWorldSnapshot.capture(owner,SEED);
  var loaded=PrivateTerrainFixture.load(java.nio.file.Path.of(pack));var transition=new ContinentTransitionSampler(vanilla,loaded.settings(),biomes,lookup.lookupOrThrow(Registries.NOISE),SEED,snap);var settings=ContinentWorldOverlay.combine(vanilla,loaded.settings(),transition);ZoneTerrain.set(null);ContinentTerrain.set(null);
  int[][] saved=points;try{points=new int[][]{{0,0},{-1,-1},{1000,1000},{4095,0},{4096,0},{4160,0},{4256,0},{4352,0},{-4097,-1},{-4161,-1},{-4257,-1},{-4353,-1},{8192,8192}};exact("actual-private-region",settings,HEIGHT,snap,true);}finally{points=saved;TerrainWorldSnapshot.end(owner);}
  System.out.println("CITY_REGION actual pack codec/router, production guide and mainland/transition/outside double heights pass");
 }
 static long[] measure(Object after,Before before)throws Exception{long tid=Thread.currentThread().getId(),cpu=MX.getCurrentThreadCpuTime(),bytes=MX.getThreadAllocatedBytes(tid),hash=0;for(int ix=0;ix<16;ix++)for(int iz=0;iz<16;iz++){int x=10000+ix*8,z=-10000+iz*8;int f=after==null?before.height(x,z,FLOOR):sample(after,x,z,FLOOR),t=after==null?before.height(x,z,SURFACE):sample(after,x,z,SURFACE);hash=hash*31+f;hash=hash*31+t;}sink=hash;return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(tid)-bytes,hash};}
 static void benchmark(NoiseGeneratorSettings s)throws Exception{
  MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);measure(null,new Before(s,HEIGHT,null,false));measure(sampler(s,HEIGHT,null,false),null);
  for(int i=0;i<3;i++){var old=new Before(s,HEIGHT,null,false);var fresh=sampler(s,HEIGHT,null,false);old.height(1234,5678,FLOOR);sample(fresh,1234,5678,FLOOR);long[] a,b;if(i%2==0){a=measure(null,old);b=measure(fresh,null);}else{b=measure(fresh,null);a=measure(null,old);}check(a[2]==b[2],"8-grid paired benchmark checksum");System.out.printf(Locale.ROOT,"CITY_BENCH grid=8 points=256 queries=512 round=%d beforeCPUms=%.3f afterCPUms=%.3f beforeBytes=%d afterBytes=%d%n",i,a[0]/1e6,b[0]/1e6,a[1],b[1]);}
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();for(var b:BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();check(Blocks.STONE.defaultBlockState().blocksMotion()&&!Blocks.WATER.defaultBlockState().blocksMotion(),"state caches initialized");lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
  city=Class.forName("com.yourname.radaraddon.campaign.CampaignCityNoise");ctor=city.getDeclaredConstructors()[0];ctor.setAccessible(true);height=city.getDeclaredMethod("height",int.class,int.class,Heightmap.Types.class);height.setAccessible(true);columns=city.getDeclaredField("columns");columns.setAccessible(true);
  gen=Class.forName("com.yourname.radaraddon.campaign.CampaignCities").getDeclaredMethod("gen",net.minecraft.server.level.ServerLevel.class,city,ConcurrentHashMap.class,int.class,int.class,Heightmap.Types.class,long.class);gen.setAccessible(true);
  var overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
  for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END,NoiseGeneratorSettings.CAVES,NoiseGeneratorSettings.FLOATING_ISLANDS)){var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();exact(key.location().getPath(),s,LevelHeightAccessor.create(n.minY(),n.height()),null,false);exact(key.location().getPath()+"-clipped",s,LevelHeightAccessor.create(n.minY()+16,64),null,false);}
  lifecycleAndThreads(overworld);interrupted(overworld);realMemo(overworld);regional(overworld,args[0]);benchmark(overworld);System.out.println("PASS CITY checks="+checks+" actual production methods + standalone MC; no live ServerLevel capture or Forge/Mixin equivalence claim");
 }
}
