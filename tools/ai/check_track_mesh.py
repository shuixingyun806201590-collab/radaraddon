from pathlib import Path
import json,subprocess,tempfile
import os,sys
root=Path(__file__).resolve().parents[2]
java=root/'src/main/java/com/yourname/radaraddon/client/TrackRigidMesh.java'
src=java.read_text('utf8')
src='\n'.join(l for l in src.splitlines() if not l.startswith(('package ','import software','import com.')))
cache=java.with_name("TrackPlateCache.java").read_text("utf8")
src="import java.util.WeakHashMap;\n"+src+"\n"+'\n'.join(l for l in cache.splitlines() if not l.startswith(('package ','import ')))
stub="""
class TrackLoop {
 int visits;
 void links(double d,int n,double[] y,double[] z,double[] a,boolean il) {
  visits++;
  for(int i=0;i<n;i++){y[i]=d+i; z[i]=d-i; a[i]=il?1:0;}
 }
}
record GeoVertex(Vector3f position,float texU,float texV){}
record GeoQuad(GeoVertex[] vertices,Vector3f normal){}
record GeoCube(GeoQuad[] quads,Vector3f pivot,Vector3f rot){}
class PoseStack {
 record Pose(Matrix4f pose,Matrix3f normal){}
 Pose value=new Pose(new Matrix4f(),new Matrix3f());
 Pose last(){return value;}
}
class RenderUtils{
 static void translateToPivotPoint(PoseStack p,GeoCube c){p.last().pose().translate(c.pivot());}
 static void translateAwayFromPivotPoint(PoseStack p,GeoCube c){p.last().pose().translate(new Vector3f(c.pivot()).negate());}
 static void rotateMatrixAroundCube(PoseStack p,GeoCube c){
  Vector3f a=c.rot();p.last().pose().rotateZYX(a.z,a.y,a.x);p.last().normal().rotateZYX(a.z,a.y,a.x);
 }
}
class VertexConsumer{
 int n; ArrayList<float[]> data=new ArrayList<>();
 void vertex(float x,float y,float z,float r,float g,float b,float a,float u,float v,int overlay,int light,float nx,float ny,float nz){
  if(overlay!=13||light!=33||r!=.2f||g!=.3f||b!=.4f||a!=1)throw new AssertionError();
  data.add(new float[]{x,y,z,u,v,nx,ny,nz});n++;
 }
}
class Check{
 static Vector3f vec(java.util.Scanner in){return new Vector3f(in.nextFloat(),in.nextFloat(),in.nextFloat());}
 public static void main(String[] args)throws Exception{
 var in=new java.util.Scanner(System.in).useLocale(java.util.Locale.ROOT);
 int visible=0,total=0,fast=0,unique=0,replayed=0;float error=0;
 var leaders=new Object[]{new Object(),new Object(),new Object(),new Object(),new Object(),new Object()};
 for(int tick=1;tick<=3;tick++) {
  long prev=TrackPlateCache.admitted;
  for(int i=0;i<6;i++) {
   var c=TrackPlateCache.row(leaders[i],1+i/2,tick,128);
   if((c!=null)!=(i/2<tick))throw new AssertionError("hull order");
  }
  if(TrackPlateCache.admitted-prev!=1)throw new AssertionError("multiple rebuilds");
 }
 if(TrackPlateCache.row(leaders[0],1,4,129)!=null) throw new AssertionError("oversize");
 var row=TrackPlateCache.row(leaders[0],1,4,128);
 var loop=new TrackLoop(); double[] y=new double[128],z=y.clone(),angle=y.clone();
 for(int i=0;i<128;i++) {
  double dist=i/2;
  TrackPlateCache.layout(row,loop,dist,128,y,z,angle,false);
  if(y[0]!=dist || z[1]!=dist-1 || angle[127]!=0)throw new AssertionError("stale layout");
  y[0]=-3; z[1]=1111; angle[127]=1;
 }
 if(loop.visits!=64)throw new AssertionError("layout hit");
 TrackPlateCache.layout(row,loop,63,128,y,z,angle,true);
 if(angle[127]!=1)throw new AssertionError("interleave invalidation");
 row.remember(10L,2,0,128,y,z,angle);
 if(row.reusable(10L,2,50000000,0)!=128||row.reusable(11L,2,1,0)!=0
        ||row.reusable(10L,3,1,0)!=0 ||row.reusable(10L,3,40000000,1)!=0
        ||row.reusable(10L,3,40000000,2)!=128 ||row.reusable(10L,2,260000000,2)!=0)throw new AssertionError("LOD cadence");
 y[0]=0;z[1]=10;
 row.restore(y,z,angle);
 if(y[0]!=63||z[1]!=62)throw new AssertionError("snapshot copy");
 while(in.hasNext()){
 String label=in.next();int count=in.nextInt();
 var cubes=new ArrayList<GeoCube>();
 var pose=new PoseStack.Pose(new Matrix4f().translation(2,-5,7).rotateYXZ(.6f,-1,.3f).scale(1,1,.5f),new Matrix3f().rotateYXZ(.6f,-1,.3f).scale(1,1,2));
 var ref=new VertexConsumer();
 for(int i=0;i<count;i++){
 var lo=vec(in);var size=vec(in);var pivot=vec(in);var rot=vec(in);
 var q=new GeoQuad[6];
 var m=new Matrix4f(pose.pose()).translate(pivot).rotateZYX(rot.z,rot.y,rot.x).translate(new Vector3f(pivot).negate());
 var mn=new Matrix3f(pose.normal()).rotateZYX(rot.z,rot.y,rot.x);
 for(int j=0;j<6;j++){
  int d=j/2;
  var v=new GeoVertex[4];var normal=new Vector3f().setComponent(d,(j%2)*2-1);
  q[j]=new GeoQuad(v,normal);var tn=mn.transform(normal,new Vector3f());
  for(int k=0;k<4;k++){
   Vector3f p=new Vector3f().setComponent(d,j%2).setComponent((d+1)%3,k%2).setComponent((d+2)%3,k/2).mul(size).add(lo);
   v[k]=new GeoVertex(p,k,j);var t=m.transformPosition(p,new Vector3f());
   ref.vertex(t.x,t.y,t.z,.2f,.3f,.4f,1,k,j,13,33,tn.x,tn.y,tn.z);
  }
 }
 cubes.add(new GeoCube(q,pivot,rot));
 }
 var exact=new TrackRigidMesh(cubes,false);var cached=new TrackRigidMesh(cubes,true);
 var out=new VertexConsumer(); exact.draw(pose,out,33,13,.2f,.3f,.4f,1,null,null);
 if(out.n!=ref.n)throw new AssertionError();
 for(int i=0;i<out.n;i++)for(int j=0;j<8;j++)error=Math.max(error,Math.abs(out.data.get(i)[j]-ref.data.get(i)[j]));
 var opt=new VertexConsumer();cached.draw(pose,opt,33,13,.2f,.3f,.4f,1,null,null);
 var projection = new Matrix4f().perspective(1,1,.05f,1024);
 var view = new Matrix4f().translation(0,0,-24);
 var kept = new VertexConsumer();
 cached.draw(pose,kept,33,13,.2f,.3f,.4f,1,view,projection);
 visible+=kept.n;
 for (int a=0;a<36;a++){
  var mv = new Matrix4f().translation(0,0,-30).rotateXYZ(a*.21f,a*.48f,a*.91f);
  var eye = new Matrix4f(mv).invert().getTranslation(new Vector3f());
  var actual = new VertexConsumer();cached.draw(pose,actual,33,13,.2f,.3f,.4f,1,mv,projection);
  // Three direct draws, one capture, two replays at each new camera orientation.
  for (int pass=0;pass<6;pass++){
   var again=new VertexConsumer();
   cached.drawCached(leaders[0],pose,again,33,13,.2f,.3f,.4f,1,mv,projection);
   if(actual.n!=again.n)throw new AssertionError("leaf count");
   for (int j=0;j<actual.n;j++)if(!java.util.Arrays.equals(actual.data.get(j),again.data.get(j)))throw new AssertionError("leaf changed");
  }
  if(label.endsWith("_link")) {
   if(!row.prepare(pose,cached,mv,projection,0,-6,0) || row.hit(0,1,2,3) || !row.begin(0,1,2,3))
     throw new AssertionError("capture");
   var cap=new VertexConsumer();
   row.finish(0,cached.capture(pose,cap,33,13,.2f,.3f,.4f,1,mv,projection,row.data(),row.offset(0)));
   if(!row.prepare(pose,cached,mv,projection,0,-6,0) || !row.hit(0,1,2,3) || row.hit(0,1,2,3.0001f))
     throw new AssertionError("link pose");
   var replay=new VertexConsumer();
   cached.replay(replay,33,13,.2f,.3f,.4f,1,row.data(),row.offset(0),row.faces(0));
   if(actual.n!=replay.n)throw new AssertionError("changed count");
   for(int j=0;j<actual.n;j++)if(!java.util.Arrays.equals(actual.data.get(j),replay.data.get(j)))throw new AssertionError("vertex replay");
   replayed+=actual.n;
  }
  int k=0;
  for(int i=0;i<opt.n;i+=4){
   float[] v=opt.data.get(i);
   float dot=(eye.x-v[0])*v[5]+(eye.y-v[1])*v[6]+(eye.z-v[2])*v[7];
   boolean same=k<actual.n;
   for(int h=0;same&&h<4;h++)same=java.util.Arrays.equals(opt.data.get(i+h),actual.data.get(k+h));
   if(same)k+=4;
   else if(dot>0.0001f)throw new AssertionError(label+" lost visible quad at "+a+" "+dot);
  }
  if(k!=actual.n)throw new AssertionError("order");
 }
 for(var proj:new Matrix4f[]{projection,new Matrix4f(),new Matrix4f().perspective(1,1,100,1024)}){
  var check=new VertexConsumer();
  cached.draw(pose,check,33,13,.2f,.3f,.4f,1,new Matrix4f(),proj);
  if(check.n!=opt.n) throw new AssertionError("clip fallback");
 }
 var custom=new VertexConsumer();exact.draw(pose,custom,33,13,.2f,.3f,.4f,1,view,projection);
 if(custom.n!=ref.n)throw new AssertionError("custom texture");
 var field=cached.getClass().getDeclaredField("local");field.setAccessible(true);
 int u=((Vector3f[])field.get(cached)).length;
 if(label.endsWith("_link"))System.out.println(label+" vertices="+ref.n+" kept="+opt.n+" perspective="+kept.n+" transforms="+u);
 total+=ref.n;fast+=opt.n;unique+=u;
 }
 if(!(error<.00002f)||fast>=total||visible>=fast||visible==0)throw new AssertionError();
 // With all three camera-space poses changing every frame, a continuously
 // moving first hull must not starve the second and third ones.
 int[] accepted=new int[3];
 for(int tick=5;tick<65;tick++){
  long prev=TrackPlateCache.admitted;
  for(int j=0;j<6;j++){
   var c=TrackPlateCache.row(leaders[j],1+j/2,tick,128);
   if(c.begin(0,tick,2,3)) {
    if(c.hit(0,tick,2,3))throw new AssertionError("in-flight replay");
    c.finish(0,123);
    accepted[j/2]++;
   }
  }
  if(TrackPlateCache.admitted-prev!=1)throw new AssertionError("frame limit");
 }
 for(int n:accepted)if(n!=40)throw new AssertionError("starvation "+n);
 var stablePose = new PoseStack.Pose(new Matrix4f(),new Matrix3f());
 var changing=new Matrix4f();
 for(int tick=65;tick<130;tick++){
  var test=TrackPlateCache.row(leaders[0],1,tick,128);
  changing.translation(tick/10000f,2,3);
  if(test.stable(stablePose,changing,new Matrix4f())||test.stable(stablePose,changing,new Matrix4f()))
   throw new AssertionError("caching a moving camera");
 }
 if(!TrackPlateCache.row(leaders[0],1,130,128).stable(stablePose,changing,new Matrix4f()))
  throw new AssertionError("stable camera ignored");
 if(replayed==0)throw new AssertionError("no link replay");
 System.out.println("PASS replayed="+replayed+" vertices="+total+" kept="+fast+" perspective="+visible+" transforms="+unique+" maxError="+error);
 }}
"""
import math
lines=[]
for f in (root/'src/main/resources/assets/radaraddon/geo').glob('track*.geo.json'):
 for bone in json.loads(f.read_text())['minecraft:geometry'][0]['bones']:
  c=bone.get('cubes',[])
  lines.append(f.stem+'_'+bone['name']+' '+str(len(c)))
  for b in c:
   a=b['origin']+b['size']+b.get('pivot',[0]*3)
   lines.append(' '.join(map(str,[x/16 for x in a]+[math.radians(x) for x in b.get('rotation',[0]*3)])))
with tempfile.TemporaryDirectory() as t:
 f=Path(t)/'Check.java'
 f.write_text(src+stub,encoding='utf8')
 cp=sys.argv[1]
 subprocess.run(['javac','-encoding','UTF-8','-cp',cp,str(f)],check=True)
 subprocess.run(['java','-cp',cp+os.pathsep+t,'Check'],input='\n'.join(lines),text=True,check=True)
