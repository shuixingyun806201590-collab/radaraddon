package com.yourname.radaraddon.weather;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Common weather decisions with no client class references or synchronous chunk creation/wait. */
public final class RegionalWeatherAccess {
 private static volatile Level clientWorld;
 private static volatile boolean clientEnabled;
 private static volatile WeatherTimeline clientTimeline;
 private static final ThreadLocal<WeatherImpulseSample> IMPULSE=ThreadLocal.withInitial(WeatherImpulseSample::new);
 private static float rainBefore,rainNow,thunderBefore,thunderNow;
 private static final ThreadLocal<RainColumn> COLUMN=ThreadLocal.withInitial(RainColumn::new);
 private RegionalWeatherAccess(){}
 public static void bindClient(Level level,boolean enabled){clientEnabled=false;if(clientWorld!=level){rainBefore=rainNow=thunderBefore=thunderNow=0;}clientWorld=level;clientEnabled=enabled;}
 public static void bindTimeline(WeatherTimeline timeline){clientTimeline=timeline;}
 public static void sample(Level level,double partial,double x,double z,WeatherSample out){
  RegionalWeatherField.sample(level.getGameTime(),partial,x,z,out);
  WeatherTimeline timeline=level==clientWorld?clientTimeline:level instanceof ServerLevel server?com.yourname.radaraddon.weather.server.RegionalWeatherServer.timeline(server):null;
  if(timeline!=null&&timeline.size()>0){var effect=IMPULSE.get();timeline.sample(level.getGameTime(),partial,x,out.cloudBase+300,z,effect);out.rain*=Math.min(1,effect.densityScale);}
 }
 public static boolean enabled(Level level){
  if(level==null || level.dimension()!=Level.OVERWORLD)return false;
  if(level.isClientSide())return level==clientWorld&&clientEnabled;
  return level instanceof ServerLevel server && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(server) && WeatherConfig.server();
 }
 public static void clientAtmosphere(float rain,float thunder){rainBefore=rainNow;thunderBefore=thunderNow;rainNow+=(rain-rainNow)*.15f;thunderNow+=(thunder-thunderNow)*.15f;}
 // Render-only director preview. Keep both the regional timeline and vanilla interpolation untouched.
 private static Level previewWorld;
 private static float previewRain,previewThunder;
 public static void previewFrame(Level level,float rain,float thunder){
  previewWorld=level;
  previewRain=rain;
  previewThunder=thunder;
 }
 public static float clientRain(Level level,float partial){
  if(level!=null&&level==previewWorld)return previewRain;
  return level==clientWorld&&clientEnabled?rainBefore+(rainNow-rainBefore)*Math.max(0,Math.min(1,partial)):Float.NaN;
 }
 public static float clientThunder(Level level,float partial){
  if(level!=null&&level==previewWorld)return previewThunder;
  return level==clientWorld&&clientEnabled?thunderBefore+(thunderNow-thunderBefore)*Math.max(0,Math.min(1,partial)):Float.NaN;
 }
 public static LevelChunk loaded(Level level,int x,int z){
  if(level instanceof ServerLevel server)return server.getChunkSource().getChunkNow(x>>4,z>>4);
  if(level==clientWorld){var chunk=level.getChunkSource().getChunk(x>>4,z>>4,ChunkStatus.FULL,false);return chunk instanceof LevelChunk full?full:null;}
  return null;
 }
 // Entity.isInRain checks feet and head on the same column. Only the base
 // field is deterministic for (game time,x,z). Never memoize chunk, roof or biome.
 private static WeatherSample column(Level level,BlockPos pos){
  RainColumn column=COLUMN.get();
  var timeline=clientTimeline;
  if(level==clientWorld && (timeline==null || timeline.size()==0))
   return column.base(level.getGameTime(),pos.getX(),pos.getZ());
  column.valid=false;
  sample(level,0,pos.getX(),pos.getZ(),column.value);
  return column.value;
 }
 public static boolean precipitationAt(Level level,BlockPos pos){
  var weather=column(level,pos);
  return weather.rain>RegionalWeatherField.PRECIPITATION_THRESHOLD && pos.getY()<=RegionalWeatherField.precipitationTop(weather);
 }
 public static boolean stormingAt(Level level,BlockPos pos){
  if(!rainingAt(level,pos))return false;
  return COLUMN.get().value.storm>.65;
 }
 public static boolean rainingAt(Level level,BlockPos pos){
  LevelChunk chunk=loaded(level,pos.getX(),pos.getZ());if(chunk==null)return false;
  var weather=column(level,pos);
  if(weather.rain<=RegionalWeatherField.PRECIPITATION_THRESHOLD || pos.getY()>RegionalWeatherField.precipitationTop(weather) || pos.getY()<chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,pos.getX()&15,pos.getZ()&15)+1)return false;
  return chunk.getNoiseBiome(pos.getX()>>2,pos.getY()>>2,pos.getZ()>>2).value().getPrecipitationAt(pos)==Biome.Precipitation.RAIN;
 }
}
