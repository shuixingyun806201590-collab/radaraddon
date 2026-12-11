package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import com.yourname.radaraddon.dhground.client.cloud.StormCloudFootprint;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/** Reviewer additions: real scheduler/coverage with the explicitly bounded device/world fixtures. */
public final class ReviewerBoundaryChecks {
 private static final Minecraft MC=Minecraft.getInstance();
 private static final TickEvent.ClientTickEvent END=new TickEvent.ClientTickEvent(TickEvent.Phase.END);
 private static int checks;
 private static void ok(boolean b,String name){checks++;if(!b)throw new AssertionError(name);}
 private static void reset(){
  MC.level=null;StormThunderAudio.tick(END);MC.getSoundManager().reset();
  MC.level=new ClientLevel();MC.player=new LocalPlayer();MC.player.eye=new Vec3(0,64,0);
  CumulusRenderer.enabled=WeatherClientState.enabled=RegionalWeatherAccess.enabled=true;
  RegionalWeatherAccess.realField=false;RegionalWeatherAccess.region=(x,z)->true;RegionalWeatherAccess.samples=0;
  StormCloudFootprint.ready=StormCloudFootprint.column=true;StormCloudFootprint.bottom=500;StormCloudFootprint.calls=0;
  VsPhysics.worldPosition=null;VsPhysics.shipyard=VsPhysics.unavailable=false;VsPhysics.viewerQueries=0;
 }
 private static void tick(long t){MC.level.time=t;MC.getSoundManager().at(t);StormThunderAudio.tick(END);}
 private static StormFlash flash(long born,int id){var f=new StormFlash();f.born=born;f.cellX=id;f.cellZ=-id;f.x=0;f.y=400;f.z=0;f.span=300;return f;}
 public static void main(String[] args){
  reset();MC.level.time=100;
  ok(StormThunderCoverage.allows(MC.level,100,100,20000,0,0,64,0),"20 km covered boundary accepted");
  ok(RegionalWeatherAccess.samples==41,"single ownership test uses at most 41 regional samples");
  RegionalWeatherAccess.samples=0;StormCloudFootprint.calls=0;
  ok(!StormThunderCoverage.allows(MC.level,100,100,20000.01,0,0,64,0),"over range rejected");
  ok(RegionalWeatherAccess.samples==0&&StormCloudFootprint.calls==0,"over range performs no cloud or regional sampling");
  ok(!StormThunderCoverage.allows(MC.level,100,101,0,0,0,64,0),"future source rejected");
  ok(!StormThunderCoverage.allows(MC.level,100,-3501,0,0,0,64,0),"source older than 180 seconds rejected");
  ok(!StormThunderCoverage.allows(MC.level,100,100,Double.NaN,0,0,64,0),"nonfinite source rejected");
  ok(!StormThunderCoverage.allows(MC.level,Long.MAX_VALUE,Long.MIN_VALUE,0,0,0,64,0),"long overflow age rejected");
  reset();MC.level.time=100;StormThunderAudio.offer(flash(100,1),0,100);tick(100);
  ok(MC.getSoundManager().active.size()==1,"active setup starts");
  CumulusRenderer.enabled=false;tick(101);
  ok(MC.getSoundManager().active.isEmpty(),"disable stops an already playing owned voice");
  CumulusRenderer.enabled=true;tick(102);ok(MC.getSoundManager().played.size()==1,"enable does not revive canceled voice");
  reset();MC.level.time=100;StormThunderAudio.offer(flash(100,1),0,100);tick(100);tick(90);
  ok(MC.getSoundManager().active.isEmpty(),"time reversal stops an old active voice");
  StormThunderAudio.offer(flash(90,2),0,90);tick(90);
  ok(MC.getSoundManager().active.size()==1&&MC.getSoundManager().played.size()==2,"time reversal allows a new valid event");
  reset();MC.getSoundManager().dispatch=true;MC.level.time=100;StormThunderAudio.offer(flash(100,1),0,100);tick(100);
  var owned=MC.getSoundManager().played.get(0);
  var copy=new SimpleSoundInstance(SoundEvents.LIGHTNING_BOLT_THUNDER,SoundSource.WEATHER,owned.getVolume(),owned.getPitch(),SoundInstance.createUnseededRandom(),owned.getX(),owned.getY(),owned.getZ());
  MC.getSoundManager().play(copy);
  ok(MC.getSoundManager().played.size()==1,"identical metadata is not owned source identity");
  MC.level=new ClientLevel();MC.getSoundManager().play(owned);
  ok(MC.getSoundManager().played.size()==1,"old world owned object cannot pass new world whitelist");
  tick(101);ok(MC.getSoundManager().active.isEmpty(),"new world tick retires old world source");
  System.out.println("PASS reviewer boundary assertions="+checks);
 }
}
