package com.yourname.radaraddon.fleet;

/** Bounded forward terrain envelope, not a global path planner. Heights include water/foliage. */
public final class FleetTerrainCourse {
 private FleetTerrainCourse(){}
 public static FleetTerrainResult scan(double x,double y,double z,double dx,double dz,
                                       double remaining,double speed,FleetTerrainSampler terrain){
  double horizontal=Math.hypot(dx,dz);
  if(horizontal<1e-8||remaining<=24)return new FleetTerrainResult(Double.NEGATIVE_INFINITY,false,0);
  dx/=horizontal;dz/=horizontal;
  double horizon=Math.min(192,Math.max(96,speed*50));
  double end=Math.min(horizon,remaining-24),slope=Double.NEGATIVE_INFINITY;
  boolean unknown=false;int count=0;
  for(double d=0;d<=end;d+=4){
   for(int side=-1;side<=1;side++){
    int h=terrain.height(x+dx*d+dz*side*2,z+dz*d-dx*side*2);count++;
    if(h==Integer.MIN_VALUE){unknown=true;continue;}
    // Begin climbing before the obstacle; retain clearance while crossing its crest.
    double needed=h+8-y;
    if(needed>0)slope=Math.max(slope,Math.min(.9,needed/Math.max(12,d*.65)));
   }
  }
  // Missing terrain never becomes a known-clear corridor. Do not load chunks here.
  if(unknown)slope=Math.max(slope,.25);
  return new FleetTerrainResult(slope,unknown,count);
 }
}
