package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.StormFlash;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Fixed 8 sound slots, 64-event de-duplication. Time of flight is measured from the shared birth tick. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class StormThunderAudio {
 private static final net.minecraft.sounds.SoundEvent RUMBLE=RegionalRainSound.clip("thunder_low");
 private static int generation;
 private static final long[] born=new long[64],due=new long[8];
 private static final int[] cellX=new int[64],cellZ=new int[64];private static final boolean[] used=new boolean[64],queued=new boolean[8];
 private static final float[] volume=new float[8],pitch=new float[8];
 private static final double[] soundX=new double[8],soundY=new double[8],soundZ=new double[8];
 private static final long[] queuedBorn=new long[8],playingBorn=new long[8];
 private static final double[] playingX=new double[8],playingZ=new double[8];
 private static final SoundInstance[] playing=new SoundInstance[8];private static int next,nextPlaying;
 private static final long[] started=new long[8];
 private static Object world;private static long lastTick;private static boolean tickKnown;
 private StormThunderAudio(){}
 private static void clearSounds(){
  var manager=Minecraft.getInstance().getSoundManager();
  for(int i=0;i<playing.length;i++)if(playing[i]!=null){manager.stop(playing[i]);playing[i]=null;}
  java.util.Arrays.fill(queued,false);nextPlaying=0;
 }
 @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
  clearSounds();world=null;java.util.Arrays.fill(used,false);next=0;tickKnown=false;
 }
 private static void world(){
  Object current=Minecraft.getInstance().level;int audio=RegionalRainSound.generation();
  if(world!=current||generation!=audio){
   clearSounds();generation=audio;
   if(world!=current){world=current;java.util.Arrays.fill(used,false);next=0;tickKnown=false;}
  }
 }
 private static boolean ownsWeather(){var mc=Minecraft.getInstance();return mc.level!=null
   &&com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()&&WeatherClientState.ready()
   &&com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(mc.level);}
 private static boolean enabled(){var mc=Minecraft.getInstance();return mc.player!=null&&ownsWeather()&&RegionalRainSound.audible(mc);}
 private static Vec3 listener(){
  var mc=Minecraft.getInstance();Vec3 at=VsPhysics.viewerPosition(mc.player);
  if(at==null||!Double.isFinite(at.x)||!Double.isFinite(at.y)||!Double.isFinite(at.z)
    ||VsPhysics.isShipyardBlock(mc.level,BlockPos.containing(at)))return null;
  return at.add(0,mc.player.getEyeHeight(),0);
 }
 private static boolean covered(long now,long birth,double x,double z,Vec3 eye){
  if(eye==null)return false;
  var mc=Minecraft.getInstance();
  return StormThunderCoverage.allows(mc.level,now,birth,x,z,eye.x,eye.y,eye.z);
 }
 /** Native LightningBolt sounds bypass our event queue. Regional weather owns this one
  * asset while active; keep the real strike mechanics and every other sound unchanged. */
 @SubscribeEvent public static void onPlaySound(PlaySoundEvent event){
  SoundInstance sound=event.getSound();
  if(sound==null||!sound.getLocation().equals(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation())||!ownsWeather())return;
  event.setSound(null);
 }
 public static void offer(StormFlash event,double distance,long now){
  world();if(!enabled()||event==null||!Double.isFinite(distance)||distance<0||distance>20000)return;
  for(int i=0;i<64;i++)if(used[i]&&born[i]==event.born&&cellX[i]==event.cellX&&cellZ[i]==event.cellZ)return;
  int key=next++&63;used[key]=true;born[key]=event.born;cellX[key]=event.cellX;cellZ[key]=event.cellZ;
  long delay=(long)Math.ceil(distance/340*20);if(event.born>Long.MAX_VALUE-delay)return;long when=event.born+delay;
  if(com.yourname.radaraddon.weather.WeatherMotion.deltaSeconds(now,0,when,0)>.25
    ||!Double.isFinite(event.y)||!Float.isFinite(event.span)
    ||!covered(now,event.born,event.x,event.z,listener()))return;
  int slot=-1;for(int i=0;i<8;i++)if(!queued[i]){slot=i;break;}
  if(slot<0)return;queued[slot]=true;due[slot]=when;volume[slot]=(float)Math.max(.08,.7/(1+distance/2500));
  // A narrow range preserves the low recording. Every client hears the same variation.
  pitch[slot]=.88f+(event.seed&65535)*(.12f/65535);
  soundX[slot]=event.x;soundY[slot]=event.y-event.span*.4;soundZ[slot]=event.z;
  queuedBorn[slot]=event.born;
 }
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
  if(event.phase!=TickEvent.Phase.END)return;world();var mc=Minecraft.getInstance();if(mc.level==null)return;
  if(!enabled()){clearSounds();return;}
  long now=mc.level.getGameTime();if(tickKnown&&now<lastTick){clearSounds();java.util.Arrays.fill(used,false);next=0;}
  lastTick=now;tickKnown=true;
  boolean hasSounds=false;for(int i=0;i<8;i++)if(queued[i]||playing[i]!=null){hasSounds=true;break;}
  if(!hasSounds)return;
  var manager=mc.getSoundManager();var eye=listener();
  // NONE attenuation is only used inside the covered region. A moving player/cloud must
  // retire already-playing voices as well as delayed ones; an old one-shot cannot leak out.
  for(int i=0;i<8;i++)if(playing[i]!=null&&(!covered(now,playingBorn[i],playingX[i],playingZ[i],eye)
    ||(now-started[i]>=20&&!manager.isActive(playing[i])))){manager.stop(playing[i]);playing[i]=null;}
  for(int i=0;i<8;i++)if(queued[i]){
   if(!covered(now,queuedBorn[i],soundX[i],soundZ[i],eye)){queued[i]=false;continue;}
   if(now<due[i])continue;
   queued[i]=false;if(now-due[i]>10)continue;
   int slot=-1;
   for(int k=0;k<8;k++){int candidate=(nextPlaying+k)&7;
    if(playing[candidate]==null||(now-started[candidate]>=20&&!manager.isActive(playing[candidate]))){slot=candidate;break;}}
   if(slot<0)continue;
   if(playing[slot]!=null)manager.stop(playing[slot]);
   // Coverage, not this manual distance gain, decides who can hear the event. Keep the
   // original strike position for direction; only its cloud-ownership anchor advects.
   playing[slot]=new SimpleSoundInstance(RUMBLE.getLocation(),SoundSource.WEATHER,
       volume[i]*(1-.35f*WeatherAtmosphere.shelter()),pitch[i],SoundInstance.createUnseededRandom(),false,0,SoundInstance.Attenuation.NONE,
       soundX[i],soundY[i],soundZ[i],false);
   playingBorn[slot]=queuedBorn[i];playingX[slot]=soundX[i];playingZ[slot]=soundZ[i];
   started[slot]=now;nextPlaying=(slot+1)&7;manager.play(playing[slot]);
  }
 }
}
