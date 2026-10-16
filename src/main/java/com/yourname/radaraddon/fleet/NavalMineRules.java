package com.yourname.radaraddon.fleet;

/** Gameplay timing only. Unknown/unloaded or dry water never authorizes a trigger. */
public final class NavalMineRules {
 private NavalMineRules(){}
 public static boolean ready(boolean contact,boolean wet,int wetTicks){
  // Mooring is presentation/position keeping, never a fuse prerequisite.
  return wet&&wetTicks>=(contact?100:200);
 }
 public static double radius(boolean contact){return contact?.7:5;}
}
