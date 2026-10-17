package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Soft vertex-alpha geometry; no particle spawning or texture reload is required. */
public final class MissileTrailMesh {
 private static final double[] LANES={-1,-.64,-.25,.25,.64,1};
 private static final float[] OPACITY={0,.42f,1,1,.42f,0};
 private MissileTrailMesh(){}
 private static float fade(double age){
  double t=Math.max(0,Math.min(1,(age-MissileFarTrailTrack.HOLD)/MissileFarTrailTrack.FADE));
  return (float)(1-t*t*(3-2*t));
 }
 private static double width(double age,double distance){
  // Perspective visibility floor is bounded; no 28-block-wide distant orange boards.
  double growth=Math.sqrt(Math.max(0,age))*.17;
  return (.19+2.4*(1-Math.exp(-growth/2.4)))*Math.min(2.1,1+distance/1300);
 }
 private static Vec3 side(Vec3 a,Vec3 b,Vec3 cameraRight){
  Vec3 axis=b.subtract(a),normal=axis.cross(a.add(b).scale(-.5));
  return normal.lengthSqr()>1e-9?normal.normalize():cameraRight;
 }
 public static void smoke(BufferBuilder out,Matrix4f m,MissileTrailSegment s,Vec3 right,Vec3 up,boolean wisps){
  double distance=Math.sqrt(s.distanceSquared()),range=Math.max(0,Math.min(1,(2000-distance)/200));
  float near=(float)(.48+.52*Math.min(1,distance/100));
  Vec3 n=side(s.a(),s.b(),right);
  double wa=width(s.ageA(),distance),wb=width(s.ageB(),distance);
  float aa=fade(s.ageA())*.26f*near*(float)range,ab=fade(s.ageB())*.26f*near*(float)range;
  for(int i=0;i<LANES.length-1;i++){
   Vec3 a0=s.a().add(n.scale(wa*LANES[i])),a1=s.a().add(n.scale(wa*LANES[i+1]));
   Vec3 b0=s.b().add(n.scale(wb*LANES[i])),b1=s.b().add(n.scale(wb*LANES[i+1]));
   quad(out,m,a0,a1,b1,b0,.79f,.82f,.85f,aa*OPACITY[i],aa*OPACITY[i+1],ab*OPACITY[i+1],ab*OPACITY[i]);
  }
  if(!wisps||s.ageB()<5)return;
  // Two offset, softly edged billows break up the straight ribbon silhouette.
  for(int j=0;j<2;j++){
   double u=j==0?.27:.73,age=s.ageA()+(s.ageB()-s.ageA())*u;
   double phase=(s.seed()&65535)*.17+j*2.4;
   Vec3 center=s.a().lerp(s.b(),u).add(right.scale(Math.sin(phase)*wb*.36)).add(up.scale(Math.cos(phase)*wb*.25));
   puff(out,m,center,right,up,wb*(.72+.14*Math.sin(phase)),fade(age)*.085f*near*(float)range,phase);
  }
 }
 private static void puff(BufferBuilder out,Matrix4f m,Vec3 center,Vec3 right,Vec3 up,double radius,float alpha,double phase){
  for(int i=0;i<10;i++){
   double a=i*Math.PI/5,b=(i+1)*Math.PI/5;
   Vec3 da=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
   Vec3 db=right.scale(Math.cos(b)).add(up.scale(Math.sin(b)));
   double ra=radius*(1+.1*Math.sin(a*3+phase)),rb=radius*(1+.1*Math.sin(b*3+phase));
   vertex(out,m,center,.83f,.85f,.87f,alpha);
   vertex(out,m,center.add(da.scale(ra*.55)),.83f,.85f,.87f,alpha*.6f);
   vertex(out,m,center.add(db.scale(rb*.55)),.83f,.85f,.87f,alpha*.6f);
   quad(out,m,center.add(da.scale(ra*.55)),center.add(da.scale(ra)),center.add(db.scale(rb)),center.add(db.scale(rb*.55)),
       .83f,.85f,.87f,alpha*.6f,0,0,alpha*.6f);
  }
 }
 public static void flame(BufferBuilder out,Matrix4f m,Vec3 head,Vec3 tail,Vec3 right,float freshness,double distance){
  if(freshness<=0)return;
  Vec3 n=side(head,tail,right);double size=Math.min(1.8,1+distance/1800);
  for(int layer=0;layer<3;layer++){
   double w=(.28-layer*.075)*size;
   Vec3 end=head.lerp(tail,1-layer*.22);
   float g=layer==0?.28f:layer==1?.65f:.96f,b=layer==0?.08f:layer==1?.22f:.80f;
   for(int i=0;i<LANES.length-1;i++){
    Vec3 a0=head.add(n.scale(w*LANES[i])),a1=head.add(n.scale(w*LANES[i+1]));
    Vec3 b0=end.add(n.scale(w*.1*LANES[i])),b1=end.add(n.scale(w*.1*LANES[i+1]));
    quad(out,m,a0,a1,b1,b0,1,g,b,freshness*.55f*OPACITY[i],freshness*.55f*OPACITY[i+1],0,0);
   }
  }
 }
 private static void quad(BufferBuilder b,Matrix4f m,Vec3 a,Vec3 c,Vec3 d,Vec3 e,float r,float g,float bl,float aa,float ac,float ad,float ae){
  vertex(b,m,a,r,g,bl,aa);vertex(b,m,c,r,g,bl,ac);vertex(b,m,d,r,g,bl,ad);
  vertex(b,m,a,r,g,bl,aa);vertex(b,m,d,r,g,bl,ad);vertex(b,m,e,r,g,bl,ae);
 }
 private static void vertex(BufferBuilder b,Matrix4f m,Vec3 p,float r,float g,float bl,float a){
  b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(r,g,bl,a).endVertex();
 }
}
