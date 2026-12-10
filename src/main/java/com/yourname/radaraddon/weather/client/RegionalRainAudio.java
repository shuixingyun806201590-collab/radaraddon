package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.weather.PrecipitationLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class RegionalRainAudio {
 private static final int LIMIT=16;
 private static final SoundInstance[] sounds=new SoundInstance[LIMIT];
 private static final long[] started=new long[LIMIT];
 private static final RainAudioSample SAMPLE=new RainAudioSample();
 private static final RandomSource RANDOM=RandomSource.create();
 private static Object world;
 private static int rainSoundTime,next;
 private static long lastTick=Long.MIN_VALUE;
 private RegionalRainAudio(){}
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
  if(event.phase!=TickEvent.Phase.END)return;
  var mc=Minecraft.getInstance();
  if(world!=mc.level){clear(mc);world=mc.level;}
  if(mc.level==null||!RegionalPrecipitationRenderer.active()){
   clear(mc);return;
  }
  long tick=mc.level.getGameTime();if(tick==lastTick)return;lastTick=tick;
  var eye=mc.gameRenderer.getMainCamera().getPosition();
  int cx=Math.floorDiv((int)Math.floor(eye.x),PrecipitationLayout.CELL);
  int cz=Math.floorDiv((int)Math.floor(eye.z),PrecipitationLayout.CELL);
  boolean found=false;
  // The renderer already read these roofs. Never generate chunks or scan blocks for audio.
  for(int i=0;i<4;i++){
   int slot=PrecipitationLayout.slot(cx+RANDOM.nextInt(5)-2,cz+RANDOM.nextInt(5)-2);
   RegionalPrecipitationRenderer.sampleRainSound(slot,eye.x,eye.y,eye.z,SAMPLE);
   if(SAMPLE.valid&&SAMPLE.amount>.01f){found=true;break;}
  }
  if(!found){rainSoundTime=0;return;}
  // Same cadence as vanilla LevelRenderer.tickRain: independent short samples, not a looping asset.
  if(RANDOM.nextInt(3)>=rainSoundTime++)return;rainSoundTime=0;
  var manager=mc.getSoundManager();int slot=-1;
  for(int i=0;i<LIMIT;i++){int candidate=(next+i)&(LIMIT-1);
   if(sounds[candidate]==null||(tick-started[candidate]>=20&&!manager.isActive(sounds[candidate]))){slot=candidate;break;}}
  // Saturation drops a new layer; it never chops off a still-playing vanilla sample.
  if(slot<0)return;
  if(sounds[slot]!=null)manager.stop(sounds[slot]);
  next=(slot+1)&(LIMIT-1);started[slot]=tick;
  sounds[slot]=new RegionalRainSound(SAMPLE);manager.play(sounds[slot]);
 }
 private static void clear(Minecraft mc){
  for(int i=0;i<LIMIT;i++)if(sounds[i]!=null){mc.getSoundManager().stop(sounds[i]);sounds[i]=null;}
  next=rainSoundTime=0;lastTick=Long.MIN_VALUE;SAMPLE.valid=false;
 }
}
