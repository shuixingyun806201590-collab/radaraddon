import com.yourname.radaraddon.campaign.road.*;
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
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.*;
import java.lang.reflect.*;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;

/** Real production road before/after; explicit standalone block initialization; no live Forge claim. */
public class RoadHeightCacheReview {
 static int checks,findings;static long seed=12345;static HolderLookup.Provider lookup;static BiomeSource biomes;static Block airSolid;
 static final LevelHeightAccessor HEIGHT=LevelHeightAccessor.create(-64,384);
 static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static volatile long sink;
 static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
 static RoadTerrain road(NoiseGeneratorSettings s,LevelHeightAccessor h,TerrainWorldSnapshot snapshot,boolean before)throws Exception{
  Class<?> c=Class.forName("com.yourname.radaraddon.campaign.CampaignRoadNoise"+(before?"Before":""));Constructor<?> ctor=c.getDeclaredConstructors()[0];ctor.setAccessible(true);
  return (RoadTerrain)ctor.newInstance(biomes,Holder.direct(s),lookup.lookupOrThrow(Registries.NOISE),seed,h,RoadArea.open(),Thread.currentThread(),snapshot);
 }
 static int[][] points={{0,0},{-1,-1},{-17,15},{16,-16},{12345,54321},{-33175,3825},{-32781,2761},{100000,100000}};
 static void exact(String label,NoiseGeneratorSettings s,LevelHeightAccessor h)throws Exception{
  var random=RandomState.create(s,lookup.lookupOrThrow(Registries.NOISE),seed);var gen=new NoiseBasedChunkGenerator(biomes,Holder.direct(s));var columns=new ContinentNativeColumns(s,random,h);var old=road(s,h,null,true);var current=road(s,h,null,false);int wet=0;
  for(int[] p:points){int x=p[0],z=p[1];int floor=gen.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,h,random),surface=gen.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,h,random);
   check(columns.surfaceHeight(x,z)==surface,label+" surface-first native exact");check(columns.floorHeight(x,z)==floor,label+" floor after surface exact");
   check(current.floor(x,z)==floor&&current.surface(x,z)==surface,label+" road separate methods native exact");
   int[] a=old.column(x,z),b=current.column(x,z,8);check(Arrays.equals(a,b),label+" road fine column exact "+Arrays.toString(p)+" before="+Arrays.toString(a)+" after="+Arrays.toString(b));check(Arrays.equals(a,current.column(x,z,32)),label+" coarse column unchanged");
   if(surface>floor)wet++;
  }
  for(int i=points.length-1;i>=0;i--){int[] p=points[i];check(Arrays.equals(old.column(p[0],p[1]),current.column(p[0],p[1],8)),label+" reverse cached result");}
  if(label.equals("overworld"))check(wet>0,"actual liquid surface above seabed represented");
  System.out.println("EXACT recipe="+label+" points="+points.length+" waterColumns="+wet);
 }
 static ContinentGuide guide()throws Exception{
  Constructor<?> ctor=ContinentGuide.class.getDeclaredConstructors()[0];ctor.setAccessible(true);double[] xs={-1024,1024,1024,-1024},zs={-1024,-1024,1024,1024};
  // Explicit immutable river data exercises the real lookup/surface logic without generating a world's rivers.
  return (ContinentGuide)ctor.newInstance(seed,xs,zs,-1024d,-1024d,64,64,32f,new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[]{-16,0,16},new float[]{0,0,0},new float[]{16,16,16},new float[]{100,100,100},new int[]{0,3});
 }
 static void riverAndLifecycle(NoiseGeneratorSettings s)throws Exception{
  var guide=guide();double[] xs=guide.polygonX(),zs=guide.polygonZ();var table=ZoneDistanceTable.build(xs,zs,(x,z)->Math.max(Math.abs(x),Math.abs(z))-1024);
  Object owner=new Object();TerrainWorldSnapshot.begin(owner,seed);TerrainWorldSnapshot.publish(owner,seed,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,seed);var old=road(s,HEIGHT,snapshot,true);var current=road(s,HEIGHT,snapshot,false);
  for(int[] p:new int[][]{{0,0},{-16,0},{0,7},{0,8},{0,9},{2048,2048}}){int[] a=old.column(p[0],p[1]),b=current.column(p[0],p[1],8);check(Arrays.equals(a,b),"river/bank/outside column exact");check(old.surface(p[0],p[1])==current.surface(p[0],p[1]),"river separate surface exact");}
  check(current.column(0,0,8)[1]>=101&&ContinentSurface.riverWater(guide,0,8)==Integer.MIN_VALUE,"river +1 correction and dry exact bank retained");
  var worker=Executors.newSingleThreadExecutor();try{check(worker.submit(()->{try{current.column(0,0,8);return false;}catch(IllegalStateException ex){return TerrainWorldSnapshot.bound()==null;}}).get(),"wrong owner rejected with scope restoration");}finally{worker.shutdown();}
  check(TerrainWorldSnapshot.bound()==null,"normal road scope released");TerrainWorldSnapshot.end(owner);for(RoadTerrain r:new RoadTerrain[]{old,current})try{r.column(0,0,8);throw new AssertionError("stale road accepted");}catch(IllegalStateException good){checks++;}
  System.out.println("RIVER immutable fixture real guide lookup/river adjustment; owner and stale-cache gates pass");
 }
 static NoiseGeneratorSettings custom(NoiseGeneratorSettings s,BlockState block){var r=s.noiseRouter();DensityFunction f=DensityFunctions.yClampedGradient(0,120,-1,1);
  return new NoiseGeneratorSettings(s.noiseSettings(),block,Blocks.WATER.defaultBlockState(),new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),f,r.veinToggle(),r.veinRidged(),r.veinGap()),s.surfaceRule(),s.spawnTarget(),63,true,false,false,false);
 }
 static void unusualAirSolid(NoiseGeneratorSettings s)throws Exception{
  // Same legal Block properties a mod can register: air=true and forceSolidOn=true.
  check(airSolid.defaultBlockState().isAir()&&airSolid.defaultBlockState().blocksMotion(),"real custom air-solid properties fixture valid");
  var settings=custom(s,airSolid.defaultBlockState());var old=road(settings,HEIGHT,null,true);var current=road(settings,HEIGHT,null,false);int[] a=old.column(0,0),b=current.column(0,0,8);
  if(!Arrays.equals(a,b)){findings++;System.out.println("SEMANTIC_DIFFERENCE custom-air-solid old="+Arrays.toString(a)+" new="+Arrays.toString(b));}
  else check(true,"air-solid old/new column exact");
  check(a[0]>a[1]&&a[1]==HEIGHT.getMinBuildHeight(),"old first-solid early exit actually exercised");check(current.surface(0,0)==old.surface(0,0)&&current.surface(0,0)>a[1],"standalone surface remains native even when paired old scan omitted it");
  System.out.println("AIR_SOLID actual registered custom block old="+Arrays.toString(a)+" new="+Arrays.toString(b)+" independentSurface="+current.surface(0,0));
 }
 static void spacingContract(NoiseGeneratorSettings s)throws Exception{
  var current=road(s,HEIGHT,null,false);Field columns=current.getClass().getDeclaredField("columns");columns.setAccessible(true);
  current.column(0,0);for(int step:new int[]{-1,0,16,32,Integer.MAX_VALUE})current.column(0,0,step);check(columns.get(current)==null,"coarse and unspecified never construct native columns");
  current.column(0,0,8);check(columns.get(current)!=null,"fine grid selects sparse native columns");
  class Spy implements RoadTerrain {int step,x,z,calls;public int floor(int x,int z){throw new AssertionError("split floor");}public int surface(int x,int z){throw new AssertionError("split surface");}public boolean blocked(int x,int z){return false;}public int[] column(int x,int z,int step){this.step=step;this.x=x;this.z=z;calls++;return new int[]{80,90};}}
  Spy spy=new Spy();RoadHeights fine=new RoadHeights(spy,8),coarse=fine.withCell(32);fine.at(-2,3);check(spy.step==8&&spy.x==-12&&spy.z==28,"fine entry preserves exact cell centre and spacing");coarse.fine(-99,101);check(spy.step==32&&spy.x==-99&&spy.z==101,"coarse entry forwards spacing without changing coordinate");fine.fine(-99,101);check(spy.calls==2,"coarse/fine memo remains coordinate-only and shared");
  int[] pair={5,12},calls={0};RoadTerrain legacy=new RoadTerrain(){public int floor(int x,int z){return 5;}public int surface(int x,int z){return 12;}public boolean blocked(int x,int z){return false;}public int[] column(int x,int z){calls[0]++;return pair;}};
  check(legacy.column(3,4,8)==pair&&calls[0]==1,"other terrain default forwards two-argument override unchanged");new RoadHeights(legacy,8).fine(3,4);check(calls[0]==2,"real RoadHeights keeps legacy implementation dispatch");
  System.out.println("SPACING coarse no native allocation; actual grid coordinates/hints/shared memo/default dispatch pass");
 }
 static void shuffledAndEviction(NoiseGeneratorSettings s)throws Exception{
  var gen=new NoiseBasedChunkGenerator(biomes,Holder.direct(s));var state=RandomState.create(s,lookup.lookupOrThrow(Registries.NOISE),seed);var current=road(s,HEIGHT,null,false);List<int[]> points=new ArrayList<>();
  int[] order={15,0,7,4,3,12,8,1,14,5,11,2,13,6,10,9};for(int i=0;i<64;i++)points.add(new int[]{-32+order[i%16],-16+order[(i/16*5+i*3)%16]});
  Map<Long,int[]> expected=new HashMap<>();for(int[] p:points){long key=((long)p[0]<<32)|(p[1]&0xffffffffL);expected.put(key,new int[]{gen.getBaseHeight(p[0],p[1],Heightmap.Types.OCEAN_FLOOR_WG,HEIGHT,state),gen.getBaseHeight(p[0],p[1],Heightmap.Types.WORLD_SURFACE_WG,HEIGHT,state)});}
  for(int round=0;round<3;round++){Collections.shuffle(points,new Random(44+round));for(int[] p:points){int[] want=expected.get(((long)p[0]<<32)|(p[1]&0xffffffffL));check(Arrays.equals(want,current.column(p[0],p[1],8)),"single column shuffled slice rewind matches native pair");}}
  Field field=current.getClass().getDeclaredField("columns");field.setAccessible(true);var nativeColumns=(ContinentNativeColumns)field.get(current);Method count=ContinentNativeColumns.class.getDeclaredMethod("bufferCount");count.setAccessible(true);Method builds=ContinentNativeColumns.class.getDeclaredMethod("builds");builds.setAccessible(true);
  for(int i=0;i<67;i++){int x=20000+i*32,z=-17;int[] pair=current.column(x,z,8);check(pair[0]==gen.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,HEIGHT,state)&&pair[1]==gen.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,HEIGHT,state),"single-column eviction stream exact");check((int)count.invoke(nativeColumns)<=64,"single-column LRU cap retained");}
  long before=(long)builds.invoke(nativeColumns);current.column(points.get(0)[0],points.get(0)[1],8);check((long)builds.invoke(nativeColumns)==before+1,"evicted tile rebuilt");
  System.out.println("CACHE shuffled negative tile/slice rewind and 67-tile eviction exact cap=64");
 }
 static long[] measure(RoadTerrain road,int step){long tid=Thread.currentThread().getId(),cpu=MX.getCurrentThreadCpuTime(),allocation=MX.getThreadAllocatedBytes(tid);long sum=0;
  var heights=new RoadHeights(road,step);for(int ix=0;ix<16;ix++)for(int iz=0;iz<16;iz++){int[] c=heights.fine(10000+ix*step,-10000+iz*step);sum=sum*31+c[0];sum=sum*31+c[1];}sink=sum;return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(tid)-allocation,sum};
 }
 static void benchmark(NoiseGeneratorSettings s)throws Exception{
  MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);measure(road(s,HEIGHT,null,true),8);measure(road(s,HEIGHT,null,false),8);
  for(int step:new int[]{32,8,2})for(int round=0;round<3;round++){
   var old=road(s,HEIGHT,null,true);var current=road(s,HEIGHT,null,false);old.column(-1234,5678);current.column(-1234,5678);long[] a,b;
   if((round&1)==0){a=measure(old,step);b=measure(current,step);}else{b=measure(current,step);a=measure(old,step);}check(a[2]==b[2],"benchmark exact road column checksum");
   System.out.printf(Locale.ROOT,"ROAD_BENCH step=%d round=%d points=256 beforeCPUms=%.3f afterCPUms=%.3f beforeBytes=%d afterBytes=%d%n",step,round,a[0]/1e6,b[0]/1e6,a[1],b[1]);
  }
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();
  // Standalone fixture registration before bootstrap freezes registries. Bootstrap's guard normally
  // becomes true immediately before registry initialization; reproduce only that registration phase.
  if(!Arrays.asList(args).contains("--bench-only")){Field boot=Bootstrap.class.getDeclaredField("isBootstrapped");boot.setAccessible(true);boot.setBoolean(null,true);try{airSolid=Registry.register(BuiltInRegistries.BLOCK,new net.minecraft.resources.ResourceLocation("height_review","air_solid"),new Block(BlockBehaviour.Properties.of().air().forceSolidOn()));}finally{boot.setBoolean(null,false);}}
  Bootstrap.bootStrap();for(var b:BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();check(Blocks.STONE.defaultBlockState().blocksMotion()&&!Blocks.WATER.defaultBlockState().blocksMotion(),"real state caches initialized");
  lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));var overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
  if(Arrays.asList(args).contains("--bench-only")){benchmark(overworld);return;}
  for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END,NoiseGeneratorSettings.CAVES,NoiseGeneratorSettings.FLOATING_ISLANDS)){
   var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();exact(key.location().getPath(),s,LevelHeightAccessor.create(n.minY(),n.height()));exact(key.location().getPath()+"-clipped",s,LevelHeightAccessor.create(n.minY()+16,64));exact(key.location().getPath()+"-empty",s,LevelHeightAccessor.create(n.minY(),0));
  }
  exact("default-air-water",custom(overworld,Blocks.AIR.defaultBlockState()),HEIGHT);riverAndLifecycle(overworld);spacingContract(overworld);shuffledAndEviction(overworld);unusualAirSolid(overworld);if(!Arrays.asList(args).contains("--checks-only"))benchmark(overworld);
  System.out.println("ROAD_REVIEW checks="+checks+" semanticFindings="+findings+"; native MC without game/Mixin launch");if(findings!=0)throw new AssertionError("real custom road semantics differ");
 }
}
