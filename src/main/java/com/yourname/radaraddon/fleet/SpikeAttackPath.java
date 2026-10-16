package com.yourname.radaraddon.fleet;

/** Game distances/ticks only. Smooth early climb and a single terminal descent. */
public final class SpikeAttackPath {
 private SpikeAttackPath(){}
 public static double height(double initialRange){return initialRange>=300?Math.min(120,Math.max(55,initialRange*.16)):0;}
 public static double offset(double cruiseHeight,double remaining){
  double t=Math.max(0,Math.min(1,(remaining-45)/155));
  return cruiseHeight*t*t*(3-2*t);
 }
}
