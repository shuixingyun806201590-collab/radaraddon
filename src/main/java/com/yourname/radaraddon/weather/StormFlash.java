package com.yourname.radaraddon.weather;

/** Reused visible event slot; identity is cell and absolute birth tick. */
public final class StormFlash {
 public int cellX,cellZ,seed;public long born;public double x,y,z,distanceSquared;public float span;
 public float intensity(long tick,double partial){double t=WeatherMotion.deltaSeconds(tick,partial,born,0);
  if(t<0||t>.9)return 0;return (float)(Math.exp(-t*18)*(1-Math.exp(-t*100))+.55*Math.exp(-(t-.18)*(t-.18)/.002));}
}
