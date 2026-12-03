package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.StormFlash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Fixed 8 sound slots, 64-event de-duplication. Time of flight is measured from the shared birth tick. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class StormThunderAudio {
 private static final long[] born=new long[64],due=new long[8];
 private static final int[] cellX=new int[64],cellZ=new int[64];private static final boolean[] used=new boolean[64],queued=new boolean[8];
 private static final float[] volume=new float[8];private static int next;
 private static Object world;
 private StormThunderAudio(){}
 private static void world(){Object current=Minecraft.getInstance().level;if(world!=current){world=current;java.util.Arrays.fill(used,false);java.util.Arrays.fill(queued,false);next=0;}}
 public static void offer(StormFlash event,double distance,long now){
  world();for(int i=0;i<64;i++)if(used[i]&&born[i]==event.born&&cellX[i]==event.cellX&&cellZ[i]==event.cellZ)return;
  int key=next++&63;used[key]=true;born[key]=event.born;cellX[key]=event.cellX;cellZ[key]=event.cellZ;
  long delay=(long)Math.ceil(distance/340*20);if(event.born>Long.MAX_VALUE-delay)return;long when=event.born+delay;
  if(when<now-5)return;
  int slot=-1;for(int i=0;i<8;i++)if(!queued[i]){slot=i;break;}
  if(slot<0)return;queued[slot]=true;due[slot]=when;volume[slot]=(float)Math.max(.08,.7/(1+distance/2500));
 }
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
  if(event.phase!=TickEvent.Phase.END)return;world();var mc=Minecraft.getInstance();if(mc.level==null)return;
  if(!com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()||!WeatherClientState.ready()
    ||!com.yourname.radaraddon.weather.RegionalWeatherAccess.enabled(mc.level)){java.util.Arrays.fill(queued,false);return;}
  long now=mc.level.getGameTime();for(int i=0;i<8;i++)if(queued[i]&&now>=due[i]){
   queued[i]=false;if(now-due[i]>10)continue;
   mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation(),SoundSource.WEATHER,
       volume[i],1,SoundInstance.createUnseededRandom(),false,0,SoundInstance.Attenuation.NONE,0,0,0,true));
  }
 }
}
