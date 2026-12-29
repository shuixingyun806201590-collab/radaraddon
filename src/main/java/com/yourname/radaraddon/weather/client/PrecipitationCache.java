package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.*;
import static com.yourname.radaraddon.weather.PrecipitationLayout.*;
import java.nio.FloatBuffer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.lwjgl.BufferUtils;

/** At most 64 column/impact candidates per tick combined; no world lookups during GPU drawing. */
public final class PrecipitationCache {
 private final int[] cellX=new int[COLUMNS],cellZ=new int[COLUMNS];
 private final boolean[] valid=new boolean[COLUMNS],loaded=new boolean[COLUMNS];
 private final float[] data=new float[COLUMNS*4];
 private final WeatherSample sample=new WeatherSample();
 private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
 private final FloatBuffer upload=BufferUtils.createFloatBuffer(PrecipitationLayout.STREAM_FLOATS);
 private final RainImpactPool impacts=new RainImpactPool();
 private final RainSurface surface=new RainSurface();
 private java.util.function.DoubleBinaryOperator shipRoof;
 public void shipRoof(java.util.function.DoubleBinaryOperator roof){shipRoof=roof;}
 private static final int[] ORDER=new int[256];
 static{Integer[] values=new Integer[256];for(int i=0;i<256;i++)values[i]=i;
  java.util.Arrays.sort(values,java.util.Comparator.comparingInt(i->{int x=i%16-8,z=i/16-8;return x*x+z*z;}));
  for(int i=0;i<256;i++)ORDER[i]=values[i];}
 private ClientLevel world;
 private long tick=Long.MIN_VALUE;
 private long budgetTick=Long.MIN_VALUE;
 private int budgetWorld;
 private boolean sheltered=true;
 private float peakRain;
 private int remaining,refresh,originX,originZ,farX,farZ,revision,impactBudget=IMPACT_BUDGET;
 private int nearLayers,farLayers;
 private double lastY;
 private double forward;
 private boolean forwardView;
 public void impactView(float yaw,float pitch){
  forward=Math.toRadians(yaw+90.0);forwardView=Math.abs(pitch)<56;
 }
 private boolean wet,positioned;
 public int farX(){return farX;}public int farZ(){return farZ;}
 public int nearLayers(){return nearLayers;}public int farLayers(){return farLayers;}
 public int instances(){return (nearLayers+farLayers)*COUNT+(impacts()?IMPACTS*2:0);}
 public int originX(){return originX;}public int originZ(){return originZ;}public int revision(){return revision;}public boolean wet(){return wet;}
 public boolean impacts(){return impacts.count()>0;}
 public boolean sheltered(){return sheltered;}
 public float peakRain(){return peakRain;}
 // The wet-surface pass can run before the pack overlay or after the native
 // survey. Both consume this same allowance, even on a render-path change.
 private void budget(ClientLevel level){
  int id=System.identityHashCode(level);long now=level.getGameTime();
  if(now!=budgetTick||id!=budgetWorld){budgetTick=now;budgetWorld=id;remaining=64;}
 }
 public int takeWetColumns(ClientLevel level,int max){
  if(level==null||max<=0)return 0;
  budget(level);int n=Math.min(Math.min(max,16),remaining);remaining-=n;return n;
 }
 public void impactBudget(int budget){impactBudget=Math.max(0,Math.min(IMPACT_BUDGET,budget));}
 public boolean matches(ClientLevel level){return level!=null&&world==level;}
 public void clear(){java.util.Arrays.fill(valid,false);java.util.Arrays.fill(loaded,false);java.util.Arrays.fill(data,0);impacts.clear();world=null;tick=Long.MIN_VALUE;revision++;wet=positioned=false;nearLayers=farLayers=refresh=0;}
 public void update(ClientLevel level,double x,double y,double z){
  if(world!=level){clear();world=level;}
  long now=level.getGameTime();
  boolean newTick=tick!=now;
  int elapsed=tick==Long.MIN_VALUE||now<=tick||now-tick>40?1:(int)Math.min(12,now-tick);
  budget(level);
  if(newTick)tick=now;
  int ox=Math.floorDiv((int)Math.floor(x),CELL)-SIDE/2,oz=Math.floorDiv((int)Math.floor(z),CELL)-SIDE/2;
  boolean moved=!positioned||originX!=ox||originZ!=oz;
  if(!newTick&&!moved&&lastY==y)return;
  if(positioned&&(Math.abs(ox-originX)>=SIDE||Math.abs(oz-originZ)>=SIDE))impacts.clear();
  originX=ox;originZ=oz;lastY=y;positioned=true;
  farX=Math.floorDiv((int)Math.floor(x),FAR_CELL)-SIDE/2;
  farZ=Math.floorDiv((int)Math.floor(z),FAR_CELL)-SIDE/2;
  boolean changed=moved;
  if(newTick||moved){
   // Exact camera shelter gates the procedural spray and veils. The 3D
   // drops still use their own landing column and can be seen from a window.
   sheltered=true;
   if(remaining>0){
    int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
    var chunk=RegionalWeatherAccess.loaded(level,bx,bz);remaining--;
    sheltered=chunk==null||chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1>y;
   }
   // Survey the eye before filling the grids so rapid travel never starves
   // the shelter check. Always invalidate old positions on exhausted ticks.
   fill(level,0,originX,originZ,CELL,y);
   fill(level,COUNT,farX,farZ,FAR_CELL,y);
   // Rotate independently of camera movement. Leave up to 16 contacts and
   // 16 wet-ground samples in the same 64-column allowance.
   int n=Math.min(31,remaining);
   for(int i=0;i<n;i++){
    int at=refresh++&(COLUMNS-1),far=at&1,local=at>>1;
    int cx=(far==0?originX:farX)+local%SIDE,cz=(far==0?originZ:farZ)+local/SIDE;
    read(level,cx,cz,far*COUNT+slot(cx,cz),y,far==0?CELL:FAR_CELL);
    remaining--;
   }
   changed=true;
  }
  // Clip conservatively in height. Only submit the near layers needed for
  // the heaviest visible local rain. Snow stays on its original two layers.
  nearLayers=farLayers=0;
  peakRain=0;
  for(int i=0;i<COLUMNS;i++){
   int at=i*4;
   if(!valid[i]||Math.abs(data[at+1])<=RegionalWeatherField.PRECIPITATION_THRESHOLD
     ||y+48.0<data[at]+1.5||y-48.0>data[at+2])continue;
   peakRain=Math.max(peakRain,data[at+1]);
   if(i<COUNT)nearLayers=Math.max(nearLayers,data[at+1]<0?2:layers(data[at+1]));
   else if(data[at+1]>0)farLayers=FAR_LAYERS;
  }
  wet=nearLayers+farLayers>0;
  if(newTick){
   changed|=impacts.expire(tick);
   int tries=wet?Math.min(impactBudget,remaining):0;
   // Reuse part of this frame's budget for the missed ticks. Never replay ticks
   // or query more columns when the client is slow.
   int nearby=Math.min(tries,Math.min(14,(nearLayers>=16?12:nearLayers>=12?8:2)+elapsed));
   for(int i=0;i<tries;i++){remaining--;changed|=impact(level,x,y,z,i,nearby,elapsed);}
  }
  if(changed)revision++;
 }
 private void fill(ClientLevel level,int base,int ox,int oz,int step,double eyeY){
  for(int ordered:ORDER){
   int cx=ox+ordered%SIDE,cz=oz+ordered/SIDE,index=base+slot(cx,cz);
   if(valid[index]&&cellX[index]==cx&&cellZ[index]==cz)continue;
   if(remaining>0){read(level,cx,cz,index,eyeY,step);remaining--;}
   else{valid[index]=loaded[index]=false;data[index*4+1]=0;}
  }
 }
 private void read(ClientLevel level,int cx,int cz,int slot,double eyeY,int step){
  double x=PrecipitationLayout.x(cx,cz,step),z=PrecipitationLayout.z(cx,cz,step);int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
  RegionalWeatherAccess.sample(level,0,x,z,sample);
  var chunk=RegionalWeatherAccess.loaded(level,bx,bz);
  int roof=level.getMinBuildHeight();float amount=chunk==null?0:(float)sample.rain;
  if(chunk!=null){roof=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1;
   pos.set(bx,Math.max(roof,(int)Math.floor(eyeY)),bz);
   var type=chunk.getNoiseBiome(bx>>2,pos.getY()>>2,bz>>2).value().getPrecipitationAt(pos);
   if(type==Biome.Precipitation.NONE)amount=0;else if(type==Biome.Precipitation.SNOW)amount=-amount;
  }
  cellX[slot]=cx;cellZ[slot]=cz;valid[slot]=true;loaded[slot]=chunk!=null;int at=slot*4;
  data[at]=roof;data[at+1]=amount;data[at+2]=(float)RegionalWeatherField.precipitationTop(sample);data[at+3]=(float)sample.storm;
 }
 private boolean impact(ClientLevel level,double eyeX,double eyeY,double eyeZ,int ordinal,int nearby,int elapsed){
  int hash=PrecipitationLayout.hash((int)tick+ordinal*731,(int)(tick>>>32)^0x68bc21eb);
  boolean near=ordinal<nearby;
  double dx,dz;
  if(near){
   // Bias new arrivals towards the visible ground. Keep a surround stratum
   // for fast turns. Once emitted, every impact stays in world space.
   int front=forwardView?nearby*3/4:0;
   double jitter=(hash&65535)/65536.;
   double angle=ordinal<front?forward+((ordinal+jitter)/front-.5)*1.83
     :(ordinal-front+jitter)*(2*Math.PI/(nearby-front));
   double fraction=(hash>>>16)/65536.;
   // Pair the angular strata with different distance bands. Eleven is
   // coprime to each supported large fan (6..10), so even a single
   // low-FPS batch covers both the near apron and the water beyond it.
   if(ordinal<front&&front>=6){
    int rotate=PrecipitationLayout.hash((int)tick,0x1384)&65535;
    fraction=((ordinal*11+rotate)%front+fraction)/front;
   }
   double radius=2.12+8.28*fraction;
   dx=Math.cos(angle)*radius;dz=Math.sin(angle)*radius;
  }else{
   double radius=(ordinal&1)==0?10:IMPACT_RADIUS;
   dx=((hash&65535)/32768.-1)*radius;dz=((hash>>>16)/32768.-1)*radius;
   if(dx*dx+dz*dz>radius*radius)return false;
  }
  double x=eyeX+dx,z=eyeZ+dz;
  RegionalWeatherAccess.sample(level,0,x,z,sample);
  if(sample.rain<=RegionalWeatherField.PRECIPITATION_THRESHOLD
    ||(!near&&(PrecipitationLayout.hash(hash,ordinal)&255)/256.0>=Math.max(.28,Math.sqrt(sample.rain))))return false;
  int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
  var chunk=RegionalWeatherAccess.loaded(level,bx,bz);if(chunk==null)return false;
  int roof=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1;
  double deck=shipRoof==null?Double.NEGATIVE_INFINITY:shipRoof.applyAsDouble(x,z);
  double top=Math.max(roof,deck);
  if(Math.abs(top-eyeY)>10||top>RegionalWeatherField.precipitationTop(sample))return false;
  int by=(int)Math.floor(top);
  pos.set(bx,by,bz);
  if(chunk.getNoiseBiome(bx>>2,by>>2,bz>>2).value().getPrecipitationAt(pos)!=Biome.Precipitation.RAIN)return false;
  if(deck>roof){
   impacts.add(x,deck+.012,z,RainImpactPool.DECK,(float)sample.rain,hash,tick);
   return true;
  }
  if(!surface.read(level,chunk,bx,bz,x,z,roof))return false;
  int age=0;
  if(near&&elapsed>1){
   int phase=PrecipitationLayout.hash(hash,ordinal)&255;
   int span=Math.min(elapsed-1,surface.kind==RainImpactPool.WATER?11:5);
   // Keep some mature crests in sparse batches without aging every
   // short ground splash past its ballistic peak.
   if(surface.kind==RainImpactPool.WATER){
    age=span>=6?2+phase*(Math.min(span,9)-1)/256:(span+1)/2+phase*(span/2+1)/256;
   }else age=phase*(span+1)/256;
  }
  impacts.add(x,surface.height,z,surface.kind,(float)sample.rain,hash,tick-age);
  // A slow frame may skip most of a ripple's lifetime. Only reuse an open
  // water block with no solid collision, never a stair or a waterlogged slab.
  if(near&&elapsed>=3&&sample.rain>=.7&&surface.openWater){
   int second=PrecipitationLayout.hash(hash,ordinal+77);
   double sx=bx+.14+.72*((x-bx+.31+(second&255)*.0014)%1.);
   double sz=bz+.14+.72*((z-bz+.31+((second>>>8)&255)*.0014)%1.);
   int otherAge=elapsed>=10?2+(age+2)%8:(age+1)%elapsed;
   impacts.add(sx,surface.height,sz,surface.kind,(float)sample.rain,second,tick-otherAge);
  }
  return true;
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
