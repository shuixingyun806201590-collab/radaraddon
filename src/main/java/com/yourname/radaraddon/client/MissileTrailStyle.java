package com.yourname.radaraddon.client;

/** Bounded cosmetic curves shared by the ribbon and textured smoke. Ticks and blocks only. */
public final class MissileTrailStyle {
 private MissileTrailStyle(){}
 public static double clamp(double v){return Math.max(0,Math.min(1,v));}
 public static double smooth(double v){v=clamp(v);return v*v*(3-2*v);}
 public static float fade(double age){return (float)(1-smooth((age-1200)/200));}
 public static double width(double age,double distance){
  double growth=Math.sqrt(Math.max(0,age))*.15;
  return (.18+2.15*(1-Math.exp(-growth/2.15)))*Math.min(1.9,1+distance/1500);
 }
 public static double turbulence(double born,long id){
  double phase=(id&65535)*.003;
  return 1+.10*Math.sin(born*.19+phase)+.045*Math.sin(born*.43-phase);
 }
 public static float range(double distance){return (float)smooth((2000-distance)/150);}
 public static float ribbonAlpha(double age,double distance){
  // Dissipation reduces density before the final fade; retain a thin readable distant trail.
  return fade(age)*(float)(.14+.06*Math.exp(-Math.max(0,age)/160)+.055*smooth((distance-150)/650))*range(distance);
 }
 public static int billows(double length,double width,double distance){
  if(!Double.isFinite(length)||!Double.isFinite(width)||length<=0||width<=0||distance>=2000)return 0;
  return Math.max(1,Math.min(8,(int)Math.ceil(length/Math.max(.7,width*1.5))));
 }
 public static int detailBudget(int particleSetting){return particleSetting==0?1536:particleSetting==1?768:256;}
 public static double axisVisibility(double length,double viewDot){
  // End-on smoke must not stack hundreds of equally opaque billboards on the same pixel.
  double projected=length*Math.sqrt(Math.max(0,1-viewDot*viewDot));
  return .22+.78*smooth(projected/3);
 }
}
