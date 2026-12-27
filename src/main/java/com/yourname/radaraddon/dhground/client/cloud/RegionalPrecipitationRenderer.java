package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.NukeFalloutClient;
import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import com.yourname.radaraddon.dhground.client.DhGroundComposite;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL33C.*;

/** One instanced draw; fixed buffers, no per-drop Java objects and no queries during rendering. */
public final class RegionalPrecipitationRenderer {
 private static final RainColumnStream COLUMNS=new RainColumnStream();
 private static final PrecipitationCache CACHE=new PrecipitationCache();
 private static final CloudGlState STATE=new CloudGlState();
 private static CloudProgram program;
 private static int uploaded=-1;
 private static boolean frame,failed,submerged;
 private static Object preparedWorld;
 private static float gain,fallout;
 private RegionalPrecipitationRenderer(){}
 public static void begin(){frame=false;gain=0;if(preparedWorld!=null&&preparedWorld!=Minecraft.getInstance().level)suspend();}
 public static void suspend(){frame=false;gain=0;submerged=false;if(preparedWorld!=null){CACHE.clear();preparedWorld=null;}}
 public static boolean active(){return frame&&!failed&&CumulusRenderer.active()&&WeatherConfig.precipitation();}
 public static boolean needsDraw(){return active()&&!submerged&&(CACHE.wet()||CACHE.impacts());}
 public static boolean submerged(){return submerged;}
 public static float soundGain(){return active()?gain:0;}
 public static boolean sampleRainSound(int slot,double x,double y,double z,RainAudioSample out){
  out.valid=false;
  return active()&&!submerged&&CACHE.matches(Minecraft.getInstance().level)&&CACHE.soundPoint(slot,x,y,z,out);
 }
 static void prepare(RenderLevelStageEvent event){
  var mc=Minecraft.getInstance();
  if(failed||!CumulusRenderer.active()||!WeatherConfig.precipitation()
    ||!WeatherClientState.ready()||!RegionalWeatherAccess.enabled(mc.level)){
   suspend();return;
  }
  if(program==null){STATE.save();try{
    program=new CloudProgram("precipitation.vert","precipitation.frag");
   }catch(Exception e){failed=true;LogUtils.getLogger().error("[RegionalWeather] precipitation unavailable; vanilla fallback",e);return;}
   finally{STATE.restore();}}
  preparedWorld=mc.level;
  Vec3 eye=event.getCamera().getPosition();
  submerged=event.getCamera().getFluidInCamera()!=FogType.NONE;
  var quality=mc.options.particles().get();
  CACHE.impactBudget(submerged||quality==net.minecraft.client.ParticleStatus.MINIMAL?0:quality==net.minecraft.client.ParticleStatus.DECREASED?6:PrecipitationLayout.IMPACT_BUDGET);
  CACHE.impactView(event.getCamera().getYRot(),event.getCamera().getXRot());
  CACHE.update(mc.level,eye.x,eye.y,eye.z);frame=true;
  gain=submerged?0:CACHE.soundGain(eye.x,eye.y,eye.z);
  if(needsDraw()){
   fallout=NukeFalloutClient.at(event.getCamera());
   CloudPrefixVolume.request(100);
  }
 }
 static CloudProgram drawProgram(){return needsDraw()?program:null;}
 static void draw(Matrix4f viewProjection,Matrix4f inverseView,Vec3 camera,long time,double partial,int width,int height){
  if(!needsDraw())return;
  // Caller owns the saved cloud GL state, depth inputs, active program and empty VAO.
  glActiveTexture(GL_TEXTURE2);
  if(uploaded!=CACHE.revision()){COLUMNS.upload(CACHE.upload());uploaded=CACHE.revision();}
  int previousSurface=COLUMNS.bind();
  try{
  program.integer("Surface",2);program.intPair("GridOrigin",CACHE.originX(),CACHE.originZ());
  program.pair("GridRelative",(float)(CACHE.originX()*4.-camera.x),(float)(CACHE.originZ()*4.-camera.z));
  program.intPair("FarOrigin",CACHE.farX(),CACHE.farZ());
  program.pair("FarRelative",(float)(CACHE.farX()*12.-camera.x),(float)(CACHE.farZ()*12.-camera.z));
  program.intPair("RainBands",CACHE.nearLayers(),CACHE.farLayers());
  program.pair("RainSlant",CloudShear.rainX(time,partial),CloudShear.rainZ(time,partial));
  program.scalar("CameraHeight",(float)camera.y);program.pair("FallPhase",PrecipitationLayout.fallPhase(time,partial,false),PrecipitationLayout.fallPhase(time,partial,true));
  program.intPair("FallCycle",PrecipitationLayout.fallCycle(time,partial,false),PrecipitationLayout.fallCycle(time,partial,true));
  program.scalar("ImpactTime",(float)(Math.floorMod(time,4096)+partial));
  program.matrix("ViewProjection",viewProjection);program.matrix("InverseView",inverseView);program.pair("Viewport",width,height);
  float day=Math.max(.18f,1-Minecraft.getInstance().level.getSkyDarken()/15.f);program.scalar("Daylight",day);
  program.scalar("RainFallout",fallout);
  CloudPrefixVolume.bind(program);
  glDisable(GL_DEPTH_TEST);glDepthMask(false);glDisable(GL_CULL_FACE);glEnable(GL_BLEND);
  glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
  DhGroundComposite.gpuBegin(DhGroundComposite.PRECIPITATION);
  try{glDrawArraysInstanced(GL_TRIANGLES,0,6,CACHE.instances());}finally{DhGroundComposite.gpuEnd(DhGroundComposite.PRECIPITATION);}
  }finally{glActiveTexture(GL_TEXTURE2);RainColumnStream.restore(previousSurface);}
 }
 static void release(){if(program!=null)program.close();COLUMNS.close();program=null;uploaded=-1;frame=false;failed=false;submerged=false;preparedWorld=null;gain=0;CACHE.clear();}
}
