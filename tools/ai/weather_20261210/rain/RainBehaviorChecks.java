package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.util.Map;
import sun.misc.Unsafe;

/** MC API and block/fluid/shape logic are real; world/chunk scheduling is a controlled boundary. */
public final class RainBehaviorChecks {
 static int checks;
 static final Unsafe UNSAFE=unsafe();
 static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static Unsafe unsafe(){try{Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);return (Unsafe)f.get(null);}catch(Exception e){throw new AssertionError(e);}}
 static <T>T allocate(Class<T> type){try{return type.cast(UNSAFE.allocateInstance(type));}catch(Exception e){throw new AssertionError(e);}}
 static Holder<Biome> biome(float temperature,boolean precipitation){
  return Holder.direct(new Biome.BiomeBuilder().hasPrecipitation(precipitation).temperature(temperature).downfall(.8f)
   .specialEffects(new BiomeSpecialEffects.Builder().waterColor(4159204).waterFogColor(329011).fogColor(12638463).skyColor(7907327).build())
   .generationSettings(BiomeGenerationSettings.EMPTY).mobSpawnSettings(MobSpawnSettings.EMPTY).build());
 }
 static final class ProbeWorld extends ClientLevel {
  long time;ProbeChunks chunks;
  private ProbeWorld(){super(null,null,null,null,0,0,null,null,false,0);}
  @Override public long getGameTime(){return time;}
  @Override public int getMinBuildHeight(){return -64;}
  @Override public int getHeight(){return 384;}
  @Override public boolean isClientSide(){return true;}
  @Override public net.minecraft.resources.ResourceKey<Level> dimension(){return Level.OVERWORLD;}
  @Override public ClientChunkCache getChunkSource(){return chunks;}
  @Override public BlockState getBlockState(BlockPos p){throw new AssertionError("visual requested world block read instead of loaded-only view");}
  @Override public FluidState getFluidState(BlockPos p){throw new AssertionError("visual requested world fluid read instead of loaded-only view");}
 }
 static final class ProbeChunks extends ClientChunkCache {
  ProbeChunk chunk;int reads;boolean missing;
  private ProbeChunks(){super(null,3);}
  @Override public LevelChunk getChunk(int x,int z,ChunkStatus status,boolean create){
   ok(!create&&status==ChunkStatus.FULL,"only already-loaded full chunks requested");reads++;if(missing)return null;
   chunk.location=new ChunkPos(x,z);return chunk;
  }
 }
 static final class ProbeChunk extends LevelChunk {
  int roof;BlockState material;Holder<Biome> biome;ChunkPos location;
  private ProbeChunk(){super((Level)null,new ChunkPos(0,0));}
  @Override public int getHeight(Heightmap.Types type,int x,int z){return roof;}
  @Override public ChunkPos getPos(){return location;}
  @Override public Holder<Biome> getNoiseBiome(int x,int y,int z){return biome;}
  @Override public BlockState getBlockState(BlockPos p){
   ok((p.getX()>>4)==location.x&&(p.getZ()>>4)==location.z,"surface stays in its loaded chunk");
   return p.getY()==roof?material:Blocks.AIR.defaultBlockState();
  }
  @Override public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
  @Override public Map<BlockPos,net.minecraft.world.level.block.entity.BlockEntity> getBlockEntities(){return Map.of();}
 }
 static ProbeWorld world(){
  ProbeWorld w=allocate(ProbeWorld.class);w.time=1000;w.chunks=allocate(ProbeChunks.class);w.chunks.chunk=allocate(ProbeChunk.class);
  w.chunks.chunk.roof=63;w.chunks.chunk.material=Blocks.STONE.defaultBlockState();w.chunks.chunk.biome=biome(.8f,true);w.chunks.chunk.location=new ChunkPos(0,0);
  RegionalWeatherAccess.bindClient(w,true);return w;
 }
 static void tick(PrecipitationCache cache,ProbeWorld w,double x,double y,double z){w.time++;int before=w.chunks.reads;for(int f=0;f<12;f++)cache.update(w,x,y,z);ok(w.chunks.reads-before<=64,"columns and impacts share 64 total loaded-column calls across all frames");}
 static int count(FloatBuffer data,int kind){int count=0;for(int i=0;i<PrecipitationLayout.IMPACTS;i++)if(data.get(PrecipitationLayout.COLUMNS*4+i*8+3)==kind)count++;return count;}
 static void bootstrap(){
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  // Forge prepares state caches after registry freeze. Standalone bootstrap omits that phase.
  for(var block:java.util.List.of(Blocks.WATER,Blocks.STONE_SLAB,Blocks.STONE_STAIRS,Blocks.STONE,Blocks.LAVA,Blocks.AIR))
   block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
  // Forge keeps intrusive holders on the fluid instances. Bind those exact
  // references, the same ones used by FluidState.is in the production path.
  for(var water:java.util.List.of(net.minecraft.world.level.material.Fluids.WATER,net.minecraft.world.level.material.Fluids.FLOWING_WATER))
   water.builtInRegistryHolder().bindTags(java.util.List.of(net.minecraft.tags.FluidTags.WATER));
  for(var lava:java.util.List.of(net.minecraft.world.level.material.Fluids.LAVA,net.minecraft.world.level.material.Fluids.FLOWING_LAVA))
   lava.builtInRegistryHolder().bindTags(java.util.List.of(net.minecraft.tags.FluidTags.LAVA));
 }
 static void asymmetricSurfaceChecks(ProbeWorld w,RainSurface surface){
  RainSurfaceView view=new RainSurfaceView();view.bind(w.chunks.chunk,w.getMinBuildHeight(),w.getHeight());
  try{
   for(Direction facing:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}){
    w.chunks.chunk.material=Blocks.STONE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
    var boxes=w.chunks.chunk.material.getCollisionShape(view,new BlockPos(2,63,2)).toAabbs();
    for(double x:new double[]{.2,.8})for(double z:new double[]{.2,.8}){
     // Independent X/Z box-intersection oracle: do not repeat VoxelShape.max's axis ordering.
     double top=Double.NEGATIVE_INFINITY;
     for(var box:boxes)if(x>=box.minX&&x<box.maxX&&z>=box.minZ&&z<box.maxZ)top=Math.max(top,box.maxY);
     ok(surface.read(w,w.chunks.chunk,2,2,2+x,2+z,64)&&surface.kind==RainImpactPool.GROUND
       &&Math.abs(surface.height-(63+top+.012))<1e-6,"asymmetric stair height facing="+facing+" x="+x+" z="+z);
    }
   }
  }finally{view.clear();}
 }
 public static void main(String[] args){
  bootstrap();
  ok(PrecipitationLayout.layers(0)==0&&PrecipitationLayout.layers(.02f)==8&&PrecipitationLayout.layers(.25f)==8
    &&PrecipitationLayout.layers(.5f)==12&&PrecipitationLayout.layers(1)==16,"dry, drizzle, steady rain and storm instance counts");
  ProbeWorld light=world();WeatherSample drizzle=new WeatherSample();boolean lightFound=false;
  for(int i=0;i<10000;i++){
   int x=i*113-500000,z=i*47-250000;
   RegionalWeatherField.sample(1000,0,x,z,drizzle);
   if(drizzle.rain<.02||drizzle.rain>.04)continue;
   PrecipitationCache drops=new PrecipitationCache();
   for(int t=0;t<20;t++)tick(drops,light,x,66,z);
   ok(count(drops.upload(),RainImpactPool.GROUND)>=9,"drizzle sparks visible ground splashes within original budget");
   light.chunks.chunk.material=Blocks.WATER.defaultBlockState();
   for(int t=0;t<16;t++)tick(drops,light,x,66,z);
   ok(count(drops.upload(),RainImpactPool.WATER)>=16,"drizzle produces visible water rings");
   // A frame may arrive after all 16-tick rings have expired. A new batch
   // must include expanded rings, not just brand-new subpixel centres.
   light.time+=19;
   tick(drops,light,x,66,z);
   FloatBuffer batch=drops.upload();
   int mature=0;
   for(int at=PrecipitationLayout.COLUMNS*4;at<batch.limit();at+=8){
    if(batch.get(at+3)!=RainImpactPool.WATER)continue;
    int age=Math.floorMod(light.time-(int)batch.get(at+4),4096);
    if(age>=4&&age<12)mature++;
   }
   ok(mature>=8,"sparse frames retain several visible drizzle rings");
   lightFound=true;break;
  }
  ok(lightFound,"natural light rain fixture found");
  ProbeWorld w=world();WeatherSample sample=new WeatherSample();int wetX=0,wetZ=0;boolean found=false;
  for(int i=0;i<10000;i++){int x=i*113-500000,z=i*47-250000;RegionalWeatherField.sample(1000,0,x,z,sample);if(sample.rain>.9){wetX=x;wetZ=z;found=true;break;}}
  ok(found,"stable actual weather fixture found");PrecipitationCache cache=new PrecipitationCache();
  for(int t=0;t<12;t++)tick(cache,w,wetX,66,wetZ);
  FloatBuffer data=cache.upload();ok(data.remaining()==4096,"complete 16384-byte stream includes 256 impact records");
  ok(cache.wet()&&cache.impacts()&&count(data,RainImpactPool.GROUND)>0,"actual production cache emits visible ground events");
  for(int i=0;i<PrecipitationLayout.IMPACTS;i++)if(data.get(PrecipitationLayout.COLUMNS*4+i*8+3)==RainImpactPool.GROUND)ok(Math.abs(data.get(PrecipitationLayout.COLUMNS*4+i*8+1)-64.012)<.0001,"ground event follows actual collision top");
  w.chunks.chunk.material=Blocks.WATER.defaultBlockState();
  ok(w.chunks.chunk.material.getFluidState().is(net.minecraft.tags.FluidTags.WATER),"Water tag bound for MC fixture");
  for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);
  data=cache.upload();ok(count(data,RainImpactPool.WATER)>0&&count(data,RainImpactPool.GROUND)==0,"water rings replace old ground events after bounded lifetime: "+count(data,RainImpactPool.WATER)+"/"+count(data,RainImpactPool.GROUND));
  for(int i=0;i<PrecipitationLayout.IMPACTS;i++)if(data.get(PrecipitationLayout.COLUMNS*4+i*8+3)==RainImpactPool.WATER)ok(Math.abs(data.get(PrecipitationLayout.COLUMNS*4+i*8+1)-(63+8./9+.012))<.0001,"water event follows actual fluid height");
  int distant=0;
  for(int i=0;i<PrecipitationLayout.IMPACTS;i++){
   int at=PrecipitationLayout.COLUMNS*4+i*8;
   if(data.get(at+3)!=RainImpactPool.WATER)continue;
   double d=Math.hypot(data.get(at)+cache.originX()*4.-wetX,data.get(at+2)+cache.originZ()*4.-wetZ);
   ok(d<=32,"splash pool bounded by 32 blocks");if(d>18)distant++;
  }
  ok(distant>0,"production cache emits real distant water impacts");
  // Simulate sparse client frames over an exposed pond. The view only
  // biases new arrivals. Turning twice in the same tick cannot move them.
  cache.impactView(180,3);
  w.time+=19;
  tick(cache,w,wetX,66,wetZ);
  data=cache.upload();
  int rings=0,ahead=0;
  for(int i=PrecipitationLayout.COLUMNS*4;i<data.limit();i+=8){
   if(data.get(i+3)!=RainImpactPool.WATER)continue;
   rings++;
   double dx=data.get(i)+cache.originX()*4.-wetX,dz=data.get(i+2)+cache.originZ()*4.-wetZ;
   if(dz<0&&Math.abs(dx)<-1.25*dz)ahead++;
  }
  ok(rings>PrecipitationLayout.IMPACT_BUDGET&&ahead>=12,"storm reuses exposed water samples in the visible arc");
  float[] frozen=new float[data.remaining()];data.get(frozen);
  cache.impactView(0,3);cache.update(w,wetX,66,wetZ);
  ok(cache.upload().equals(FloatBuffer.wrap(frozen)),"turning cannot teleport existing ripples");
  RainSurface surface=new RainSurface();w.chunks.chunk.location=new ChunkPos(0,0);
  w.chunks.chunk.material=Blocks.STONE_SLAB.defaultBlockState();
  ok(surface.read(w,w.chunks.chunk,2,2,2.3,2.7,64)&&surface.kind==RainImpactPool.GROUND&&Math.abs(surface.height-63.512)<.0001,"actual half slab collision height");
  w.chunks.chunk.material=Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED,true);
  ok(surface.read(w,w.chunks.chunk,2,2,2.3,2.7,64)&&surface.kind==RainImpactPool.WATER,"exposed waterlogged lower slab uses water surface");
  ok(!surface.openWater,"waterlogged blocks cannot borrow a second splash location");
  w.chunks.chunk.material=w.chunks.chunk.material.setValue(BlockStateProperties.SLAB_TYPE,SlabType.TOP);
  ok(surface.read(w,w.chunks.chunk,2,2,2.3,2.7,64)&&surface.kind==RainImpactPool.GROUND,"solid top slab above fluid gets ground splash");
  w.chunks.chunk.material=Blocks.LAVA.defaultBlockState();ok(!surface.read(w,w.chunks.chunk,2,2,2.3,2.7,64),"lava never gets water ripple");
  w.chunks.chunk.material=Blocks.AIR.defaultBlockState();ok(!surface.read(w,w.chunks.chunk,2,2,2.3,2.7,64),"empty collision and fluid get no floating impact");
  asymmetricSurfaceChecks(w,surface);
  w.chunks.chunk.material=Blocks.STONE.defaultBlockState();
  cache.impactBudget(0);for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);ok(!cache.impacts(),"minimal particles expire all old events without spawning");
  cache.impactBudget(8);w.chunks.missing=true;for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);ok(!cache.impacts(),"unloaded terrain never creates impact or loads a chunk");
  RainAudioSample audio=new RainAudioSample();for(int i=0;i<256;i++)ok(!cache.soundPoint(i,wetX,66,wetZ,audio)&&!audio.valid,"unloaded samples cannot become rain sound sources");
  w.chunks.missing=false;w.chunks.chunk.biome=biome(-.7f,true);for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);ok(!cache.impacts(),"snow never gets rain splash/ripples");
  w.chunks.chunk.biome=biome(.8f,false);for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);ok(!cache.impacts(),"dry biome never gets impact");
  w.chunks.chunk.biome=biome(.8f,true);w.chunks.chunk.roof=90;for(int t=0;t<20;t++)tick(cache,w,wetX,66,wetZ);ok(!cache.impacts(),"roof far above camera emits no indoor floor impacts");
  w.chunks.chunk.roof=63;for(int t=0;t<10;t++)tick(cache,w,wetX,66,wetZ);ok(cache.impacts(),"valid exposed ground resumes events");
  for(int i=0;i<70;i++)tick(cache,w,wetX+i*50,66,wetZ-i*27);
  tick(cache,w,-29999900,66,29999900);ok(cache.upload().remaining()==4096,"world-border teleport keeps fixed stream size");
  ProbeWorld other=world();other.chunks.missing=true;cache.update(other,wetX,66,wetZ);ok(!cache.impacts()&&!cache.matches(w)&&cache.matches(other),"world switch clears old event pool and world identity");
  cache.clear();ok(!cache.wet()&&!cache.impacts()&&!cache.matches(other),"actual clear path resets all effects and references");
  RainImpactPool pool=new RainImpactPool();for(int i=0;i<10000;i++)pool.add(i,64,i,RainImpactPool.WATER,1,i,100);
  ok(pool.count()==256,"event capacity stays 256 under overflow");pool.expire(116);ok(pool.count()==0,"all finite events expire including overwritten ones");
  pool.add(1,64,2,RainImpactPool.GROUND,1,2,200);pool.expire(199);ok(pool.count()==0,"time rewind discards old event");
  for(long t:new long[]{0,1,42,43,127,128,1599,1600,Long.MAX_VALUE-1,Long.MIN_VALUE+1})for(boolean snow:new boolean[]{false,true}){
   float phase=PrecipitationLayout.fallPhase(t,.5,snow);ok(phase>=0&&phase<1,"bounded ancient phase");PrecipitationLayout.fallCycle(t,.5,snow);
  }
  ok(PrecipitationLayout.fallCycle(42,.6,false)==0&&PrecipitationLayout.fallCycle(42,.7,false)==1,"rain cycle carry includes fractional tick at 128/3");
  ok(PrecipitationLayout.fallCycle(85,.3,false)==1&&PrecipitationLayout.fallCycle(85,.4,false)==2,"rain second carry does not wait for next whole tick");
  ok(PrecipitationLayout.fallCycle(533,.3,true)==0&&PrecipitationLayout.fallCycle(533,.4,true)==1,"snow cycle carry includes fractional tick at 1600/3");
  ok(PrecipitationLayout.MAX_INSTANCES==5632&&PrecipitationLayout.STREAM_FLOATS*4==16384,"all rain and impact work counted in fixed budgets");
  System.out.println("PASS rain_behavior_checks="+checks+" actualMC=BlockState,FluidState,VoxelShape,Biome,ClientLevel,LevelChunk controlledBoundary=world/chunk scheduling liveGame=false");
 }
}
