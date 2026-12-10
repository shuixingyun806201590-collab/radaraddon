package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.*;
import java.nio.FloatBuffer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.lwjgl.BufferUtils;

/** At most 64 column/impact candidates per tick combined; no world lookups during GPU drawing. */
public final class PrecipitationCache {
 private final int[] cellX=new int[256],cellZ=new int[256];
 private final boolean[] valid=new boolean[256],loaded=new boolean[256];
 private final float[] data=new float[1024];
 private final WeatherSample sample=new WeatherSample();
 private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
 private final FloatBuffer upload=BufferUtils.createFloatBuffer(PrecipitationLayout.STREAM_FLOATS);
 private final RainImpactPool impacts=new RainImpactPool();
 private final RainSurface surface=new RainSurface();
 private static final int[] ORDER=new int[256];
 static{Integer[] values=new Integer[256];for(int i=0;i<256;i++)values[i]=i;
  java.util.Arrays.sort(values,java.util.Comparator.comparingInt(i->{int x=i%16-8,z=i/16-8;return x*x+z*z;}));
  for(int i=0;i<256;i++)ORDER[i]=values[i];}
 private ClientLevel world;
 private long tick=Long.MIN_VALUE;
 private int remaining,refresh,originX,originZ,revision,impactBudget=8;
 private boolean wet;
 public int originX(){return originX;}public int originZ(){return originZ;}public int revision(){return revision;}public boolean wet(){return wet;}
 public boolean impacts(){return impacts.count()>0;}
 public void impactBudget(int budget){impactBudget=Math.max(0,Math.min(8,budget));}
 public boolean matches(ClientLevel level){return level!=null&&world==level;}
 public void clear(){java.util.Arrays.fill(valid,false);java.util.Arrays.fill(loaded,false);java.util.Arrays.fill(data,0);impacts.clear();world=null;tick=Long.MIN_VALUE;revision++;wet=false;}
 public void update(ClientLevel level,double x,double y,double z){
  if(world!=level){clear();world=level;}
  boolean newTick=tick!=level.getGameTime();
  if(newTick){tick=level.getGameTime();remaining=64;}
  originX=Math.floorDiv((int)Math.floor(x),4)-8;originZ=Math.floorDiv((int)Math.floor(z),4)-8;
  boolean changed=false;
  for(int ordered:ORDER){int cx=originX+ordered%16,cz=originZ+ordered/16,slot=PrecipitationLayout.slot(cx,cz);
   if(!valid[slot]||cellX[slot]!=cx||cellZ[slot]!=cz){
    if(remaining>0){read(level,cx,cz,slot,y);remaining--;}
    else {valid[slot]=loaded[slot]=false;data[slot*4+1]=0;}
    changed=true;
   }
  }
  // Once the new footprint is filled, rotate through old roof/biome samples without exceeding the same budget.
  int refreshes=Math.min(16,remaining);
  for(int i=0;i<refreshes;i++){int local=refresh++&255,cx=originX+local%16,cz=originZ+local/16;
   read(level,cx,cz,PrecipitationLayout.slot(cx,cz),y);remaining--;changed=true;}
  // Shader centres are confined to eyeY +/- 48m. A column with no overlap
  // cannot emit a visible quad; skip the entire draw/prefix request if none overlap.
  // Keep a conservative margin: never cull a partially visible vertical interval.
  wet=false;for(int i=0;i<256;i++)if(valid[i] && Math.abs(data[i*4+1])>RegionalWeatherField.PRECIPITATION_THRESHOLD
    && y+48.0>=data[i*4]+1.5 && y-48.0<=data[i*4+2]){wet=true;break;}
  if(newTick){
   changed|=impacts.expire(tick);
   int tries=wet?Math.min(impactBudget,remaining):0;
   for(int i=0;i<tries;i++){remaining--;changed|=impact(level,x,y,z,i);}
  }
  if(changed)revision++;
 }
 private void read(ClientLevel level,int cx,int cz,int slot,double eyeY){
  double x=PrecipitationLayout.x(cx,cz),z=PrecipitationLayout.z(cx,cz);int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
  RegionalWeatherAccess.sample(level,0,x,z,sample);
  var chunk=RegionalWeatherAccess.loaded(level,bx,bz);
  int roof=level.getMinBuildHeight();float amount=(float)sample.rain;
  if(chunk!=null){roof=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1;
   pos.set(bx,Math.max(roof,(int)Math.floor(eyeY)),bz);
   var type=chunk.getNoiseBiome(bx>>2,pos.getY()>>2,bz>>2).value().getPrecipitationAt(pos);
   if(type==Biome.Precipitation.NONE)amount=0;else if(type==Biome.Precipitation.SNOW)amount=-amount;
  }
  cellX[slot]=cx;cellZ[slot]=cz;valid[slot]=true;loaded[slot]=chunk!=null;int at=slot*4;
  data[at]=roof;data[at+1]=amount;data[at+2]=(float)RegionalWeatherField.precipitationTop(sample);data[at+3]=(float)sample.storm;
 }
 private boolean impact(ClientLevel level,double eyeX,double eyeY,double eyeZ,int ordinal){
  int hash=PrecipitationLayout.hash((int)tick+ordinal*731,(int)(tick>>>32)^0x68bc21eb);
  double x=eyeX+((hash&65535)/65536.0-.5)*18,z=eyeZ+((hash>>>16)/65536.0-.5)*18;
  if((x-eyeX)*(x-eyeX)+(z-eyeZ)*(z-eyeZ)>81)return false;
  RegionalWeatherAccess.sample(level,0,x,z,sample);
  if(sample.rain<=RegionalWeatherField.PRECIPITATION_THRESHOLD||((hash>>>8)&255)/256.0>sample.rain)return false;
  int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
  var chunk=RegionalWeatherAccess.loaded(level,bx,bz);if(chunk==null)return false;
  int roof=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1;
  if(Math.abs(roof-eyeY)>10||roof>RegionalWeatherField.precipitationTop(sample))return false;
  pos.set(bx,roof,bz);
  if(chunk.getNoiseBiome(bx>>2,roof>>2,bz>>2).value().getPrecipitationAt(pos)!=Biome.Precipitation.RAIN)return false;
  if(!surface.read(level,chunk,bx,bz,x,z,roof))return false;
  impacts.add(x,surface.height,z,surface.kind,(float)sample.rain,hash,tick);return true;
 }
 public FloatBuffer upload(){upload.clear();upload.put(data);impacts.append(upload,originX,originZ);upload.flip();return upload;}
 /** Sound uses only warmed loaded samples; it never adds another terrain scan. */
 public boolean soundPoint(int slot,double x,double y,double z,RainAudioSample out){
  out.valid=false;slot&=255;
  if(!valid[slot]||!loaded[slot]||data[slot*4+1]<=RegionalWeatherField.PRECIPITATION_THRESHOLD||y>data[slot*4+2])return false;
  double px=PrecipitationLayout.x(cellX[slot],cellZ[slot]),pz=PrecipitationLayout.z(cellX[slot],cellZ[slot]),py=data[slot*4];
  if((px-x)*(px-x)+(pz-z)*(pz-z)>100||Math.abs(py-y)>10)return false;
  int cx=Math.floorDiv((int)Math.floor(x),4),cz=Math.floorDiv((int)Math.floor(z),4),at=PrecipitationLayout.slot(cx,cz);
  out.above=py>y+1&&valid[at]&&loaded[at]&&cellX[at]==cx&&cellZ[at]==cz&&data[at*4]>y;
  out.x=px;out.y=py;out.z=pz;out.amount=Math.min(1,data[slot*4+1]);out.valid=true;return true;
 }
 public float soundGain(double x,double y,double z){
  int cx=Math.floorDiv((int)Math.floor(x),4),cz=Math.floorDiv((int)Math.floor(z),4),slot=PrecipitationLayout.slot(cx,cz);
  if(!valid[slot]||cellX[slot]!=cx||cellZ[slot]!=cz||y>data[slot*4+2])return 0;
  return Math.max(0,data[slot*4+1])*(y<data[slot*4] ? .22f : .7f);
 }
}
