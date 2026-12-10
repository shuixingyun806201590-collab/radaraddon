package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.dhground.client.cloud.CloudProgram;
import com.yourname.radaraddon.dhground.client.cloud.CloudGlState;
import com.yourname.radaraddon.weather.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Actual renderer entry methods; Minecraft singleton/options and GL compiler are explicit boundaries. */
public final class RainRendererLifecycleChecks {
 static int checks;
 static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
 static void call(String name,Class<?>[] parameters,Object...args)throws Exception{
  Method m=RegionalPrecipitationRenderer.class.getDeclaredMethod(name,parameters);m.setAccessible(true);m.invoke(null,args);
 }
 static PrecipitationCache cache()throws Exception{Field f=RegionalPrecipitationRenderer.class.getDeclaredField("CACHE");f.setAccessible(true);return (PrecipitationCache)f.get(null);}
 static final class ProbeCamera extends Camera{
  Vec3 point;FogType fluid=FogType.NONE;
  @Override public Vec3 getPosition(){return point;}
  @Override public FogType getFluidInCamera(){return fluid;}
 }
 static void prepare(RenderLevelStageEvent event)throws Exception{
  RegionalPrecipitationRenderer.begin();call("prepare",new Class<?>[]{RenderLevelStageEvent.class},event);
 }
 public static void main(String[] args)throws Exception{
  RainBehaviorChecks.bootstrap();var w=RainBehaviorChecks.world();var mc=Minecraft.getInstance();mc.level=w;
  WeatherSample sample=new WeatherSample();int wetX=0,wetZ=0;
  for(int i=0;i<10000;i++){int x=i*113-500000,z=i*47-250000;RegionalWeatherField.sample(1000,0,x,z,sample);if(sample.rain>.9){wetX=x;wetZ=z;break;}}
  ProbeCamera camera=new ProbeCamera();camera.point=new Vec3(wetX,66,wetZ);var event=new RenderLevelStageEvent(camera);
  for(int i=0;i<12;i++){w.time++;prepare(event);}
  ok(RegionalPrecipitationRenderer.active()&&RegionalPrecipitationRenderer.needsDraw(),"actual prepare remains drawable without compute prefix support");
  ok(cache().impacts(),"actual renderer entry spawns impact events");
  int sounds=0;RainAudioSample audio=new RainAudioSample();for(int slot=0;slot<256;slot++)if(RegionalPrecipitationRenderer.sampleRainSound(slot,wetX,66,wetZ,audio))sounds++;
  ok(sounds>0,"actual renderer provides warmed audio points");
  camera.fluid=FogType.WATER;w.time++;prepare(event);
  ok(!RegionalPrecipitationRenderer.needsDraw()&&!RegionalPrecipitationRenderer.sampleRainSound(0,wetX,66,wetZ,audio),"submerged camera suppresses rain, impacts and rain sound sources");
  camera.fluid=FogType.NONE;w.time++;prepare(event);ok(RegionalPrecipitationRenderer.needsDraw(),"emerging resumes actual draw demand");
  RegionalPrecipitationRenderer.suspend();ok(!RegionalPrecipitationRenderer.active()&&!cache().wet()&&!cache().impacts()&&!cache().matches(w),"cloud/pack inactive hook clears actual cache and world reference");
  for(int i=0;i<12;i++){w.time++;prepare(event);}
  WeatherConfig.precipitation=false;prepare(event);ok(!RegionalPrecipitationRenderer.active()&&!cache().impacts(),"config disable clears actual cache");WeatherConfig.precipitation=true;
  for(int i=0;i<12;i++){w.time++;prepare(event);}
  var other=RainBehaviorChecks.world();other.chunks.missing=true;mc.level=other;
  RegionalPrecipitationRenderer.begin();ok(!cache().impacts()&&!cache().matches(w),"begin catches world identity change before preparing new frame");prepare(event);
  ok(cache().matches(other)&&!cache().impacts(),"new world cannot reuse old impacts");
  mc.level=null;RegionalPrecipitationRenderer.begin();ok(!cache().matches(other)&&!cache().impacts(),"disconnect begin clears old level");
  int closed=CloudProgram.closed;call("release",new Class<?>[0]);ok(CloudProgram.closed==closed+1&&!RegionalPrecipitationRenderer.active(),"resource release closes existing program and resets state");
  mc.level=w;RegionalWeatherAccess.bindClient(w,true);w.time++;prepare(event);ok(RegionalPrecipitationRenderer.active(),"resource reload re-creates usable program");
  call("release",new Class<?>[0]);CloudProgram.fail=true;w.time++;prepare(event);
  ok(!RegionalPrecipitationRenderer.active()&&CloudGlState.saved==CloudGlState.restored,"failed init restores graphics boundary and falls back");
  int tries=CloudProgram.created;w.time++;prepare(event);ok(CloudProgram.created==tries,"failed shader does not retry every frame");
  CloudProgram.fail=false;call("release",new Class<?>[0]);w.time++;prepare(event);ok(RegionalPrecipitationRenderer.active(),"explicit reload recovers after failure");
  call("release",new Class<?>[0]);System.out.println("PASS actual_renderer_lifecycle_checks="+checks+" boundaries=Minecraft singleton/options,Forge event,GL program/state; actual cache and MC world types retained");
 }
}
