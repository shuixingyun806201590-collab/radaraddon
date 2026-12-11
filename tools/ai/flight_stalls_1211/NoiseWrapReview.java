import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.mixin.NoiseChunkWrappedAccess;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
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

/** Original Minecraft objects/columns; only the accessor interface is bridged outside a Forge launch. */
public class NoiseWrapReview {
 static int checks;static volatile long sink;static volatile Object objectSink;
 static final long SEED=12345;
 static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
 static HolderLookup.Provider lookup;static BiomeSource biomes;
 static void check(boolean condition,String why){checks++;if(!condition)throw new AssertionError(why);}
 static Map<DensityFunction,DensityFunction> cache(NoiseChunk n){return ((NoiseChunkWrappedAccess)n).radaraddon$wrapped();}
 static RandomState random(NoiseGeneratorSettings s){return RandomState.create(s,lookup.lookupOrThrow(Registries.NOISE),SEED);}
 static final class FailureDensity implements DensityFunction {
  final RuntimeException failure=new IllegalStateException("deliberate real FlatCache density failure");boolean fail=true;
  public double compute(FunctionContext c){if(fail)throw failure;return .25;}
  public void fillArray(double[] values,ContextProvider p){p.fillAllDirectly(values,this);}
  public DensityFunction mapAll(Visitor v){return v.apply(this);}
  public double minValue(){return .25;}public double maxValue(){return .25;}
  public KeyDispatchDataCodec<? extends DensityFunction> codec(){throw new UnsupportedOperationException();}
 }
 static void semantics(NoiseGeneratorSettings s){
  var r=random(s);var before=NoiseWrapEntry.make(s,r,false);var after=NoiseWrapEntry.make(s,r,true);
  check(cache(before)!=cache(after)&&cache(before).size()>0&&cache(after).size()==cache(before).size(),"constructor virtual dispatch uses initialized per-instance cache");
  for(boolean current:new boolean[]{false,true}){
   var n=current?after:before;var map=cache(n);var key=DensityFunctions.constant(.123456789);
   check(NoiseWrapEntry.wrap(n,key,current)==key&&map.get(key)==key,"miss stores actual original object");
   check(NoiseWrapEntry.wrap(n,key,current)==key,"hit retains same object");
   var equal=DensityFunctions.constant(.123456789);check(key!=equal&&key.equals(equal),"real record equal distinct key fixture");
   check(NoiseWrapEntry.wrap(n,equal,current)==key,"HashMap equality preserved");
   map.put(key,null);check(NoiseWrapEntry.wrap(n,key,current)==key&&map.get(key)==key,"null mapping retains computeIfAbsent creation");
   map.remove(null);check(NoiseWrapEntry.wrap(n,null,current)==null&&!map.containsKey(null),"null result not cached");
   var density=new FailureDensity();var marker=DensityFunctions.flatCache(density);
   try{NoiseWrapEntry.wrap(n,marker,current);throw new AssertionError("expected density failure");}catch(RuntimeException e){check(e==density.failure&&!map.containsKey(marker),"original exception identity and no failed cache insertion");}
   density.fail=false;var wrapped=NoiseWrapEntry.wrap(n,marker,current);check(wrapped!=marker&&wrapped.compute(new DensityFunction.SinglePointContext(0,0,0))==.25,"failure retries normal native wrapper");
   check(NoiseWrapEntry.wrap(n,marker,current)==wrapped,"native marker wrapper identity retained");
  }
  System.out.println("SEMANTICS real constructor/cache hit/miss/equal-key/null/FlatCache exception/retry PASS");
 }
 static final int[][] POINTS={{0,0},{-1,-1},{16,-16},{-17,15},{128,128},{4096,-4096},{12345,54321},{-33175,3825}};
 static void exact(String name,NoiseGeneratorSettings s,LevelHeightAccessor h)throws Exception{
  var r=random(s);var generator=new NoiseBasedChunkGenerator(biomes,Holder.direct(s));var old=new ContinentNativeColumnsBefore(s,r,h);var fresh=new ContinentNativeColumns(s,r,h);
  int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
  for(int[] p:POINTS)for(var kind:new Heightmap.Types[]{Heightmap.Types.OCEAN_FLOOR_WG,Heightmap.Types.WORLD_SURFACE_WG}){
   int x=p[0],z=p[1],expected=generator.getBaseHeight(x,z,kind,h,r);
   int a=kind==Heightmap.Types.OCEAN_FLOOR_WG?old.floorHeight(x,z):old.surfaceHeight(x,z),b=kind==Heightmap.Types.OCEAN_FLOOR_WG?fresh.floorHeight(x,z):fresh.surfaceHeight(x,z);
   check(a==expected&&b==expected,name+" native output x="+x+" z="+z+" kind="+kind+" expected="+expected+" before="+a+" after="+b);min=Math.min(min,b);max=Math.max(max,b);
  }
  for(int i=POINTS.length-1;i>=0;i--){var p=POINTS[i];check(old.floorHeight(p[0],p[1])==fresh.floorHeight(p[0],p[1]),name+" warm reverse");}
  System.out.printf("HEIGHT recipe=%s bounds=%d/%d min=%d max=%d nativeOracle=true%n",name,h.getMinBuildHeight(),h.getHeight(),min,max);
 }
 static Map<?,?> localCache(ContinentNativeColumns c)throws Exception{
  Field f=ContinentNativeColumns.class.getDeclaredField("buffers");f.setAccessible(true);Map<?,?> buffers=(Map<?,?>)((ThreadLocal<?>)f.get(c)).get();
  Object buffer=buffers.values().iterator().next();Field noise=buffer.getClass().getDeclaredField("noise");noise.setAccessible(true);return cache((NoiseChunk)noise.get(buffer));
 }
 static void threads(NoiseGeneratorSettings s)throws Exception{
  var shared=new ContinentNativeColumns(s,random(s),LevelHeightAccessor.create(-64,384));var pool=Executors.newFixedThreadPool(2);var barrier=new CyclicBarrier(2);
  try{List<Future<Map<?,?>>> results=new ArrayList<>();for(int i=0;i<2;i++)results.add(pool.submit(()->{barrier.await();int floor=shared.floorHeight(16,-16);var g=new NoiseBasedChunkGenerator(biomes,Holder.direct(s));if(floor!=g.getBaseHeight(16,-16,Heightmap.Types.OCEAN_FLOOR_WG,LevelHeightAccessor.create(-64,384),random(s)))throw new AssertionError("thread native output");return localCache(shared);}));Map<?,?> a=results.get(0).get(),b=results.get(1).get();check(a!=b&&a.size()==b.size()&&!a.isEmpty(),"actual thread-local buffers retain independent wrapper maps");}
  finally{pool.shutdown();pool.awaitTermination(10,TimeUnit.SECONDS);}
 }
 static long[] measure(NoiseGeneratorSettings s,RandomState r,boolean after,int start){
  long id=Thread.currentThread().getId(),cpu=MX.getCurrentThreadCpuTime(),bytes=MX.getThreadAllocatedBytes(id),sum=0;
  var h=LevelHeightAccessor.create(-64,384);var old=after?null:new ContinentNativeColumnsBefore(s,r,h);var fresh=after?new ContinentNativeColumns(s,r,h):null;
  for(int tile=0;tile<4;tile++)for(int dx:new int[]{0,7,15})for(int dz:new int[]{0,7,15}){int x=start+tile*16+dx,z=-10000+dz;sum=sum*31+(after?fresh.floorHeight(x,z):old.floorHeight(x,z));sum=sum*31+(after?fresh.surfaceHeight(x,z):old.surfaceHeight(x,z));}
  sink=sum;return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(id)-bytes,sum};
 }
 static long[] hits(NoiseChunk n,DensityFunction key,boolean after){long id=Thread.currentThread().getId(),bytes=MX.getThreadAllocatedBytes(id),cpu=MX.getCurrentThreadCpuTime();for(int i=0;i<300000;i++)objectSink=NoiseWrapEntry.wrap(n,key,after);return new long[]{MX.getCurrentThreadCpuTime()-cpu,MX.getThreadAllocatedBytes(id)-bytes};}
 static void bench(NoiseGeneratorSettings s){
  MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);var r=random(s);
  for(int i=0;i<2;i++){measure(s,r,false,10000+i*256);measure(s,r,true,10000+i*256);}
  for(int round=0;round<3;round++){long[] a,b;if((round&1)==0){a=measure(s,r,false,20000+round*256);b=measure(s,r,true,20000+round*256);}else{b=measure(s,r,true,20000+round*256);a=measure(s,r,false,20000+round*256);}check(a[2]==b[2],"allocation workload native checksum");System.out.printf(Locale.ROOT,"ALLOC_NATIVE round=%d tiles=4 points=36 beforeBytes=%d afterBytes=%d beforeCPUms=%.3f afterCPUms=%.3f%n",round,a[1],b[1],a[0]/1e6,b[0]/1e6);}
  var a=NoiseWrapEntry.make(s,r,false);var b=NoiseWrapEntry.make(s,r,true);var key=DensityFunctions.constant(.3456789);NoiseWrapEntry.wrap(a,key,false);NoiseWrapEntry.wrap(b,key,true);
  hits(a,key,false);hits(b,key,true);for(int i=0;i<3;i++){var x=hits(a,key,false);var y=hits(b,key,true);System.out.printf(Locale.ROOT,"ALLOC_HIT round=%d calls=300000 beforeBytes=%d afterBytes=%d beforeCPUms=%.3f afterCPUms=%.3f%n",i,x[1],y[1],x[0]/1e6,y[0]/1e6);}
 }
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();int initialized=0;for(var block:BuiltInRegistries.BLOCK)for(var state:block.getStateDefinition().getPossibleStates()){state.initCache();initialized++;}
  check(Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(Blocks.STONE.defaultBlockState())&&!Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(Blocks.WATER.defaultBlockState()),"real solid caches initialized");
  System.out.println("STANDALONE explicit accessor-only bridge; realBlockStateInitCache="+initialized+"; no Forge lifecycle/Mixin or FPS claim");
  lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
  var overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();semantics(overworld);
  for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END)){var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();exact(key.location().toString(),s,LevelHeightAccessor.create(n.minY(),n.height()));exact(key.location()+"-clipped",s,LevelHeightAccessor.create(n.minY()+7,37));}
  var loaded=PrivateTerrainFixture.load(Path.of(args[0]));
  double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};
  var table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();
  Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
  try(var scope=TerrainWorldSnapshot.bind(snapshot)){exact("actual-private-pack-bound-guide",loaded.settings(),LevelHeightAccessor.create(-64,384));}
  finally{TerrainWorldSnapshot.end(owner);}
  threads(overworld);bench(overworld);
  System.out.println("PASS "+checks+" actual NoiseChunk cache and native height checks; accessor-only standalone bridge, not full Mixin launch");
 }
}
