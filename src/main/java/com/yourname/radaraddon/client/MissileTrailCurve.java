package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Stable billboard joins; all points are camera-relative to preserve distant-world precision. */
public final class MissileTrailCurve {
 private MissileTrailCurve(){}
 public static Vec3 side(Vec3 newer,Vec3 center,Vec3 older,Vec3 right,Vec3 previous){
  double dx=older.x-newer.x,dy=older.y-newer.y,dz=older.z-newer.z;
  double x=dz*center.y-dy*center.z,y=dx*center.z-dz*center.x,z=dy*center.x-dx*center.y;
  double len2=x*x+y*y+z*z;
  if(!(len2>1e-9))return previous!=null?previous:right;
  // Preserve the sign of the last non-degenerate join when looking along the trail.
  double inv=(previous!=null&&x*previous.x+y*previous.y+z*previous.z<0?-1:1)/Math.sqrt(len2);
  return new Vec3(x*inv,y*inv,z*inv);
 }
}
