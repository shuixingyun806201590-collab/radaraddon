package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import com.yourname.radaraddon.dhground.client.cloud.StormCloudFootprint;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.weather.WeatherSample;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/** Calls real StormThunderAudio offer/tick, not a copied scheduler or extracted method. */
public final class ThunderCoverageChecks {
 private static final Minecraft MC=Minecraft.getInstance();
 private static final TickEvent.ClientTickEvent END=new TickEvent.ClientTickEvent(TickEvent.Phase.END);
 private static int checks;
 private static void ok(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
 private static void reset(){
  MC.level=null;StormThunderAudio.tick(END);MC.getSoundManager().reset();
  MC.level=new ClientLevel();MC.player=new LocalPlayer();MC.player.eye=new Vec3(0,64,0);
  MC.gameRenderer.getMainCamera().position=new Vec3(0,64,0);
  RegionalWeatherAccess.enabled=WeatherClientState.enabled=CumulusRenderer.enabled=true;
  RegionalWeatherAccess.realField=false;RegionalWeatherAccess.region=(x,z)->true;RegionalWeatherAccess.samples=0;
  VsPhysics.worldPosition=null;VsPhysics.shipyard=VsPhysics.unavailable=false;VsPhysics.viewerQueries=0;
  StormCloudFootprint.ready=StormCloudFootprint.column=true;StormCloudFootprint.bottom=500;StormCloudFootprint.calls=0;
 }
 private static void tick(long now){MC.level.time=now;MC.getSoundManager().at(now);StormThunderAudio.tick(END);}
 private static StormFlash flash(long born,int id,double x,double z){
  StormFlash f=new StormFlash();f.born=born;f.cellX=id;f.cellZ=-id;f.x=x;f.y=400;f.z=z;f.span=300;f.seed=177;return f;
 }
 private static void offer(StormFlash f,double distance,long now){MC.level.time=now;StormThunderAudio.offer(f,distance,now);}
 private static SoundInstance other(){return new SimpleSoundInstance(SoundEvents.WEATHER_RAIN,SoundSource.WEATHER,1,1,SoundInstance.createUnseededRandom(),0,0,0);}
 private static void outside(){
  reset();RegionalWeatherAccess.region=(x,z)->x<0;MC.player.eye=new Vec3(1000,64,0);
  offer(flash(100,1,-1000,0),340,100);tick(120);
  ok(MC.getSoundManager().played.isEmpty(),"dry listener cannot register thunder");
 }
 private static void gap(){
  reset();RegionalWeatherAccess.region=(x,z)->x < -1000 || x > 1000;MC.player.eye=new Vec3(-2000,64,0);
  offer(flash(100,1,2000,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"separate storm regions cannot share thunder");
 }
 private static void pending(){
  reset();var f=flash(100,1,0,0);offer(f,340,100);tick(110);
  RegionalWeatherAccess.region=(x,z)->false;tick(111);RegionalWeatherAccess.region=(x,z)->true;
  tick(120);offer(f,340,120);tick(121);
  ok(MC.getSoundManager().played.isEmpty(),"leaving coverage cancels delayed thunder permanently");
 }
 private static void active(){
  reset();offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.size()==1,"covered thunder starts normally");
  var unrelated=other();MC.getSoundManager().play(unrelated);
  RegionalWeatherAccess.region=(x,z)->false;tick(101);
  ok(MC.getSoundManager().active.size()==1&&MC.getSoundManager().isActive(unrelated),
      "playing thunder stops outside its source cloud and preserves other audio");
 }
 private static void cloud(){
  reset();StormCloudFootprint.column=false;offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"a regional storm without a cloud overhead is silent");
 }
 private static void above(){
  reset();MC.player.eye=new Vec3(0,501,0);offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"a player inside or above the storm column is silent");
 }
 private static void unready(){
  reset();StormCloudFootprint.ready=false;offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"missing cloud shape data fails closed");
 }
 private static void player(){
  reset();RegionalWeatherAccess.region=(x,z)->Math.abs(x)<100;MC.player.eye=new Vec3(1000,64,0);
  offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"eligibility follows the player rather than a detached camera");
  MC.player.eye=new Vec3(0,64,0);MC.gameRenderer.getMainCamera().position=new Vec3(1000,64,0);
  offer(flash(101,2,0,0),0,101);tick(101);
  ok(MC.getSoundManager().played.size()==1,"detached camera cannot mute a covered player");
 }
 private static void source(){
  reset();offer(flash(100,1,1000,0),0,100);tick(100);
  ok(MC.getSoundManager().active.size()==1,"initial connected storm starts");
  RegionalWeatherAccess.region=(x,z)->x<500;tick(101);
  ok(MC.getSoundManager().active.isEmpty(),"a dissipated source cannot keep rumbling under a different cloud");
 }
 private static void absent(){
  reset();offer(flash(100,1,0,0),0,100);tick(100);MC.player=null;tick(101);
  ok(MC.getSoundManager().active.isEmpty(),"a missing player immediately retires owned thunder");
 }
 private static void due(){
  reset();offer(flash(100,1,0,0),340,100);tick(119);StormCloudFootprint.column=false;tick(120);
  ok(MC.getSoundManager().played.isEmpty(),"coverage is checked at the actual playback tick");
 }
 private static void world(){
  reset();offer(flash(100,1,0,0),0,100);tick(100);offer(flash(101,2,0,0),340,101);
  var unrelated=other();MC.getSoundManager().play(unrelated);MC.level=new ClientLevel();tick(121);
  ok(MC.getSoundManager().active.size()==1&&MC.getSoundManager().isActive(unrelated),"world identity clears old active and queued sounds only");
  ok(MC.getSoundManager().played.size()==2,"world switch never releases a pending old event");
 }
 private static void motion(){
  reset();RegionalWeatherAccess.region=(x,z)->Math.abs(x-(1000-.3*MC.level.time))<5&&Math.abs(z+.09*MC.level.time)<5;
  MC.player.eye=new Vec3(1000,64,0);offer(flash(0,1,1000,0),1700,0);
  for(int t=0;t<=100;t++){MC.player.eye=new Vec3(1000-.3*t,64,-.09*t);tick(t);}
  ok(MC.getSoundManager().played.size()==1,"the event ownership anchor follows the actual weather wind");
  var s=MC.getSoundManager().played.get(0);ok(s.getX()==1000&&s.getZ()==0,"advected ownership does not move the physical sound direction");
 }
 private static void below(){
  reset();MC.player.eye=new Vec3(0,400,0);StormCloudFootprint.bottom=600;
  offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.size()==1,"actual lowest cloud occupancy permits flight below a raised cloud base");
 }
 private static void realField(){
  reset();RegionalWeatherAccess.realField=true;WeatherSample sample=new WeatherSample();
  double chosenX=0,chosenZ=0,clearX=0,clearZ=0;boolean found=false;
  for(int x=-192000;x<=192000&&!found;x+=6000)for(int z=-192000;z<=192000&&!found;z+=6000){
   RegionalWeatherField.sample(1000,0,x,z,sample);if(sample.storm<.8||sample.rain<.25)continue;
   for(int dx=-15000;dx<=15000&&!found;dx+=1500){
    RegionalWeatherField.sample(1001,0,x+dx,z,sample);if(sample.storm>=.5)continue;
    chosenX=x;chosenZ=z;clearX=x+dx;clearZ=z;found=true;
   }
  }
  ok(found,"real deterministic weather provides neighboring storm and clear samples");
  MC.player.eye=new Vec3(chosenX,64,chosenZ);offer(flash(1000,1,chosenX,chosenZ),0,1000);tick(1000);
  ok(MC.getSoundManager().active.size()==1,"actual shared weather accepts a covered source and listener");
  MC.player.eye=new Vec3(clearX,64,clearZ);tick(1001);
  ok(MC.getSoundManager().active.isEmpty(),"actual regional field stops thunder after the player leaves its storm");
 }
 private static SoundInstance nativeThunder(){return new SimpleSoundInstance(SoundEvents.LIGHTNING_BOLT_THUNDER,
   SoundSource.WEATHER,10000,.9f,SoundInstance.createUnseededRandom(),1000,300,1000);}
 private static void nativeAudio(){
  reset();var sounds=MC.getSoundManager();sounds.dispatch=true;
  sounds.play(nativeThunder());ok(sounds.played.isEmpty(),"native lightning audio cannot bypass the regional thunder scheduler");
  offer(flash(100,1,0,0),0,100);tick(100);
  ok(sounds.played.size()==1,"the regional source is whitelisted before the real Forge sound event fires");
  SoundInstance rain=other();sounds.play(rain);ok(sounds.played.size()==2&&sounds.isActive(rain),"the subscriber preserves rain and unrelated assets");
  var nullEvent=new net.minecraftforge.client.event.sound.PlaySoundEvent(null,nativeThunder());nullEvent.setSound(null);
  for(var method:StormThunderAudio.class.getDeclaredMethods())if(method.getParameterCount()==1&&method.getParameterTypes()[0]==net.minecraftforge.client.event.sound.PlaySoundEvent.class)
   try{method.invoke(null,nullEvent);}catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
  ok(nullEvent.getSound()==null,"an earlier listener's suppressed sound remains suppressed");
 }
 private static void vanillaRestore(){
  reset();var sounds=MC.getSoundManager();sounds.dispatch=true;CumulusRenderer.enabled=false;sounds.play(nativeThunder());
  ok(sounds.played.size()==1,"inactive volume clouds preserve the native sound path");
  CumulusRenderer.enabled=true;WeatherClientState.enabled=false;sounds.play(nativeThunder());
  ok(sounds.played.size()==2,"unsynchronised regional weather preserves native thunder");
  WeatherClientState.enabled=true;RegionalWeatherAccess.enabled=false;sounds.play(nativeThunder());
  ok(sounds.played.size()==3,"nonregional dimensions preserve native thunder");
 }
 private static void vsWorld(){
  reset();RegionalWeatherAccess.region=(x,z)->x>900&&x<1100;MC.player.eye=new Vec3(30000000,64,30000000);
  VsPhysics.worldPosition=new Vec3(1000,64-MC.player.getEyeHeight(),0);
  offer(flash(100,1,1000,0),0,100);tick(100);ok(MC.getSoundManager().active.size()==1,"a transformed VS seat can hear local thunder");
  VsPhysics.worldPosition=new Vec3(2000,64-MC.player.getEyeHeight(),0);tick(101);
  ok(MC.getSoundManager().active.isEmpty(),"VS listener follows the transformed world position across storm boundaries");
 }
 private static void shipyard(){
  reset();VsPhysics.shipyard=true;offer(flash(100,1,0,0),0,100);tick(100);
  ok(MC.getSoundManager().played.isEmpty(),"unresolved shipyard coordinates fail closed");
  VsPhysics.shipyard=false;VsPhysics.unavailable=true;offer(flash(101,2,0,0),0,101);tick(101);
  ok(MC.getSoundManager().played.isEmpty(),"missing viewer position is silent");
 }
 private static void idle(){
  reset();for(int t=0;t<200;t++)tick(t);
  ok(VsPhysics.viewerQueries==0,"idle regional weather performs no VS listener queries");
 }
 public static void main(String[] args){switch(args[0]){
  case "outside"->outside();case "gap"->gap();case "pending"->pending();case "active"->active();
  case "cloud"->cloud();case "above"->above();case "unready"->unready();case "player"->player();
  case "source"->source();case "absent"->absent();case "due"->due();case "world"->world();
  case "motion"->motion();case "below"->below();case "real_field"->realField();
  case "native"->nativeAudio();case "vanilla_restore"->vanillaRestore();case "vs_world"->vsWorld();case "shipyard"->shipyard();
  case "idle"->idle();
  default->throw new IllegalArgumentException(args[0]);}
  System.out.println("PASS "+args[0]+" assertions="+checks);
 }
}
