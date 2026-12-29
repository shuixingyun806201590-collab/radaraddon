package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.client.NukeFalloutClient;
import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import com.yourname.radaraddon.dhground.client.DhGroundComposite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL33C.*;

/** One instanced draw; fixed buffers, no per-drop Java objects and no queries during rendering. */
public final class RegionalPrecipitationRenderer {
 private static final RainColumnStream COLUMNS=new RainColumnStream();
 private static final PrecipitationCache CACHE=new PrecipitationCache();
 private static final ShipRainRoof ROOFS=ShipRainRoof.INSTANCE;
 private static final java.util.function.DoubleBinaryOperator SHIP_TOP=(x,z)->ROOFS.height((int)Math.floor(x),(int)Math.floor(z));
 private static final CloudGlState STATE=new CloudGlState();
 private static CloudProgram program;
 private static final Matrix4f PACK_INVERSE=new Matrix4f();
 private static double lastX,lastY,lastZ,lastTime=Double.NaN;
 private static float motionX,motionY,motionZ;
 private static boolean packFailed;
 private static long draws;
 private static int uploaded=-1;
 private static boolean frame,failed,submerged;
 private static Object preparedWorld;
 private static float gain,fallout;
 private RegionalPrecipitationRenderer(){}
 public static void begin(){
  frame=false;gain=0;
  if(!CACHE.matches(Minecraft.getInstance().level)){
   if(preparedWorld!=null)suspend();
   else if(!Double.isNaN(lastTime))CACHE.clear();
   lastTime=Double.NaN;
  }
 }
 public static int wetColumns(ClientLevel level,int max){return CACHE.takeWetColumns(level,max);}
 public static void suspend(){frame=false;gain=0;submerged=false;if(preparedWorld!=null){CACHE.clear();ROOFS.clear();preparedWorld=null;}}
 public static boolean underShip(ClientLevel level,Vec3 eye){
  return ROOFS.update(level,eye)&&SHIP_TOP.applyAsDouble(eye.x,eye.z)>eye.y;
 }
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
  survey(mc,event.getCamera(),eye,submerged);frame=true;
  gain=submerged?0:CACHE.soundGain(eye.x,eye.y,eye.z);
  if(needsDraw()){
   fallout=NukeFalloutClient.at(event.getCamera());
   CloudPrefixVolume.request(100);
  }
 }
 private static void survey(Minecraft mc,Camera camera,Vec3 eye,boolean underwater){
  var quality=mc.options.particles().get();
  CACHE.impactBudget(underwater||quality==net.minecraft.client.ParticleStatus.MINIMAL?0:quality==net.minecraft.client.ParticleStatus.DECREASED?6:PrecipitationLayout.IMPACT_BUDGET);
  CACHE.impactView(camera.getYRot(),camera.getXRot());
  CACHE.shipRoof(!underwater && CACHE.wet() && ROOFS.update(mc.level,eye)?SHIP_TOP:null);
  CACHE.update(mc.level,eye.x,eye.y,eye.z);
  if(!underwater && (CACHE.wet()||CACHE.impacts()))ROOFS.update(mc.level,eye);
  // True camera translation in metres per tick, including vehicle motion.
  // A camera cut or a hitch must not create a frame of horizontal lasers.
  double now=mc.level.getGameTime()+(double)mc.getFrameTime(),dt=now-lastTime;
  if(dt==0)return;
  if(dt>0&&dt<=6){
   double x=(eye.x-lastX)/dt,y=(eye.y-lastY)/dt,z=(eye.z-lastZ)/dt;
   double speed=x*x+y*y+z*z;
   if(speed<48*48){
    double gain=Math.min(1,6/Math.sqrt(Math.max(.01,speed))),a=dt/(.50+dt);
    motionX+=(x*gain-motionX)*a;motionY+=(y*gain-motionY)*a;motionZ+=(z*gain-motionZ)*a;
   }else motionX=motionY=motionZ=0;
  }else motionX=motionY=motionZ=0;
  lastTime=now;lastX=eye.x;lastY=eye.y;lastZ=eye.z;
 }
 // PackAtmosphere owns the output, saved GL state, samplers and private
 // depth copies. This pass never claims vanilla precipitation or rain audio.
 static void drawPack(Matrix4f clip,Matrix4f inverseView,Matrix4f projection,Vec3 eye,long tick,double partial,
                      int width,int height,boolean dh,float dhNear,float dhFar,boolean mesh,float meshNear,float meshFar){
  var mc=Minecraft.getInstance();
  if(packFailed||failed||!WeatherConfig.precipitation()||!WeatherClientState.ready()||!RegionalWeatherAccess.enabled(mc.level))return;
  Camera camera=mc.gameRenderer.getMainCamera();
  if(camera.getFluidInCamera()!=FogType.NONE)return;
  try{
   survey(mc,camera,eye,false);
   if(CACHE.peakRain()<=.35f||!PACK_INVERSE.set(projection).invert().isFinite())return;
   if(program==null)program=new CloudProgram("precipitation.vert","precipitation.frag");
   fallout=NukeFalloutClient.at(camera);
   program.use();
   program.integer("SceneDepth",0);program.integer("DhDepth",1);program.integer("FarDepth",2);
   program.integer("HasDh",dh?1:0);program.integer("HasFar",mesh?1:0);
   program.pair("DhPlanes",dhNear,dhFar);program.pair("FarPlanes",meshNear,meshFar);
   program.matrix("InverseProjection",PACK_INVERSE);
   program.integer("CloudPrefixReady",0);program.integer("CloudPrefix",0);
   render(clip,inverseView,eye,tick,partial,width,height,true);
  }catch(Exception error){
   packFailed=true;LogUtils.getLogger().warn("[RegionalWeather] precipitation overlay unavailable; retaining pack rain",error);
  }
 }
 static CloudProgram drawProgram(){return needsDraw()?program:null;}
 static void draw(Matrix4f viewProjection,Matrix4f inverseView,Vec3 camera,long time,double partial,int width,int height){
  if(!needsDraw())return;
  render(viewProjection,inverseView,camera,time,partial,width,height,false);
 }
 private static void render(Matrix4f viewProjection,Matrix4f inverseView,Vec3 camera,long time,double partial,int width,int height,boolean pack){
  // Caller owns the saved cloud GL state, depth inputs, active program and empty VAO.
  int surfaceUnit=pack?3:2;
  glActiveTexture(GL_TEXTURE0+surfaceUnit);
  if(uploaded!=CACHE.revision()){COLUMNS.upload(CACHE.upload());uploaded=CACHE.revision();}
  int previousSurface=COLUMNS.bind();
  int sampler=pack&&ROOFS.active()?glGetIntegeri(GL_SAMPLER_BINDING,7):0;
  try{
  if(sampler!=0)glBindSampler(7,0);
  ROOFS.bind(program,camera);
  program.integer("Surface",surfaceUnit);program.intPair("GridOrigin",CACHE.originX(),CACHE.originZ());
  program.integer("PackRain",pack?1:0);
  program.integer("Sheltered",CACHE.sheltered()?1:0);
  program.vector("CameraMotion",motionX,motionY,motionZ);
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
  if(pack){
   if(org.lwjgl.opengl.GL.getCapabilities().OpenGL40)
    org.lwjgl.opengl.GL40C.glBlendFuncSeparatei(0,GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
   else glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
  }else{
   CloudPrefixVolume.bind(program);
   glDisable(GL_DEPTH_TEST);glDepthMask(false);glDisable(GL_CULL_FACE);glEnable(GL_BLEND);
   glBlendFuncSeparate(GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
  }
  DhGroundComposite.gpuBegin(DhGroundComposite.PRECIPITATION);
  try{glDrawArraysInstanced(GL_TRIANGLES,0,6,CACHE.instances());draws++;}finally{DhGroundComposite.gpuEnd(DhGroundComposite.PRECIPITATION);}
  }finally{if(sampler!=0)glBindSampler(7,sampler);glActiveTexture(GL_TEXTURE0+surfaceUnit);RainColumnStream.restore(previousSurface);}
 }
 static void release(){if(program!=null)program.close();COLUMNS.close();ROOFS.release();program=null;uploaded=-1;frame=false;failed=packFailed=false;submerged=false;preparedWorld=null;gain=0;lastTime=Double.NaN;CACHE.clear();}
}
