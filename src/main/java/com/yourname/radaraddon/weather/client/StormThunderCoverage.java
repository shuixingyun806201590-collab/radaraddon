package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.RegionalWeatherField;
import com.yourname.radaraddon.weather.WeatherMotion;
import com.yourname.radaraddon.weather.WeatherSample;
import com.yourname.radaraddon.dhground.client.cloud.StormCloudFootprint;
import net.minecraft.world.level.Level;

/**
 * Conservative ownership for the continuous weather field, which has no cloud IDs.
 * Both ends and the connecting regional storm footprint must remain covered. The
 * listener additionally needs a real storm-cloud column overhead, not just regional rain.
 * Main client thread only; fixed work and no chunks, world scans or per-check allocation.
 */
public final class StormThunderCoverage {
 private static final WeatherSample SAMPLE=new WeatherSample();
 private static final double MAX_RANGE=20000,STEP=500;
 private StormThunderCoverage(){}
 public static boolean allows(Level level,long now,long born,double sourceX,double sourceZ,
                              double playerX,double playerY,double playerZ){
  if(level==null||!Double.isFinite(sourceX)||!Double.isFinite(sourceZ)
    ||!Double.isFinite(playerX)||!Double.isFinite(playerY)||!Double.isFinite(playerZ))return false;
  double age=WeatherMotion.deltaSeconds(now,0,born,0);
  if(age<0||age>180)return false;
  // phase(position + wind): a feature travels in the negative X/Z direction.
  double anchorX=sourceX-age*6-WeatherMotion.bendX(now,0)+WeatherMotion.bendX(born,0),
         anchorZ=sourceZ-age*1.8-WeatherMotion.bendZ(now,0)+WeatherMotion.bendZ(born,0);
  double dx=anchorX-playerX,dz=anchorZ-playerZ,distance=Math.hypot(dx,dz);
  if(distance>MAX_RANGE||!StormCloudFootprint.belowCloud(now,playerX,playerY,playerZ))return false;
  // Same strong/raining footprint required at lightning creation, with a visible-rain
  // floor while the event travels. A dry gap never connects two independent storms.
  int steps=Math.max(1,(int)Math.ceil(distance/STEP));
  for(int i=0;i<=steps;i++){
   double amount=(double)i/steps;
   RegionalWeatherAccess.sample(level,0,playerX+dx*amount,playerZ+dz*amount,SAMPLE);
   if(SAMPLE.storm<.65||SAMPLE.rain<=RegionalWeatherField.PRECIPITATION_THRESHOLD)return false;
  }
  return true;
 }
}
