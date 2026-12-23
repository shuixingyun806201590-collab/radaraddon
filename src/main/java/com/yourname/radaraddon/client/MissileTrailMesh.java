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
  double aw0=-s.widthA(),bw0=-s.widthB();
  for(int i=0;i<lanes.length-1;i++){
   double aw1=s.widthA()*lanes[i+1],bw1=s.widthB()*lanes[i+1];
   edge(out,m,s.a(),s.sideA(),aw0,aa*opacity[i]);
   edge(out,m,s.a(),s.sideA(),aw1,aa*opacity[i+1]);
   edge(out,m,s.b(),s.sideB(),bw1,ab*opacity[i+1]);
   if(!indexed){
    edge(out,m,s.a(),s.sideA(),aw0,aa*opacity[i]);
    edge(out,m,s.b(),s.sideB(),bw1,ab*opacity[i+1]);
   }
   edge(out,m,s.b(),s.sideB(),bw0,ab*opacity[i]);
   aw0=aw1;bw0=bw1;
  }
 }
 private static void edge(BufferBuilder out,Matrix4f m,Vec3 point,Vec3 side,double offset,float alpha){
  color(out,m,point.x+side.x*offset,point.y+side.y*offset,point.z+side.z*offset,.79f,.82f,.85f,alpha);
 }
 /** Uses an existing bread smoke sprite, with no particle objects and no moving emitter attachment. */
 public static void billows(BufferBuilder out,Matrix4f m,MissileTrailSegment s,Vec3 right,Vec3 up,int count){
  billows(out,m,s,right,up,count,false);
 }
 public static void billows(BufferBuilder out,Matrix4f m,MissileTrailSegment s,Vec3 right,Vec3 up,int count,boolean indexed){
  if(count<=0)return;
  Vec3 a=s.a(),b=s.b();
  double dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
  double distance=Math.sqrt(s.distanceSquared()),length=Math.sqrt(dx*dx+dy*dy+dz*dz);
  double dot=length>1e-4&&distance>5e-5
      ?(dx*(a.x+b.x)+dy*(a.y+b.y)+dz*(a.z+b.z))/(2*length*distance):0;
  double visibility=MissileTrailStyle.axisVisibility(length,dot);
  float range=MissileTrailStyle.range(distance);
  for(int j=0;j<count;j++){
   double u=BILLOW_POSITIONS[j],age=s.ageA()+(s.ageB()-s.ageA())*u;
   double phase=(s.seed()&65535)*.021+j*2.39996323;
   double w=s.widthA()+(s.widthB()-s.widthA())*u;
   double px=a.x+dx*u,py=a.y+dy*u,pz=a.z+dz*u;
   double radius=w*(1.35+.18*Math.sin(phase*1.7));
   double angle=phase+age*.0015,c=Math.cos(angle),sn=Math.sin(angle);
   double rc=c*radius,rs=sn*radius;
   double xx=right.x*rc+up.x*rs,xy=right.y*rc+up.y*rs,xz=right.z*rc+up.z*rs;
   double yx=up.x*(rc*.86)-right.x*(rs*.86),yy=up.y*(rc*.86)-right.y*(rs*.86),yz=up.z*(rc*.86)-right.z*(rs*.86);
   float alpha=MissileTrailStyle.fade(age)*range*(float)((.19+.09*Math.exp(-age/100))*visibility);
   float tone=(float)(.84+.07*Math.sin(phase));
   tex(out,m,px-xx-yx,py-xy-yy,pz-xz-yz,0,1,tone,alpha);
   tex(out,m,px+xx-yx,py+xy-yy,pz+xz-yz,1,1,tone,alpha);
   tex(out,m,px+xx+yx,py+xy+yy,pz+xz+yz,1,0,tone,alpha);
   if(!indexed){
    tex(out,m,px-xx-yx,py-xy-yy,pz-xz-yz,0,1,tone,alpha);
    tex(out,m,px+xx+yx,py+xy+yy,pz+xz+yz,1,0,tone,alpha);
   }
   tex(out,m,px-xx+yx,py-xy+yy,pz-xz+yz,0,0,tone,alpha);
  }
 }
 // The depth-masked path has no far cap. Avoid both a square root and
 // temporary Vec3s per vertex when it is used or the vertex is already near.
 private static double rayScale(double x,double y,double z){
  double d2=x*x+y*y+z*z;
  return d2>farCap*farCap?farCap/Math.sqrt(d2):1;
 }
 private static void tex(BufferBuilder out,Matrix4f m,double x,double y,double z,float u,float v,float tone,float alpha){
  double k=rayScale(x,y,z);
  out.vertex(m,(float)(x*k),(float)(y*k),(float)(z*k)).uv(u,v).color(tone,tone+.015f,tone+.025f,alpha).endVertex();
 }
 private static void color(BufferBuilder out,Matrix4f m,double x,double y,double z,float r,float g,float b,float alpha){
  double k=rayScale(x,y,z);
  out.vertex(m,(float)(x*k),(float)(y*k),(float)(z*k)).color(r,g,b,alpha).endVertex();
 }
 public static void flame(BufferBuilder out,Matrix4f m,Vec3 head,Vec3 tail,Vec3 right,float freshness,double distance){
  flame(out,m,head,tail,right,freshness,distance,false);
 }
 static void flame(BufferBuilder out,Matrix4f m,Vec3 head,Vec3 tail,Vec3 right,float freshness,double distance,boolean indexed){
  if(freshness<=0)return;
  Vec3 n=side(head,tail,right);double size=Math.min(1.8,1+distance/1800);
  for(int layer=0;layer<3;layer++){
   double w=(.28-layer*.075)*size;
   Vec3 end=head.lerp(tail,1-layer*.22);
   float g=layer==0?.28f:layer==1?.65f:.96f,b=layer==0?.08f:layer==1?.22f:.80f;
   for(int i=0;i<LANES.length-1;i++){
    double w0=w*LANES[i],w1=w*LANES[i+1],t0=w*.1*LANES[i],t1=w*.1*LANES[i+1];
    float alpha=freshness*.55f*OPACITY[i];
    flameEdge(out,m,head,n,w0,g,b,alpha);
    flameEdge(out,m,head,n,w1,g,b,freshness*.55f*OPACITY[i+1]);
    flameEdge(out,m,end,n,t1,g,b,0);
    if(!indexed){
     flameEdge(out,m,head,n,w0,g,b,alpha);
     flameEdge(out,m,end,n,t1,g,b,0);
    }
    flameEdge(out,m,end,n,t0,g,b,0);
   }
  }
 }
 private static void flameEdge(BufferBuilder out,Matrix4f m,Vec3 p,Vec3 axis,double offset,float green,float blue,float alpha){
  color(out,m,p.x+axis.x*offset,p.y+axis.y*offset,p.z+axis.z*offset,1,green,blue,alpha);
 }
}
