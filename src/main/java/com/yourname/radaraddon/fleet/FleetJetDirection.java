package com.yourname.radaraddon.fleet;
import net.minecraft.world.phys.Vec3;
/** Cosmetic port selection in one world-space frame; no force or steering changes. */
public final class FleetJetDirection {
 private FleetJetDirection(){}
 public static Vec3 side(Vec3 axis,Vec3 up,Vec3 desired,int phase){
  Vec3 f=axis.normalize();
  if(f.lengthSqr()<.5)return Vec3.ZERO;
  Vec3 u=up.subtract(f.scale(up.dot(f))).normalize();
  if(u.lengthSqr()<.5)u=(Math.abs(f.y)<.9?new Vec3(0,1,0):new Vec3(1,0,0)).cross(f).normalize();
  Vec3 right=f.cross(u).normalize();
  Vec3 lateral=desired.subtract(f.scale(desired.dot(f)));
  if(!Double.isFinite(lateral.lengthSqr())||lateral.lengthSqr()<1e-8)lateral=u;
  Vec3 exhaust=lateral.normalize().scale(phase>0?-1:1);
  double a=exhaust.dot(u),b=exhaust.dot(right);
  return Math.abs(a)>=Math.abs(b)?u.scale(Math.copySign(1,a)):right.scale(Math.copySign(1,b));
 }
}
