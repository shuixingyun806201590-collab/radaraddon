package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL33C.*;

final class StormWeatherVisual {
 private static final StormFlash[] EVENTS=new StormFlash[4];private static final WeatherSample WEATHER=new WeatherSample();
 private static final String[] ORIGINS=new String[4],SHAPES=new String[4];
 static{for(int i=0;i<4;i++){EVENTS[i]=new StormFlash();ORIGINS[i]="StormOrigin["+i+"]";SHAPES[i]="StormShape["+i+"]";}}
 private static int count,cellX,cellZ;private static long lastTick=Long.MIN_VALUE,lastSkyTick=Long.MIN_VALUE;private static Object world;
 private static final Matrix4f CLIP=new Matrix4f();
 private static CloudProgram bolts;private static boolean failed,visibleBolts;
 private StormWeatherVisual(){}
 static void prepare(RenderLevelStageEvent event){
  visibleBolts=false;var mc=Minecraft.getInstance();if(!CumulusRenderer.active()||!WeatherClientState.ready()||!RegionalWeatherAccess.enabled(mc.level)){suspend();return;}
  Vec3 eye=event.getCamera().getPosition();int x=(int)Math.floor(eye.x/6000),z=(int)Math.floor(eye.z/6000);long tick=mc.level.getGameTime();
  if(world!=mc.level){lastSkyTick=Long.MIN_VALUE;lastTick=Long.MIN_VALUE;}
  if(world!=mc.level||lastTick!=tick||x!=cellX||z!=cellZ){world=mc.level;lastTick=tick;cellX=x;cellZ=z;count=StormFlashField.fill(tick,eye.x,eye.z,EVENTS,WEATHER);}
  boolean updateSky=lastSkyTick!=tick;lastSkyTick=tick;
  if(count>0)CLIP.set(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
  for(int i=0;i<count;i++){var flash=EVENTS[i];double range=Math.sqrt(flash.distanceSquared+(flash.y-eye.y)*(flash.y-eye.y));
   // The vanilla value brightens the whole view. Keep that response local to the
   // camera's own nearby storm; distant bolts retain their spatial shader light.
   // Never shorten a vanilla flash or keep extending it for every rendered frame.
   if(updateSky&&flash.intensity(tick,.5)>.28f&&mc.level.getSkyFlashTime()<2
     &&StormSkyFlashCoverage.allows(mc.level,tick,flash,eye))mc.level.setSkyFlashTime(2);
   // Below .001 intensity even the maximum 1.25 alpha multiplier cannot survive the .002 fragment cutoff.
   if(!failed && flash.intensity(tick,event.getPartialTick())>=.001f && StormBoltVisibility.visible(CLIP,flash.x-eye.x,flash.y-eye.y,flash.z-eye.z,flash.span,mc.getMainRenderTarget().height)){
    visibleBolts=true;CloudPrefixVolume.request(range+flash.span+500);}
   StormThunderAudio.offer(flash,range,tick);}
 }
 static void bind(CloudProgram shader,Vec3 eye,long tick,double partial){
  shader.integer("StormCount",count);for(int i=0;i<count;i++){var e=EVENTS[i];
   shader.quartet(ORIGINS[i],(float)(e.x-eye.x),(float)e.y,(float)(e.z-eye.z),e.intensity(tick,partial));
   shader.pair(SHAPES[i],e.span,e.seed);}
 }
 static boolean flashing(){return count>0;}
 static int traceCount(){return count;}
 static boolean needsDraw(){return count>0&&visibleBolts&&!failed;}
 static CloudProgram program(){
  if(!needsDraw())return null;
  if(bolts==null)try{bolts=new CloudProgram("lightning.vert","lightning.frag");}
   catch(Exception e){failed=true;com.mojang.logging.LogUtils.getLogger().error("[RegionalWeather] lightning draw unavailable",e);}
  return bolts;
 }
 static void draw(Matrix4f projection,Matrix4f inverseView,Vec3 eye,long tick,double partial,int width,int height){
  bind(bolts,eye,tick,partial);CloudPrefixVolume.bind(bolts);bolts.matrix("ViewProjection",projection);bolts.matrix("InverseView",inverseView);
  bolts.scalar("CameraHeight",(float)eye.y);bolts.pair("Viewport",width,height);
  glDisable(GL_DEPTH_TEST);glDepthMask(false);glEnable(GL_BLEND);glDisable(GL_CULL_FACE);glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
  com.yourname.radaraddon.dhground.client.DhGroundComposite.gpuBegin(com.yourname.radaraddon.dhground.client.DhGroundComposite.LIGHTNING);
  try{glDrawArraysInstanced(GL_TRIANGLES,0,6,count*24);}finally{com.yourname.radaraddon.dhground.client.DhGroundComposite.gpuEnd(com.yourname.radaraddon.dhground.client.DhGroundComposite.LIGHTNING);}
 }
 static void suspend(){world=null;count=0;visibleBolts=false;lastTick=lastSkyTick=Long.MIN_VALUE;}
 static void release(){if(bolts!=null)bolts.close();bolts=null;failed=false;suspend();}
}
