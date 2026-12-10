package com.yourname.radaraddon.weather.client;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Vanilla rain assets are one-shots. New independently selected samples overlap naturally. */
final class RegionalRainSound extends SimpleSoundInstance {
 RegionalRainSound(RainAudioSample sample){
  super(sample.above?SoundEvents.WEATHER_RAIN_ABOVE:SoundEvents.WEATHER_RAIN,SoundSource.WEATHER,
    (sample.above?.1f:.2f)*Math.max(0,Math.min(1,sample.amount)),sample.above?.5f:1,
    SoundInstance.createUnseededRandom(),sample.x,sample.y,sample.z);
 }
}
