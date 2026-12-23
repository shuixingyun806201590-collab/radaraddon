package com.yourname.radaraddon.client;

/** Bounded cosmetic curves shared by the ribbon and textured smoke. Ticks and blocks only. */
public final class MissileTrailStyle {
 /** Draw radius of the far trail (blocks; user 10-25: 2000 -> 5000 m), the same as MissileTrailPublish.VIEW. */
 public static final double VIEW=5000;
 /** Up to here the width curve is the pre-10-25 one; past it the trail widens on so it stays a pixel or two wide at VIEW. */
 public static final double WIDE_FROM=2000;
 private MissileTrailStyle(){}
 public static double clamp(double v){return Math.max(0,Math.min(1,v));}
 public static double smooth(double v){v=clamp(v);return v*v*(3-2*v);}
 public static float fade(double age){return (float)(1-smooth((age-1200)/200));}
 public static double width(double age,double distance){
  double growth=Math.sqrt(Math.max(0,age))*.15;
  return (.18+2.15*(1-Math.exp(-growth/2.15)))*(Math.min(1.9,1+distance/1500)+Math.max(0,(distance-WIDE_FROM)/1500));
 }
 public static double turbulence(double born,long id){
  double phase=(id&65535)*.003;
  return 1+.10*Math.sin(born*.19+phase)+.045*Math.sin(born*.43-phase);
 }
 public static float range(double distance){return (float)smooth((VIEW-distance)/150);}
 public static float ribbonAlpha(double age,double distance){
  // Dissipation reduces density before the final fade; retain a thin readable distant trail.
  return fade(age)*(float)(.14+.06*Math.exp(-Math.max(0,age)/160)+.055*smooth((distance-150)/650))*range(distance);
 }
 public static int billows(double length,double width,double distance){
  if(!Double.isFinite(length)||!Double.isFinite(width)||length<=0||width<=0||distance>=VIEW)return 0;
  return Math.max(1,Math.min(8,(int)Math.ceil(length/Math.max(.7,width*1.5))));
 }
 // Estimate projected length from the midpoint ray. Long trails viewed down
 // the axis would otherwise draw eight overlapping sprites on the same pixels.
 static int detailCount(MissileTrailSegment segment,int pressure){
  var a=segment.a();var b=segment.b();
  double d2=segment.distanceSquared(),width=(segment.widthA()+segment.widthB())*.5;
  double length=a.distanceTo(b);
  int full=billows(length,width,Math.sqrt(d2));
  if(full<=1)return full;
  if(d2<=width*width)return 1;
  double x=a.y*b.z-a.z*b.y,y=a.z*b.x-a.x*b.z,z=a.x*b.y-a.y*b.x;
  double projected=Math.sqrt((x*x+y*y+z*z)/d2);
  int visible=Math.min(full,billows(projected,width,Math.sqrt(d2)));
  // Always leave the ribbon, at least one billow and the newly deposited plume.
  if(pressure>0&&segment.ageA()>12)visible=Math.min(visible,pressure>=2?2:4);
  return Math.max(1,visible);
 }
 // Keep the newly deposited ribbon and near-camera smoke at full resolution.
 public static boolean thin(int pressure,double distanceSquared,double age){
  return pressure>0 && age>12 && distanceSquared>(pressure>=2?256*256:720*720);
 }
 public static int detailBudget(int particleSetting){return particleSetting==0?1536:particleSetting==1?768:256;}
 public static double axisVisibility(double length,double viewDot){
  // End-on smoke must not stack hundreds of equally opaque billboards on the same pixel.
  double projected=length*Math.sqrt(Math.max(0,1-viewDot*viewDot));
  return .22+.78*smooth(projected/3);
 }
}
