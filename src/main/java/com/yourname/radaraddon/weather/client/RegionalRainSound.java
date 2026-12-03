package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** One continuous source per wet period, fixed pitch; volume follows the regional rain smoothly. */
final class RegionalRainSound extends AbstractTickableSoundInstance {
 private int silent;
 RegionalRainSound(){super(SoundEvents.WEATHER_RAIN,SoundSource.WEATHER,SoundInstance.createUnseededRandom());
  looping=true;delay=0;relative=true;attenuation=Attenuation.NONE;volume=.001f;pitch=1;}
 @Override public boolean canStartSilent(){return true;}
 @Override public void tick(){
  float target=RegionalPrecipitationRenderer.soundGain();volume+=(target-volume)*.08f;pitch=1;
  if(target<.001f){if(++silent>80)stop();}else silent=0;
 }
 void finish(){stop();}
}
