package com.yourname.radaraddon.fleet;

/** Visual suspension clearances against the ordinary rack's underside at y=9/16. */
public final class FleetMountPose {
 private FleetMountPose(){}
 public static double radius(FleetRound r){return switch(r){
  case KH31P -> .18;case KH58,AIM54,R37M -> .19;case LD10 -> .10;case AIM260 -> .10;
  case KH38MT -> .1625;case MK62 -> .175;
  // art/kh35u and art/kh32 mount contracts: body radius under the rail (centre .3215 / .2375).
  case AIR_MEDIUM_ANTISHIP -> .1715;case KH35U -> .216;case KH32 -> .3;
  default -> .1625;
 };}
 public static double center(FleetRound r){return r==FleetRound.S25O?.29:.5625-radius(r)-.025;}
}
