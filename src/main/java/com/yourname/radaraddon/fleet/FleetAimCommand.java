package com.yourname.radaraddon.fleet;

/** Game flight adapter: target course plus the incidence needed by the existing gravity/lift kernel. */
public final class FleetAimCommand {
 private FleetAimCommand(){}
 public static double[] direction(double x,double y,double z,double availableG){
  double length=Math.sqrt(x*x+y*y+z*z);
  if(!Double.isFinite(length)||length<1e-8)return null;
  x/=length;y/=length;z/=length;
  // Kernel gravity is 10 blocks/s^2; lift varies linearly with incidence up to 20 degrees.
  // Add only the upward component perpendicular to the requested course. Never override velocity or gravity.
  double incidence=Math.min(.18,Math.toRadians(20)*10/Math.max(10,availableG));
  double bx=x-x*y*incidence,by=y+(1-y*y)*incidence,bz=z-z*y*incidence;
  double norm=Math.sqrt(bx*bx+by*by+bz*bz);
  return new double[]{bx/norm,by/norm,bz/norm};
 }
 public static boolean acquired(double dx,double dy,double dz,double vx,double vy,double vz){
  double d=Math.sqrt(dx*dx+dy*dy+dz*dz),v=Math.sqrt(vx*vx+vy*vy+vz*vz);
  return d>1e-8&&v>1e-8&&(dx*vx+dy*vy+dz*vz)/(d*v)>.9;
 }
}
