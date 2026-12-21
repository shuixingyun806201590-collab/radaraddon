package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Soft vertex-alpha geometry; no particle spawning or texture reload is required. */
public final class MissileTrailMesh {
 // Prefixes retain the same world positions when distance or the shared detail budget changes.
 private static final double[] BILLOW_POSITIONS={.4375,.9375,.1875,.6875,.0625,.5625,.3125,.8125};
 private static final double[] LANES={-1,-.64,-.25,.25,.64,1};
 private static final float[] OPACITY={0,.42f,1,1,.42f,0};
 /**
  * Far-plane pull (camera-relative blocks): a vertex farther than this is moved back along its view ray onto it, so the trail keeps its
  * place and size on screen but is not clipped by the projection's far plane (GameRenderer.getDepthFar(), about 4x the view distance;
  * the trail draws to MissileTrailStyle.VIEW). Set by MissileFarTrail for its pass only; infinite = off.
  */
 private static double farCap=Double.POSITIVE_INFINITY;
 private MissileTrailMesh(){}
 public static void farCap(double cap){farCap=cap>1&&Double.isFinite(cap)?cap:Double.POSITIVE_INFINITY;}
 static Vec3 pull(Vec3 p){double l=p.length();return l>farCap?p.scale(farCap/l):p;}
 private static Vec3 side(Vec3 a,Vec3 b,Vec3 cameraRight){
  Vec3 axis=b.subtract(a),normal=axis.cross(a.add(b).scale(-.5));
  return normal.lengthSqr()>1e-9?normal.normalize():cameraRight;
 }
 private static final double[] THIN={-1,0,1};
 // The original integrated opacity across the ribbon is 1.205. Keep
 // that density when reducing five strips to two on thin, distant trails.
 private static final float[] THIN_OPACITY={0,1.205f,0};
 // Vanilla sequential quad indices are (0,1,2,2,3,0), the same
 // two triangles as the fallback. No per-draw index buffers or sorting.
 public static void smoke(BufferBuilder out,Matrix4f m,MissileTrailSegment s,boolean thin,boolean indexed){
  ribbon(out,m,s,thin?THIN:LANES,thin?THIN_OPACITY:OPACITY,indexed);
 }
 public static void smoke(BufferBuilder out,Matrix4f m,MissileTrailSegment s){
  ribbon(out,m,s,LANES,OPACITY,false);
 }
 private static void ribbon(BufferBuilder out,Matrix4f m,MissileTrailSegment s,double[] lanes,float[] opacity,boolean indexed){
  double distance=Math.sqrt(s.distanceSquared());
  float aa=MissileTrailStyle.ribbonAlpha(s.ageA(),distance),ab=MissileTrailStyle.ribbonAlpha(s.ageB(),distance);
  // Adjacent segments share their endpoint side and radius: no turn-dependent gaps or double seams.
  Vec3 a0=s.a().add(s.sideA().scale(-s.widthA())),b0=s.b().add(s.sideB().scale(-s.widthB()));
  for(int i=0;i<lanes.length-1;i++){
   Vec3 a1=s.a().add(s.sideA().scale(s.widthA()*lanes[i+1]));
   Vec3 b1=s.b().add(s.sideB().scale(s.widthB()*lanes[i+1]));
   if(indexed){
    vertex(out,m,a0,.79f,.82f,.85f,aa*opacity[i]);
    vertex(out,m,a1,.79f,.82f,.85f,aa*opacity[i+1]);
    vertex(out,m,b1,.79f,.82f,.85f,ab*opacity[i+1]);
    vertex(out,m,b0,.79f,.82f,.85f,ab*opacity[i]);
   }else quad(out,m,a0,a1,b1,b0,.79f,.82f,.85f,aa*opacity[i],aa*opacity[i+1],ab*opacity[i+1],ab*opacity[i]);
   a0=a1;b0=b1;
  }
 }
 /** Uses an existing bread smoke sprite, with no particle objects and no moving emitter attachment. */
 public static void billows(BufferBuilder out,Matrix4f m,MissileTrailSegment s,Vec3 right,Vec3 up,int count){
  billows(out,m,s,right,up,count,false);
 }
 public static void billows(BufferBuilder out,Matrix4f m,MissileTrailSegment s,Vec3 right,Vec3 up,int count,boolean indexed){
  if(count<=0)return;
  double distance=Math.sqrt(s.distanceSquared()),length=s.a().distanceTo(s.b());
  Vec3 axis=s.b().subtract(s.a()).normalize(),view=s.a().add(s.b()).normalize();
  double visibility=MissileTrailStyle.axisVisibility(length,axis.dot(view));
  for(int j=0;j<count;j++){
   double u=BILLOW_POSITIONS[j],age=s.ageA()+(s.ageB()-s.ageA())*u;
   double phase=(s.seed()&65535)*.021+j*2.39996323;
   double w=s.widthA()+(s.widthB()-s.widthA())*u;
   Vec3 center=s.a().lerp(s.b(),u);
   double radius=w*(1.35+.18*Math.sin(phase*1.7));
   double angle=phase+age*.0015,c=Math.cos(angle),sn=Math.sin(angle);
   Vec3 x=right.scale(c*radius).add(up.scale(sn*radius));
   Vec3 y=up.scale(c*radius*.86).subtract(right.scale(sn*radius*.86));
   float alpha=MissileTrailStyle.fade(age)*MissileTrailStyle.range(distance)
       *(float)((.19+.09*Math.exp(-age/100))*visibility);
   // Thin gaps survive, while overdraw along an end-on path stays bounded.
   float tone=(float)(.84+.07*Math.sin(phase));
   Vec3 lo=center.subtract(x).subtract(y),hi=center.add(x).add(y);
   tex(out,m,lo,0,1,tone,alpha);
   tex(out,m,center.add(x).subtract(y),1,1,tone,alpha);
   tex(out,m,hi,1,0,tone,alpha);
   if(!indexed){
    tex(out,m,lo,0,1,tone,alpha);
    tex(out,m,hi,1,0,tone,alpha);
   }
   tex(out,m,center.subtract(x).add(y),0,0,tone,alpha);
  }
 }
 private static void tex(BufferBuilder out,Matrix4f m,Vec3 p,float u,float v,float tone,float alpha){
  p=pull(p);out.vertex(m,(float)p.x,(float)p.y,(float)p.z).uv(u,v).color(tone,tone+.015f,tone+.025f,alpha).endVertex();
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
  p=pull(p);b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(r,g,bl,a).endVertex();
 }
}
