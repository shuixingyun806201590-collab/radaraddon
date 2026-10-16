package com.yourname.radaraddon.fleet;
/** Game launch course; pure input to the existing aerodynamic integrator, never a velocity override. */
public final class FleetLaunchCourse {
 private FleetLaunchCourse(){}
 public static double[] departure(int age,double ax,double ay,double az,double cx,double cy,double cz){
  double u=Math.max(0,Math.min(1,(age-14)/40.0));u=u*u*(3-2*u);
  double x=ax*(1-u)+cx*u,y=ay*(1-u)+cy*u,z=az*(1-u)+cz*u,len=Math.sqrt(x*x+y*y+z*z);
  return len>1e-8?new double[]{x/len,y/len,z/len}:new double[]{ax,ay,az};
 }
 public static double[] direction(int age,boolean vertical,double ax,double ay,double az,double cx,double cy,double cz,double vy){
  double u=vertical?Math.max(0,Math.min(1,(age-14)/40.0)):1;
  u=u*u*(3-2*u);
  double x=ax*(1-u)+cx*u,y=ay*(1-u)+cy*u,z=az*(1-u)+cz*u;
  if(u>=1)y=Math.max(y,.18-Math.min(0,vy)*.8);
  double len=Math.sqrt(x*x+y*y+z*z);
  return len>1e-8?new double[]{x/len,y/len,z/len}:new double[]{ax,ay,az};
 }
}
