package com.yourname.radaraddon.fleet;

/** Bounded forward terrain envelope, not a global path planner. Heights include water/foliage. */
public final class FleetTerrainCourse {
 /** Sea-level heightmap value (+1) used as the floor when nothing ahead is loaded. */
 static final int SEA_SURFACE=64;
 /** Unloaded columns are assumed to rise this far above the highest loaded column (or the sea). */
 static final int UNKNOWN_RISE=24;
 /** Unknown samples never demand more than the old fixed climb. */
 static final double UNKNOWN_SLOPE=.25;
 /** Inside this descent line to a lower target, unloaded columns no longer hold the round up (tan 8 deg). */
 static final double GLIDE_TAN=.14;
 /** Horizontal blocks per (blocks/tick)^2 needed to pitch onto that line: R sin 8 deg at 120-145 blocks/s^2 plus pitch lag (sim-tuned). */
 static final double PITCH_RUN=1.5;
 private FleetTerrainCourse(){}
 public static FleetTerrainResult scan(double x,double y,double z,double dx,double dz,
                                       double remaining,double speed,FleetTerrainSampler terrain){
  return scan(x,y,z,dx,dz,remaining,speed,Double.NaN,terrain);
 }
 /**
  * @param targetY world height of the aim point; NaN when unknown (no descent-line yield).
  * Missing terrain is a bounded rise, never a known-clear corridor and never an unbounded climb:
  * the 10-16 fixed 0.25 floor climbed for as long as chunks ahead were unloaded (11-02 ONIKS y=232,
  * Kh-32/58/31P y=400+ at world speed), then reached the target 150+ blocks high with 24 blocks left
  * and dived past it into the sea.
  */
 public static FleetTerrainResult scan(double x,double y,double z,double dx,double dz,
                                       double remaining,double speed,double targetY,FleetTerrainSampler terrain){
  double horizontal=Math.hypot(dx,dz);
  if(horizontal<1e-8||remaining<=24)return new FleetTerrainResult(Double.NEGATIVE_INFINITY,false,0);
  dx/=horizontal;dz/=horizontal;
  double horizon=Math.min(192,Math.max(96,speed*50));
  double end=Math.min(horizon,remaining-24),slope=Double.NEGATIVE_INFINITY;
  boolean unknown=false;int count=0,known=SEA_SURFACE;
  int steps=(int)Math.floor(end/4)+1;double[] unknownAt=new double[steps];int unknowns=0;
  for(double d=0;d<=end;d+=4){
   boolean missing=false;
   for(int side=-1;side<=1;side++){
    int h=terrain.height(x+dx*d+dz*side*2,z+dz*d-dx*side*2);count++;
    if(h==Integer.MIN_VALUE){unknown=true;missing=true;continue;}
    known=Math.max(known,h);
    // Begin climbing before the obstacle; retain clearance while crossing its crest.
    double needed=h+8-y;
    if(needed>0)slope=Math.max(slope,Math.min(.9,needed/Math.max(12,d*.65)));
   }
   if(missing&&unknowns<steps)unknownAt[unknowns++]=d;
  }
  // Missing terrain never becomes a known-clear corridor. Do not load chunks here.
  if(unknown){
   double needed=known+UNKNOWN_RISE+8-y;
   // Pitch-over run grows with v^2 (turn radius at the fleet structural g); 2.5x world speed made it 100s of blocks.
   double glideRun=Double.isFinite(targetY)&&y>targetY?(y-targetY)/GLIDE_TAN+PITCH_RUN*speed*speed:0;
   for(int i=0;i<unknowns;i++){
    double d=unknownAt[i];
    if(remaining-d<glideRun)continue;
    if(needed>0)slope=Math.max(slope,Math.min(UNKNOWN_SLOPE,needed/Math.max(12,d*.65)));
   }
  }
  return new FleetTerrainResult(slope,unknown,count);
 }
}
