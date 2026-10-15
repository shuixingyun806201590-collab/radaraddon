package com.yourname.radaraddon.fleet;

/** Visual launch schedule in game ticks; independent of real weapon timings. */
public final class FleetStageRules {
 public static final int BOOSTER=1,HEAD=2;
 private FleetStageRules(){}
 public static int due(FleetRound round,int age,boolean vertical,int detached){
  if(round==FleetRound.TERMIT&&age>=round.boost&&(detached&BOOSTER)==0)return BOOSTER;
  if(round==FleetRound.ONIKS&&age>=(vertical?54:18)&&(detached&HEAD)==0)return HEAD;
  return 0;
 }
 public static int jet(int age,boolean vertical,int detached){
  if(!vertical||(detached&HEAD)!=0)return 0;
  return age>=14&&age<34?1:age>=42&&age<50?-1:0;
 }
}
