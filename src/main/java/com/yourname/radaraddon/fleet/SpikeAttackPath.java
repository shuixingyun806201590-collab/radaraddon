package com.yourname.radaraddon.fleet;

/** Game distances/ticks only. Smooth early climb and a single terminal descent. */
public final class SpikeAttackPath {
 private SpikeAttackPath(){}
 public static boolean direct(double remaining){return remaining<160;}
 // Keep the slower round's original arc, including its moving-target descent margin.
 public static double height(double initialRange,boolean optical){
  return initialRange>=300?Math.min(optical?80:95,Math.max(optical?40:45,initialRange*.14)):0;
 }
 public static int diveEnd(boolean optical){return optical?110:90;}
 public static double offset(double cruiseHeight,double remaining,boolean optical){
  double t=Math.max(0,Math.min(1,(remaining-diveEnd(optical))/190));
  return cruiseHeight*t*t*(3-2*t);
 }
}
