package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class RegionalRainAudio {
 private static RegionalRainSound sound;
 private RegionalRainAudio(){}
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
  if(event.phase!=TickEvent.Phase.END)return;
  var mc=Minecraft.getInstance();
  if(mc.level==null||!RegionalPrecipitationRenderer.active()){
   if(sound!=null){sound.finish();mc.getSoundManager().stop(sound);sound=null;}return;
  }
  if(sound!=null&&sound.isStopped())sound=null;
  if(sound==null&&RegionalPrecipitationRenderer.soundGain()>.015f){sound=new RegionalRainSound();mc.getSoundManager().play(sound);}
 }
}
