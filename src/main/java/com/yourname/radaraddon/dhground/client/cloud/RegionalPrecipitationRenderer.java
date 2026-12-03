package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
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
 private static boolean frame,failed;
 private static float gain;
 private RegionalPrecipitationRenderer(){}
 public static void begin(){frame=false;gain=0;}
 public static boolean active(){return frame&&!failed&&CumulusRenderer.active()&&WeatherConfig.precipitation();}
 public static float soundGain(){return active()?gain:0;}
 static void prepare(RenderLevelStageEvent event){
  var mc=Minecraft.getInstance();
  if(failed||!CumulusRenderer.active()||!CloudPrefixVolume.supported()||!WeatherConfig.precipitation()
    ||!WeatherClientState.ready()||!RegionalWeatherAccess.enabled(mc.level))return;
  if(program==null){STATE.save();try{
    program=new CloudProgram("precipitation.vert","precipitation.frag");
   }catch(Exception e){failed=true;LogUtils.getLogger().error("[RegionalWeather] precipitation unavailable; vanilla fallback",e);return;}
   finally{STATE.restore();}}
  Vec3 eye=event.getCamera().getPosition();CACHE.update(mc.level,eye.x,eye.y,eye.z);frame=true;
  boolean submerged=event.getCamera().getFluidInCamera()!=FogType.NONE;
  gain=submerged?0:CACHE.soundGain(eye.x,eye.y,eye.z);
  if(CACHE.wet()&&!submerged)CloudPrefixVolume.request(100);
 }
 static CloudProgram drawProgram(){return active()&&CACHE.wet()?program:null;}
 static void draw(Matrix4f viewProjection,Matrix4f inverseView,Vec3 camera,long time,double partial,int width,int height){
  if(!active()||!CACHE.wet()||Minecraft.getInstance().gameRenderer.getMainCamera().getFluidInCamera()!=FogType.NONE)return;
  // Caller owns the saved cloud GL state, depth inputs, active program and empty VAO.
  glActiveTexture(GL_TEXTURE2);
  if(uploaded!=CACHE.revision()){COLUMNS.upload(CACHE.upload());uploaded=CACHE.revision();}
  int previousSurface=COLUMNS.bind();
  try{
  program.integer("Surface",2);program.intPair("GridOrigin",CACHE.originX(),CACHE.originZ());
  program.pair("GridRelative",(float)(CACHE.originX()*4.-camera.x),(float)(CACHE.originZ()*4.-camera.z));
  program.scalar("CameraHeight",(float)camera.y);program.pair("FallPhase",PrecipitationLayout.fallPhase(time,partial,false),PrecipitationLayout.fallPhase(time,partial,true));
  program.matrix("ViewProjection",viewProjection);program.matrix("InverseView",inverseView);program.pair("Viewport",width,height);
  float day=Math.max(.18f,1-Minecraft.getInstance().level.getSkyDarken()/15.f);program.scalar("Daylight",day);
  CloudPrefixVolume.bind(program);
  glDisable(GL_DEPTH_TEST);glDepthMask(false);glDisable(GL_CULL_FACE);glEnable(GL_BLEND);
  glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
  DhGroundComposite.gpuBegin(DhGroundComposite.PRECIPITATION);
  try{glDrawArraysInstanced(GL_TRIANGLES,0,6,PrecipitationLayout.MAX_INSTANCES);}finally{DhGroundComposite.gpuEnd(DhGroundComposite.PRECIPITATION);}
  }finally{glActiveTexture(GL_TEXTURE2);RainColumnStream.restore(previousSurface);}
 }
 static void release(){if(program!=null)program.close();COLUMNS.close();program=null;uploaded=-1;frame=false;failed=false;gain=0;CACHE.clear();}
}
