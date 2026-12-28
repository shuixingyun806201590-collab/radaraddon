package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Soft vertex-alpha geometry; no particle spawning or texture reload is required. */
public final class MissileTrailMesh {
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
  float ca=MissileTrailStyle.cooling(s.ageA()),cb=MissileTrailStyle.cooling(s.ageB());
  // Adjacent segments share their endpoint side and radius: no turn-dependent gaps or double seams.
  double aw0=-s.widthA(),bw0=-s.widthB();
  for(int i=0;i<lanes.length-1;i++){
   double aw1=s.widthA()*lanes[i+1],bw1=s.widthB()*lanes[i+1];
   edge(out,m,s.a(),s.sideA(),aw0,ca,aa*opacity[i]);
   edge(out,m,s.a(),s.sideA(),aw1,ca,aa*opacity[i+1]);
   edge(out,m,s.b(),s.sideB(),bw1,cb,ab*opacity[i+1]);
   if(!indexed){
    edge(out,m,s.a(),s.sideA(),aw0,ca,aa*opacity[i]);
    edge(out,m,s.b(),s.sideB(),bw1,cb,ab*opacity[i+1]);
   }
   edge(out,m,s.b(),s.sideB(),bw0,cb,ab*opacity[i]);
   aw0=aw1;bw0=bw1;
  }
 }
 private static void edge(BufferBuilder out,Matrix4f m,Vec3 point,Vec3 side,double offset,float cool,float alpha){
  color(out,m,point.x+side.x*offset,point.y+side.y*offset,point.z+side.z*offset,1-.31f*cool,.92f-.17f*cool,.77f+.08f*cool,alpha);
 }
 /**
  * Sample only the filled central slice of the smoke sprite along the path.
  * Mirror the U direction on each subdivision, so no transparent end caps can
  * form a string of dots. The wider V axis retains the original ragged edges.
  */
 public static void texture(BufferBuilder out,Matrix4f m,MissileTrailSegment s,int count,boolean indexed,
                            float u0,float u1,float v0,float v1){
  if(count<=0)return;
  Vec3 a=s.a(),b=s.b();
  double dx=b.x-a.x,dy=b.y-a.y,dz=b.z-a.z;
  double distance=Math.sqrt(s.distanceSquared()),length=Math.sqrt(dx*dx+dy*dy+dz*dz);
  double dot=length>1e-4&&distance>5e-5
      ?(dx*(a.x+b.x)+dy*(a.y+b.y)+dz*(a.z+b.z))/(2*length*distance):0;
  float visible=(float)MissileTrailStyle.axisVisibility(length,dot)*MissileTrailStyle.range(distance);
  double phase=(s.seed()&65535)*.021;
  float u=u0+(u1-u0)*.34f,other=u0+(u1-u0)*.66f;
  double px=a.x,py=a.y,pz=a.z;
  double wx=s.sideA().x*s.widthA()*1.65,wy=s.sideA().y*s.widthA()*1.65,wz=s.sideA().z*s.widthA()*1.65;
  float alpha=visible*textureAlpha(s.ageA()),cool=MissileTrailStyle.cooling(s.ageA());
  for(int j=1;j<=count;j++){
   double f=j/(double)count,age=s.ageA()+(s.ageB()-s.ageA())*f;
   double width=s.widthA()+(s.widthB()-s.widthA())*f;
   // Perturb intermediate knots only. Adjacent segments always share the same edge.
   double wave=j==count?0:.125*Math.sin(phase+age*.047+j*2.39);
   double sx=s.sideA().x+(s.sideB().x-s.sideA().x)*f;
   double sy=s.sideA().y+(s.sideB().y-s.sideA().y)*f;
   double sz=s.sideA().z+(s.sideB().z-s.sideA().z)*f;
   double x=a.x+dx*f+sx*wave*width,y=a.y+dy*f+sy*wave*width,z=a.z+dz*f+sz*wave*width;
   double w=width*(1.65+wave);
   double ex=sx*w,ey=sy*w,ez=sz*w;
   float endAlpha=visible*textureAlpha(age),endCool=MissileTrailStyle.cooling(age);
   tex(out,m,px-wx,py-wy,pz-wz,u,v0,cool,alpha);
   tex(out,m,px+wx,py+wy,pz+wz,u,v1,cool,alpha);
   tex(out,m,x+ex,y+ey,z+ez,other,v1,endCool,endAlpha);
   if(!indexed){
    tex(out,m,px-wx,py-wy,pz-wz,u,v0,cool,alpha);
    tex(out,m,x+ex,y+ey,z+ez,other,v1,endCool,endAlpha);
   }
   tex(out,m,x-ex,y-ey,z-ez,other,v0,endCool,endAlpha);
   px=x;py=y;pz=z;wx=ex;wy=ey;wz=ez;alpha=endAlpha;cool=endCool;
   float swap=u;u=other;other=swap;
  }
 }
 private static float textureAlpha(double age){
  return MissileTrailStyle.fade(age)*(.36f+.14f*(1-MissileTrailStyle.cooling(age)));
 }
 // The depth-masked path has no far cap. Avoid both a square root and
 // temporary Vec3s per vertex when it is used or the vertex is already near.
 static double rayScale(double x,double y,double z){
  double d2=x*x+y*y+z*z;
  return d2>farCap*farCap?farCap/Math.sqrt(d2):1;
 }
 private static void tex(BufferBuilder out,Matrix4f m,double x,double y,double z,float u,float v,float cool,float alpha){
  double k=rayScale(x,y,z);
  out.vertex(m,(float)(x*k),(float)(y*k),(float)(z*k)).uv(u,v).color(1f-.14f*cool,.94f-.03f*cool,.82f+.18f*cool,alpha).endVertex();
 }
 private static void color(BufferBuilder out,Matrix4f m,double x,double y,double z,float r,float g,float b,float alpha){
  double k=rayScale(x,y,z);
  out.vertex(m,(float)(x*k),(float)(y*k),(float)(z*k)).color(r,g,b,alpha).endVertex();
 }
}
