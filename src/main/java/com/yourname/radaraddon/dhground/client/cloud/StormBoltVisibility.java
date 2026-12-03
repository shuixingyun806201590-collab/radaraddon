package com.yourname.radaraddon.dhground.client.cloud;
import org.joml.Matrix4fc;
/** Conservative bolt bounds against side planes and positive W; deliberately no vanilla far plane. */
public final class StormBoltVisibility {
 private StormBoltVisibility(){}
 public static boolean visible(Matrix4fc m,double x,double y,double z,float span,int screenHeight){
  double range=Math.sqrt(x*x+y*y+z*z),border=Math.max(4.5,(range+span+1000)*1.65/Math.max(1,screenHeight));
  double cy=y-span*.5,ex=400+border,ey=span*.5+50+border,ez=300+border;
  return plane(m.m03()+m.m00(),m.m13()+m.m10(),m.m23()+m.m20(),m.m33()+m.m30(),x,cy,z,ex,ey,ez)
   &&plane(m.m03()-m.m00(),m.m13()-m.m10(),m.m23()-m.m20(),m.m33()-m.m30(),x,cy,z,ex,ey,ez)
   &&plane(m.m03()+m.m01(),m.m13()+m.m11(),m.m23()+m.m21(),m.m33()+m.m31(),x,cy,z,ex,ey,ez)
   &&plane(m.m03()-m.m01(),m.m13()-m.m11(),m.m23()-m.m21(),m.m33()-m.m31(),x,cy,z,ex,ey,ez)
   &&plane(m.m03(),m.m13(),m.m23(),m.m33(),x,cy,z,ex,ey,ez);
 }
 private static boolean plane(double a,double b,double c,double d,double x,double y,double z,double ex,double ey,double ez){
  double most=a*x+b*y+c*z+d+Math.abs(a)*ex+Math.abs(b)*ey+Math.abs(c)*ez;
  return !Double.isFinite(most)||most>=-1e-4;
 }
}
