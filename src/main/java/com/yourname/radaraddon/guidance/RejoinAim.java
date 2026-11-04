package com.yourname.radaraddon.guidance;

/**
 * ONX-1: a missile re-joining the level mid-flight (its chunk reloaded) keeps the aim it already flies. The generic
 * ServerEvents join path used to run WeaponAssignment.assignFromRadarNear at the round's current position on every
 * join, which rewrote the GuidanceContract (MGS reads contract.shipId() first) to whatever lock a radar / designator /
 * player near that point held, possibly a virtual target. MissileGuidanceSystem's own join handler already had this
 * rule (user 10-20); this is the same rule for the ServerEvents path. A freshly launched round (no flight yet) is unchanged.
 */
public final class RejoinAim {
 private RejoinAim(){}
 /** @param flown "fadongji" (bread trail tick counter, persisted in ForgeData) or the fleet flight age */
 public static boolean keepsOwnAim(double flown,long targetShip,long aiTargetShip,boolean coordMode,boolean gpsOnly){
  return flown>0&&(targetShip!=0L||aiTargetShip!=0L||coordMode||gpsOnly);
 }
 /** Ship to re-register on a kept re-join (0 = coordinate-only, nothing to track). */
 public static long ownShip(long targetShip,long aiTargetShip){return targetShip!=0L?targetShip:aiTargetShip;}
}
