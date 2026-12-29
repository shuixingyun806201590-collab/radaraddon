"""Existing cache/budget/loaded-only checks, with their original assertions retained.

The synthetic world has no collision/fluid shapes. Its RainSurface boundary rejects impacts
except for an opt-in flat pad used to check the shared wetness/spray budget.
Actual impact surfaces/pool and the combined 64-read budget are exercised with
official MC classes in tools/ai/weather_20261210/rain/run_java_checks.py.
"""
from pathlib import Path
import subprocess,tempfile,shutil
ROOT=Path(__file__).resolve().parents[2]
STUBS={
'com/yourname/radaraddon/weather/client/WetnessProbe.java':r'''package com.yourname.radaraddon.weather.client;
public final class WetnessProbe {
 public static void verify() {
  RainWetness field=new RainWetness();
  for (int t=0;t<24;t++) field.tick(t,0,1);
  if (Math.abs(field.value()-.5f)>.02f) throw new AssertionError("wetting half response");
  for (int t=0;t<170;t++) field.tick(24,0,1);
  float full=field.value();
  if (full<.99f) throw new AssertionError("saturation");
  for (int t=0;t<340;t++) field.tick(24,0,0);
  if (Math.abs(field.value()/full-.5f)>.02f) throw new AssertionError("evaporation");
  field.tick(9000,0,0);
  if (field.value()!=0) throw new AssertionError("old street after teleport");
  field.tick(9000,0,1);
  field.reset();
  if (field.value()!=0) throw new AssertionError("old world after logout");
 }
}''',
'net/minecraft/world/phys/Vec3.java':r'package net.minecraft.world.phys;public class Vec3{public double x,y,z;public double distanceTo(Vec3 b){return Math.sqrt((x-b.x)*(x-b.x)+(y-b.y)*(y-b.y)+(z-b.z)*(z-b.z));}}',
'com/yourname/radaraddon/weather/client/RainSurface.java':r'''package com.yourname.radaraddon.weather.client;
public final class RainSurface {
 public static boolean flatPad;
 double height;int kind;boolean openWater;
 boolean read(net.minecraft.world.level.Level level,net.minecraft.world.level.chunk.LevelChunk chunk,int bx,int bz,double px,double pz,int roof){
  if(!flatPad)return false;
  height=roof;kind=RainImpactPool.GROUND;return true;
 }
}''',
'com/yourname/radaraddon/weather/server/RegionalWeatherServer.java':r'package com.yourname.radaraddon.weather.server;public final class RegionalWeatherServer{public static com.yourname.radaraddon.weather.WeatherTimeline events;public static com.yourname.radaraddon.weather.WeatherTimeline timeline(net.minecraft.server.level.ServerLevel level){return events;}}',
'net/minecraft/core/BlockPos.java':r'package net.minecraft.core; public class BlockPos{protected int x,y,z;public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public static class MutableBlockPos extends BlockPos{public MutableBlockPos(){super(0,0,0);}public void set(int x,int y,int z){this.x=x;this.y=y;this.z=z;}}}',
'net/minecraft/world/level/biome/Biome.java':r'package net.minecraft.world.level.biome; import net.minecraft.core.BlockPos;public class Biome{public enum Precipitation{NONE,RAIN,SNOW}public Precipitation type=Precipitation.RAIN;public Precipitation getPrecipitationAt(BlockPos p){return type;}public Biome value(){return this;}}',
'net/minecraft/world/level/levelgen/Heightmap.java':r'package net.minecraft.world.level.levelgen;public final class Heightmap{public enum Types{MOTION_BLOCKING}}',
'net/minecraft/world/level/chunk/ChunkStatus.java':r'package net.minecraft.world.level.chunk;public final class ChunkStatus{public static final ChunkStatus FULL=new ChunkStatus();}',
'net/minecraft/world/level/chunk/ChunkAccess.java':r'package net.minecraft.world.level.chunk;public class ChunkAccess{}',
'net/minecraft/world/level/chunk/LevelChunk.java':r'package net.minecraft.world.level.chunk;import net.minecraft.world.level.biome.Biome;import net.minecraft.world.level.levelgen.Heightmap;public class LevelChunk extends ChunkAccess{public int roof=63;public final Biome biome=new Biome();public int getHeight(Heightmap.Types t,int x,int z){return roof;}public Biome getNoiseBiome(int x,int y,int z){return biome;}}',
'net/minecraft/world/level/chunk/ChunkSource.java':r'package net.minecraft.world.level.chunk;public class ChunkSource{public int reads;public boolean missing;public final LevelChunk chunk=new LevelChunk();public ChunkAccess getChunk(int x,int z,ChunkStatus status,boolean create){if(create)throw new AssertionError("chunk creation");reads++;return missing?null:chunk;}public LevelChunk getChunkNow(int x,int z){reads++;return missing?null:chunk;}}',
'net/minecraft/world/level/Level.java':r'package net.minecraft.world.level;import net.minecraft.world.level.chunk.ChunkSource;public class Level{public static final Object OVERWORLD=new Object();public Object dimension=OVERWORLD;public long time=1000;public boolean client;public final ChunkSource chunks=new ChunkSource();public Object dimension(){return dimension;}public boolean isClientSide(){return client;}public long getGameTime(){return time;}public int getMinBuildHeight(){return -64;}public ChunkSource getChunkSource(){return chunks;}}',
'net/minecraft/server/level/ServerLevel.java':r'package net.minecraft.server.level;public class ServerLevel extends net.minecraft.world.level.Level{public boolean live=true;public int getSeaLevel(){return 63;}}',
'net/minecraft/client/multiplayer/ClientLevel.java':r'package net.minecraft.client.multiplayer;public class ClientLevel extends net.minecraft.world.level.Level{public ClientLevel(){client=true;}}',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java':r'package com.yourname.radaraddon.vs2;public final class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}}',
'com/yourname/radaraddon/weather/WeatherConfig.java':r'package com.yourname.radaraddon.weather;public final class WeatherConfig{public static boolean enabled=true;public static boolean server(){return enabled;}}',
'org/lwjgl/BufferUtils.java':r'package org.lwjgl;public final class BufferUtils{public static java.nio.FloatBuffer createFloatBuffer(int n){return java.nio.FloatBuffer.allocate(n);}}'
}
JAVA=r"""
import com.yourname.radaraddon.weather.*;import com.yourname.radaraddon.weather.client.PrecipitationCache;
import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.BlockPos;import net.minecraft.world.level.biome.Biome;import java.nio.file.*;
public class RainProbe{
static int checks;static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
public static void main(String[] args)throws Exception{
 WeatherSample weather=new WeatherSample();int wetX=0,wetZ=0;boolean found=false;
 for(int i=0;i<10000;i++){int x=i*113-500000,z=i*47-250000;RegionalWeatherField.sample(1000,0,x,z,weather);if(weather.rain>.8){wetX=x;wetZ=z;found=true;break;}}
 ok(found,"wet region fixture found");ServerLevel server=new ServerLevel();BlockPos open=new BlockPos(wetX,70,wetZ);
 int drizzleX=0,drizzleZ=0,dryX=0,dryZ=0;boolean drizzleFound=false,dryFound=false;
 for(int i=0;i<10000&&(!drizzleFound||!dryFound);i++){int xx=i*113-500000,zz=i*47-250000;RegionalWeatherField.sample(1000,0,xx,zz,weather);
  if(!drizzleFound&&weather.rain>.12&&weather.rain<.18){drizzleX=xx;drizzleZ=zz;drizzleFound=true;}
  if(!dryFound&&weather.rain<.001){dryX=xx;dryZ=zz;dryFound=true;}}
 ok(drizzleFound&&dryFound,"natural drizzle and clear fixtures found");
 BlockPos drizzle=new BlockPos(drizzleX,70,drizzleZ),dry=new BlockPos(dryX,70,dryZ);
 ClientLevel rainClient=new ClientLevel();RegionalWeatherAccess.bindClient(rainClient,true);PrecipitationCache drizzleCache=new PrecipitationCache();
 ok(RegionalWeatherAccess.rainingAt(rainClient,open),"open client column");
 rainClient.chunks.chunk.roof=90;
 ok(!RegionalWeatherAccess.rainingAt(rainClient,open),"same tick roof update");
 rainClient.chunks.chunk.roof=63;
 rainClient.chunks.chunk.biome.type=Biome.Precipitation.SNOW;
 ok(!RegionalWeatherAccess.rainingAt(rainClient,open),"same tick biome update");
 rainClient.chunks.chunk.biome.type=Biome.Precipitation.RAIN;
 rainClient.chunks.missing=true;
 ok(!RegionalWeatherAccess.rainingAt(rainClient,open),"same tick chunk unload");
 rainClient.chunks.missing=false;
 ok(RegionalWeatherAccess.rainingAt(rainClient,open),"same tick reload");
 for(int t=0;t<8;t++){rainClient.time=1000+t;drizzleCache.update(rainClient,drizzleX,70,drizzleZ);}
 ok(drizzleCache.wet()&&drizzleCache.soundGain(drizzleX,70,drizzleZ)>0,"natural drizzle is visible and audible");
 ok(RegionalWeatherAccess.rainingAt(server,drizzle),"visible drizzle counts as local rain");
 ok(RegionalWeatherAccess.precipitationAt(server,drizzle),"drizzle surface precipitation enabled");
 server.chunks.chunk.roof=90;ok(!RegionalWeatherAccess.rainingAt(server,drizzle),"drizzle remains blocked by roof");server.chunks.chunk.roof=63;
 server.chunks.chunk.biome.type=Biome.Precipitation.SNOW;ok(!RegionalWeatherAccess.rainingAt(server,drizzle),"light snow is not rain");server.chunks.chunk.biome.type=Biome.Precipitation.RAIN;
 server.chunks.missing=true;ok(!RegionalWeatherAccess.rainingAt(server,drizzle),"drizzle never creates missing chunk");server.chunks.missing=false;
 ok(!RegionalWeatherAccess.rainingAt(server,dry)&&!RegionalWeatherAccess.precipitationAt(server,dry),"clear region has no precipitation");
 RegionalWeatherAccess.bindClient(null,false);
 ok(RegionalWeatherAccess.enabled(server),"server enabled");ok(RegionalWeatherAccess.rainingAt(server,open),"loaded exposed rain");
 server.chunks.chunk.roof=90;ok(!RegionalWeatherAccess.rainingAt(server,open),"roof blocks rain");server.chunks.chunk.roof=63;
 ok(RegionalWeatherAccess.precipitationAt(server,new BlockPos(wetX,400,wetZ)),"mountain precipitation inside cloud body");
 server.chunks.chunk.biome.type=Biome.Precipitation.SNOW;ok(!RegionalWeatherAccess.rainingAt(server,open),"snow is not rain");
 server.chunks.chunk.biome.type=Biome.Precipitation.NONE;ok(!RegionalWeatherAccess.rainingAt(server,open),"dry biome");server.chunks.chunk.biome.type=Biome.Precipitation.RAIN;
 server.chunks.missing=true;ok(!RegionalWeatherAccess.rainingAt(server,open),"unknown chunk not rainy/no load");server.chunks.missing=false;
 ok(!RegionalWeatherAccess.rainingAt(server,new BlockPos(wetX,4000,wetZ)),"above precipitation top dry");server.live=false;ok(!RegionalWeatherAccess.enabled(server),"fake server disabled");
 server.live=true;var events=new WeatherTimeline();events.add(800,wetX,63,wetZ,36);com.yourname.radaraddon.weather.server.RegionalWeatherServer.events=events;
 WeatherSample base=new WeatherSample(),after=new WeatherSample();RegionalWeatherField.sample(1000,0,wetX,wetZ,base);RegionalWeatherAccess.sample(server,0,wetX,wetZ,after);ok(after.rain<base.rain*.5,"nuclear clearing reduces rain at source");
 com.yourname.radaraddon.weather.server.RegionalWeatherServer.events=null;WeatherConfig.enabled=false;ok(!RegionalWeatherAccess.enabled(server),"server switch");WeatherConfig.enabled=true;
 ClientLevel client=new ClientLevel();ok(!RegionalWeatherAccess.enabled(client),"unsynchronised client fallback");RegionalWeatherAccess.bindClient(client,true);ok(RegionalWeatherAccess.enabled(client),"snapshot enables client");
 PrecipitationCache cache=new PrecipitationCache();
 for(int tick=0;tick<8;tick++){client.time=1000+tick;int before=client.chunks.reads;for(int frame=0;frame<20;frame++)cache.update(client,wetX,70,wetZ);ok(client.chunks.reads-before<=64,"per tick budget across many frames");}
 ok(cache.wet(),"wet columns");
 var limits=cache.upload();float highestTop=0;for(int i=0;i<PrecipitationLayout.COLUMNS;i++)highestTop=Math.max(highestTop,limits.get(i*4+2));
 ok(limits.remaining()==4096&&cache.instances()<=PrecipitationLayout.MAX_INSTANCES,"fixed two-grid stream");
 ok(cache.farLayers()==4&&cache.nearLayers()==16,"extreme rain activates both distance tiers");
 int farWet=0;for(int i=256;i<512;i++)if(limits.get(i*4+1)>0)farWet++;
 ok(farWet>120,"outer rain cells populated within budget");
 ok(drizzleCache.instances()<cache.instances(),"drizzle submits fewer instances");
 cache.update(client,wetX,highestTop+49,wetZ);ok(!cache.wet(),"above every precipitation top skips draw and prefix");
 cache.update(client,wetX,highestTop+46,wetZ);ok(cache.wet(),"partly visible precipitation top retained");
 cache.update(client,wetX,0,wetZ);ok(!cache.wet(),"all column roofs above visible rain span skips draw and prefix");
 cache.update(client,wetX,63,wetZ);ok(cache.wet(),"roof edge and outdoor upper rain remain visible");
 cache.update(client,wetX,70,wetZ);
 var data=cache.upload();for(int i=0;i<256;i++)ok(data.get(i*4)==64,"correct roof at warmed column");
 float outdoor=cache.soundGain(wetX,70,wetZ),indoor=cache.soundGain(wetX,60,wetZ);ok(outdoor>0&&indoor>0&&indoor<outdoor,"roof muffles sound");
 for(int tick=8;tick<80;tick++){client.time=1000+tick;int before=client.chunks.reads;
  for(int frame=0;frame<5;frame++)cache.update(client,wetX+tick*50+frame*8,70,wetZ-tick*21);
  ok(client.chunks.reads-before<=64,"1000m/s cache budget");}
 client.time++;cache.update(client,-29999900,70,29999900);data=cache.upload();int live=0;for(int i=0;i<PrecipitationLayout.COLUMNS;i++)if(data.get(i*4+1)!=0)live++;ok(live<=64,"teleport invalidates stale columns");
 cache.update(client,29999900,70,-29999900);data=cache.upload();
 for(int i=0;i<PrecipitationLayout.COLUMNS;i++)ok(data.get(i*4+1)==0,"no stale columns after same-tick teleport");
 client.chunks.chunk.biome.type=Biome.Precipitation.SNOW;
 for(int i=0;i<8;i++){client.time++;cache.update(client,wetX,70,wetZ);}
 data=cache.upload();for(int i=0;i<PrecipitationLayout.COLUMNS;i++)ok(data.get(i*4+1)<=0,"snow encoded independently");
 ok(cache.nearLayers()==2&&cache.farLayers()==0,"snow unchanged under rain LOD");
 ClientLevel other=new ClientLevel();other.chunks.chunk.roof=222;RegionalWeatherAccess.bindClient(other,true);cache.update(other,wetX,70,wetZ);
 data=cache.upload();for(int i=0;i<256;i++)if(data.get(i*4+1)!=0)ok(data.get(i*4)==223,"world swap never uses previous roof");
 RegionalWeatherAccess.bindClient(null,false);ok(!RegionalWeatherAccess.enabled(other)&&Float.isNaN(RegionalWeatherAccess.clientRain(other,1)),"logout fallback");
 cache.clear();ok(!cache.wet(),"cache clear");
 // Native and pack paths call the wet-ground atlas on opposite sides of
 // the rain survey. Exercise both orders including subframes and fast travel.
 ClientLevel pad=new ClientLevel();RegionalWeatherAccess.bindClient(pad,true);
 com.yourname.radaraddon.weather.client.RainSurface.flatPad=true;
 for(boolean wetFirst:new boolean[]{false,true}){
  PrecipitationCache survey=new PrecipitationCache();
  int peak=0,ground=0;
  for(int i=0;i<120;i++){
   pad.time=1000+i;pad.chunks.chunk.roof=i==66?90:63;
   int before=pad.chunks.reads;
   int wet=wetFirst?survey.takeWetColumns(pad,16):0;
   for(int f=0;f<5;f++)survey.update(pad,wetX+(i<95?0:i*10+f),70,wetZ);
   if(!wetFirst)wet=survey.takeWetColumns(pad,16);
   int reads=pad.chunks.reads-before+wet;
   peak=Math.max(peak,reads);
   ok(reads<=64,"wetness, roof, impacts and survey share 64 columns");
   ok(survey.instances()<=5632,"single fixed instance budget");
   ok(survey.upload().remaining()==4096,"fixed 16 KiB TBO");
   if(i>=15&&i<95)ok(wet==16,"stable 16 wet-ground samples");
   if(i==66)ok(survey.sheltered(),"camera shelter blocks procedural spray");
   if(i==67)ok(!survey.sheltered(),"camera reopens outside shelter");
   if(i==52){
    var stream=survey.upload();
    for(int at=PrecipitationLayout.COLUMNS*4;at<stream.limit();at+=8)
     if(stream.get(at+3)==com.yourname.radaraddon.weather.client.RainImpactPool.GROUND&&stream.get(at+7)==10)ground++;
   }
  }
  ok(ground>=80,"sustained heavy ground spray");
  System.out.println("Wet map first="+wetFirst+" peak columns="+peak+" spray records="+ground);
 }
 PrecipitationCache deck=new PrecipitationCache();
 deck.shipRoof((px,pz)->87.25);
 int landed=0;
 for(int i=0;i<60;i++){
  pad.time=1000+i;
  deck.update(pad,wetX,84,wetZ);
  var stream=deck.upload();
  for(int at=PrecipitationLayout.COLUMNS*4;at<stream.limit();at+=8){
   if(stream.get(at+3)==0)continue;
   if(stream.get(at+3)!=3 || Math.abs(stream.get(at+1)-87.262)>.001)throw new AssertionError("splash below deck");
   landed++;
  }
 }
 ok(landed>0,"ship deck carries impacts above native terrain");
 com.yourname.radaraddon.weather.client.RainSurface.flatPad=false;
 com.yourname.radaraddon.weather.client.WetnessProbe.verify();
 RegionalWeatherAccess.bindClient(null,false);
 for(long t:new long[]{0,1,9599,9600,Long.MAX_VALUE-1,Long.MIN_VALUE+1})for(boolean snow:new boolean[]{false,true}){
  float a=PrecipitationLayout.fallPhase(t,.5,snow);ok(a>=0&&a<1,"bounded ancient phase");}
 double last=PrecipitationLayout.fallPhase(9599,.99999,false),next=PrecipitationLayout.fallPhase(9600,0,false);ok(Math.min(Math.abs(next-last),1-Math.abs(next-last))<.00001,"fall cycle continuous");
 StringBuilder csv=new StringBuilder("ox,oz,column,x,z,hashLow,hashHigh\n");
 int[][] origins={{-8,-8},{7499900,-7499900},{-7499900,7499900},{-1234,5678}};
 for(int[] origin:origins){for(int i=0;i<256;i++){int x=origin[0]+i%16,z=origin[1]+i/16,h=PrecipitationLayout.hash(x,z);
  double px=PrecipitationLayout.x(x,z),pz=PrecipitationLayout.z(x,z);ok(px>=x*4.&&px<(x+1)*4.&&pz>=z*4.&&pz<(z+1)*4.,"column remains in exact sampled cell");
  csv.append(origin[0]).append(',').append(origin[1]).append(',').append(i).append(',').append(px-origin[0]*4.-32).append(',').append(pz-origin[1]*4.-32).append(',').append(h&65535).append(',').append(h>>>16).append('\n');}}
 Files.writeString(Path.of(args[0],"precipitation-layout-oracle.csv"),csv.toString());
 System.out.println("PASS "+checks+" precipitation checks; strict 64-column/tick bound including high speed and teleport; wet fixture="+wetX+","+wetZ);
}}
"""
if __name__=='__main__':
 out=ROOT/'build/weather-tests';out.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory(prefix='regional-rain-') as td:
  td=Path(td)
  for name,text in STUBS.items():
   p=td/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
  (td/'RainProbe.java').write_text(JAVA,encoding='utf8')
  sources=[p for p in (ROOT/'src/main/java/com/yourname/radaraddon/weather').glob('*.java') if p.name not in {'WeatherConfig.java','RadioWeather.java'}]+[ROOT/'src/main/java/com/yourname/radaraddon/weather/client'/name for name in ['PrecipitationCache.java','RainImpactPool.java','RainAudioSample.java','RainWetness.java']]+list(td.rglob('*.java'))
  r=subprocess.run([shutil.which('javac'),'--release','17','-encoding','UTF-8','-d',str(td),*[str(p) for p in sources]],capture_output=True,text=True);assert r.returncode==0,r.stderr
  r=subprocess.run([shutil.which('java'),'-cp',str(td),'RainProbe',str(out)],capture_output=True,text=True)
  (out/'precipitation-test.txt').write_text(r.stdout+r.stderr,encoding='utf8');print(r.stdout+r.stderr,end='');assert r.returncode==0
