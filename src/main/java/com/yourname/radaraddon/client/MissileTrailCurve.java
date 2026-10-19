package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Stable billboard joins; all points are camera-relative to preserve distant-world precision. */
public final class MissileTrailCurve {
 private MissileTrailCurve(){}
 public static Vec3 side(Vec3 newer,Vec3 center,Vec3 older,Vec3 right,Vec3 previous){
  Vec3 normal=older.subtract(newer).cross(center.scale(-1));
  normal=normal.lengthSqr()>1e-9?normal.normalize():previous!=null?previous:right;
  // Cross products can reverse sign when looking almost straight along the trail.
  if(previous!=null&&normal.dot(previous)<0)normal=normal.scale(-1);
  return normal;
 }
}
