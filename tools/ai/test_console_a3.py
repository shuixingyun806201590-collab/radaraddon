"""PL-008 A3: A+ 3D parts, 3D item icons, cables routed behind the panels, wiring-mode ghost + hit tests, vertex budget.

Compiles the REAL pure mesh / routing classes (client/console/ConsoleMesh, ConsolePartMesh, ConsoleCableMesh, console/
ConsoleCablePath …) next to the console_fixtures stubs and checks:
  A  every part × size × LOD × state is a real 3D mesh: finite, inside its footprint, non-zero thickness / bbox volume,
     side faces present (not a flat decal), every quad textured from the console sprite set, bottom faces culled.
  B  LOD: detail 0 <= 1 <= 2 quads; segments 6/8/12.
  C  state animation is geometry: knob / wheel / needle angles, toggle lever up/down, button cap travel, lamp glow.
  D  sockets sit exactly on ConsolePortGeometry port slots; CRT screen depth sits between glass and bezel top.
  E  cables: the real search_operator template + 5 extra layouts — every routed cable starts at its port going straight
     into the panel, never enters any panel's front prism except its own two plug stubs (slab test + an independent
     point-sampling test), ends at the far port; lanes deterministic.
  F  hit tests: wiring-mode ghost (front) and back route both hit by a ray; plain catenary still used for the ghost.
  G  vertex budget: old placeholder (git 792bf38c ConsolePartModels + old catenary cable) vs new, template x4 load
     (128 parts / 192 cables), all LODs.
  H  assets: item models are builtin/entity (no item/generated), BEWLR wired, textures present, block models use A+.
--old: A3 classes absent on 792bf38c (must fail).  --mutate: each source mutation must make the harness fail.
--preview DIR: dump the meshes and rasterise PNG previews (art/radar_console/a3/).
Nothing here starts Minecraft: "stub-harness passes", never "game verified".
"""
import json
import os
import subprocess
import sys
from pathlib import Path

import console_fixtures as fx

ROOT = fx.ROOT
OLD_REV_A3 = "792bf38c"
TEMPLATE = ROOT / "src/main/resources/data/radaraddon/console_templates/search_operator.json"
FC_TEMPLATE = ROOT / "src/main/resources/data/radaraddon/console_templates/fire_control.json"
ASSETS = ROOT / "src/main/resources/assets/radaraddon"

A3_REAL = ["client/console/ConsolePixelFont.java", "client/console/ConsoleSlantGeometry.java", "client/console/ConsolePartMeshCache.java", "client/console/ConsoleMeshSink.java", "client/console/ConsoleMesh.java", "client/console/ConsolePartSprite.java",
           "client/console/ConsolePartMesh.java", "client/console/ConsoleCableMesh.java"]

STUBS = {
    "com.mojang.blaze3d.vertex.PoseStack": '''public class PoseStack { public static class Pose { public org.joml.Matrix4f pose(){return new org.joml.Matrix4f();} public org.joml.Matrix3f normal(){return new org.joml.Matrix3f();} }
 public void pushPose(){} public void popPose(){} public void translate(double x,double y,double z){} public void mulPose(org.joml.Quaternionf q){} public Pose last(){return new Pose();} public void scale(float a,float b,float c){} }''',
    "com.mojang.blaze3d.vertex.VertexConsumer": '''public interface VertexConsumer { VertexConsumer vertex(org.joml.Matrix4f m,float x,float y,float z); VertexConsumer color(int r,int g,int b,int a); VertexConsumer uv(float u,float v);
 VertexConsumer overlayCoords(int o); VertexConsumer uv2(int l); VertexConsumer normal(org.joml.Matrix3f m,float x,float y,float z); void endVertex(); }''',
    "com.mojang.math.Axis": '''public enum Axis { XP, YP, ZP; public org.joml.Quaternionf rotationDegrees(float d){return new org.joml.Quaternionf();} }''',
    "org.joml.Matrix4f": "public class Matrix4f {}",
    "org.joml.Matrix3f": "public class Matrix3f {}",
    "org.joml.Quaternionf": "public class Quaternionf {}",
}


def template_java(path=None):
    d = json.loads((path or TEMPLATE).read_text(encoding="utf-8"))
    q = lambda s: '"' + str(s) + '"'
    blocks = ",".join("{" + ",".join(q(x) for x in (b["id"], b["kind"], *b["at"], b.get("facing", "north"))) + "}" for b in d["blocks"])
    parts = []
    for p in d["parts"]:
        size = p.get("size", [0, 0])
        st = p.get("state", {})
        parts.append("{" + ",".join(q(x) for x in (p["id"], p["on"], p["type"], *p["cell"], *size, json.dumps(st).replace('"', "'"), p.get("label", p["id"]))) + "}")
    cables = ",".join("{" + q(c["from"]) + "," + q(c["to"]) + "}" for c in d["cables"])
    upper = sum(1 for c in d["cables"] for ref in (c["from"], c["to"])
                if not ref.startswith("core.") and next(b for b in d["blocks"] if b["id"] == next(p for p in d["parts"] if p["id"] == ref.split(".")[0])["on"])["kind"] in ("wall", "slant"))
    return blocks, ",".join(parts), cables, len(d["cables"]), upper


def harness(dump=None, path=None, tag=""):
    blocks, parts, cables, n_cables, n_upper = template_java(path)
    return r'''
import com.yourname.radaraddon.console.*;import com.yourname.radaraddon.client.console.*;import net.minecraft.core.*;import net.minecraft.nbt.*;import java.util.*;
public class A3Checks {
 static int n;static void req(boolean c,String m){if(!c)throw new AssertionError(m);n++;}
 static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
 static final class Cap implements ConsoleMeshSink { final List<float[]> v=new ArrayList<>();
  public void vertex(int s,float x,float y,float z,float u,float vv,float nx,float ny,float nz,int argb,boolean glow){v.add(new float[]{s,x,y,z,u,vv,nx,ny,nz,Float.intBitsToFloat(argb),glow?1:0});}
  int argb(float[] q){return Float.floatToRawIntBits(q[9]);} }
 static Cap mesh(ConsolePartType t,int w,int h,CompoundTag s,int d,boolean pw){Cap c=new Cap();ConsolePartMesh.build(t,w,h,s,d,pw,new ConsoleMesh(c));return c;}
 static CompoundTag st(ConsolePartType t){CompoundTag s=new CompoundTag();t.initState(s);return s;}
 /** centroid angle (deg, atan2 from centre) of vertices matching a predicate */
 static double angleOf(Cap c,float cx,float cy,java.util.function.Predicate<float[]> p){double sx=0,sy=0;int k=0;for(float[] q:c.v)if(p.test(q)){sx+=q[1];sy+=q[2];k++;}req(k>0,"no vertices for angle probe");return Math.toDegrees(Math.atan2(sy/k-cy,sx/k-cx));}
 static double angDiff(double a,double b){double d=((a-b)%360+540)%360-180;return Math.abs(d);}
 // ---------------------------------------------------------------- layouts
 static final class Panel{final String id;final ConsoleFaceFrame f;final int bx,by,bz;Panel(String id,ConsoleFaceFrame f,int x,int y,int z){this.id=id;this.f=f;bx=x;by=y;bz=z;}}
 static Direction dir(String s){switch(s){case "south":return Direction.SOUTH;case "east":return Direction.EAST;case "west":return Direction.WEST;default:return Direction.NORTH;}}
 static Panel panel(String id,String kind,int x,int y,int z,String facing){ConsolePanelKind k=kind.equals("desk")?ConsolePanelKind.DESK:kind.equals("slant")?ConsolePanelKind.SLANT:ConsolePanelKind.WALL;
  return new Panel(id,k==ConsolePanelKind.DESK?ConsoleFaceFrame.of(k,Direction.UP,dir(facing)):ConsoleFaceFrame.of(k,dir(facing),dir(facing)),x,y,z);}
 static Set<String> occ(List<Panel> ps){Set<String> o=new HashSet<>();o.add("0,0,0");for(Panel p:ps)o.add(p.bx+","+p.by+","+p.bz);for(int[] f:FRAMES)o.add(f[0]+","+f[1]+","+f[2]);return o;}
 static int[][] FRAMES={};
 static List<int[]> solids(List<Panel> ps){List<int[]> o=new ArrayList<>();o.add(new int[]{0,0,0});for(Panel p:ps)o.add(new int[]{p.bx,p.by,p.bz});for(int[] f:FRAMES)o.add(f.clone());return o;}
 /** same rule as ConsoleCableGeometry.fronts: faces whose front neighbour is a member block are hidden */
 static List<double[]> fronts(List<Panel> ps){Set<String> o=occ(ps);List<double[]> out=new ArrayList<>();
  for(int f=0;f<4;f++){Direction d=ConsoleCorePorts.faceDirection(Direction.NORTH,f);if(o.contains(d.getStepX()+","+d.getStepY()+","+d.getStepZ()))continue;out.add(ConsoleCablePath.prism(ConsoleCorePorts.frame(Direction.NORTH,f),0,0,0));}
  for(Panel p:ps){int[] a=ConsoleCablePath.frontNeighbour(p.f);if(o.contains((p.bx+a[0])+","+(p.by+a[1])+","+(p.bz+a[2])))continue;out.add(ConsoleCablePath.prism(p.f,p.bx,p.by,p.bz));}return out;}
 static ConsoleCablePath.End partEnd(Panel p,ConsolePart part,int slot){double[] l=ConsolePortGeometry.partLocal(p.f,part,slot,part.type.ports.size());
  return new ConsoleCablePath.End(new double[]{l[0]+p.bx,l[1]+p.by,l[2]+p.bz},ConsolePortGeometry.normal(p.f),new double[]{p.bx,p.by,p.bz},ConsoleCablePath.exit(p.f));}
 static ConsoleCablePath.End coreEnd(int code){return new ConsoleCablePath.End(ConsolePortGeometry.coreLocal(Direction.NORTH,code),ConsolePortGeometry.coreNormal(Direction.NORTH,code),new double[]{0,0,0},ConsoleCablePath.CORE_EXIT.clone());}
 /** independent check (point sampling, not the slab code): no interior route point in any panel / core front prism */
 static int sampleViolations(double[] pts,List<Panel> ps){int bad=0;int segs=pts.length/3-1;List<Object[]> faces=new ArrayList<>();
  Set<String> o=occ(ps);for(int f=0;f<4;f++){Direction d=ConsoleCorePorts.faceDirection(Direction.NORTH,f);if(!o.contains(d.getStepX()+","+d.getStepY()+","+d.getStepZ()))faces.add(new Object[]{ConsoleCorePorts.frame(Direction.NORTH,f),new int[]{0,0,0}});}
  for(Panel p:ps){Direction fd=p.f.kind==ConsolePanelKind.DESK?Direction.UP:p.f.facing;if(!o.contains((p.bx+fd.getStepX())+","+(p.by+fd.getStepY())+","+(p.bz+fd.getStepZ())))faces.add(new Object[]{p.f,new int[]{p.bx,p.by,p.bz}});}
  for(int i=1;i<segs-1;i++)for(int k=1;k<40;k++){double t=k/40.0;double x=pts[i*3]+(pts[i*3+3]-pts[i*3])*t,y=pts[i*3+1]+(pts[i*3+4]-pts[i*3+1])*t,z=pts[i*3+2]+(pts[i*3+5]-pts[i*3+2])*t;
   for(Object[] fo:faces){ConsoleFaceFrame f=(ConsoleFaceFrame)fo[0];int[] ofs=(int[])fo[1];double[] st=f.localToFace(x-ofs[0],y-ofs[1],z-ofs[2]);if(st[0]>0.001&&st[0]<0.999&&st[1]>0.001&&st[1]<0.999&&st[2]>0.01&&st[2]<0.74)bad++;}}
  return bad;}
 static int routeChecks=0;
 static double[] checkRoute(String tag,ConsoleCablePath.End a,ConsoleCablePath.End b,int lane,List<Panel> ps){
  double[] r=ConsoleCablePath.route(a,b,lane,fronts(ps),solids(ps));int m=r.length/3;
  req(m>=4,tag+": route has stubs + trunk");
  req(near(r[0],a.port()[0],1e-9)&&near(r[1],a.port()[1],1e-9)&&near(r[2],a.port()[2],1e-9),tag+": starts at port A");
  req(near(r[r.length-3],b.port()[0],1e-9)&&near(r[r.length-2],b.port()[1],1e-9)&&near(r[r.length-1],b.port()[2],1e-9),tag+": ends at port B");
  // first / last segment = straight into the panel along -normal
  double dx=r[3]-r[0],dy=r[4]-r[1],dz=r[5]-r[2],l=Math.sqrt(dx*dx+dy*dy+dz*dz);
  req(near(dx/l,-a.normal()[0],1e-9)&&near(dy/l,-a.normal()[1],1e-9)&&near(dz/l,-a.normal()[2],1e-9),tag+": A stub goes into the panel");
  double ex=r[r.length-6]-r[r.length-3],ey=r[r.length-5]-r[r.length-2],ez=r[r.length-4]-r[r.length-1],el=Math.sqrt(ex*ex+ey*ey+ez*ez);
  req(near(ex/el,-b.normal()[0],1e-9)&&near(ey/el,-b.normal()[1],1e-9)&&near(ez/el,-b.normal()[2],1e-9),tag+": B stub goes into the panel");
  // stub turn point inside the owner block
  for(int k=0;k<3;k++){req(r[3+k]>a.blockMin()[k]&&r[3+k]<a.blockMin()[k]+1,tag+": A turn point inside its block");}
  // orthogonal trunk (cable tray): every interior segment axis-aligned
  for(int i=1;i<m-2;i++){int nz=0;for(int k=0;k<3;k++)if(Math.abs(r[i*3+3+k]-r[i*3+k])>1e-9)nz++;req(nz<=1,tag+": trunk segment "+i+" axis-aligned");}
  req(ConsoleCablePath.blocked(r,fronts(ps))<1e-9,tag+": slab test says the route enters a front prism ("+ConsoleCablePath.blocked(r,fronts(ps))+")");
  req(sampleViolations(r,ps)==0,tag+": sampled points in front of a panel");
  routeChecks++;return r;}
 // ---------------------------------------------------------------- template
 static final String[][] T_BLOCKS={'''+blocks+'''};
 static final String[][] T_PARTS={'''+parts+'''};
 static final String[][] T_CABLES={'''+cables+'''};
 static final Map<String,Panel> TP=new LinkedHashMap<>();static final Map<String,Object[]> TPART=new LinkedHashMap<>();
 static void loadTemplate(){List<int[]> fr=new ArrayList<>();for(String[] b:T_BLOCKS){if(b[1].equals("frame")){fr.add(new int[]{Integer.parseInt(b[2]),Integer.parseInt(b[3]),Integer.parseInt(b[4])});continue;}TP.put(b[0],panel(b[0],b[1],Integer.parseInt(b[2]),Integer.parseInt(b[3]),Integer.parseInt(b[4]),b[5]));}
  for(String[] p:T_PARTS){ConsolePartType t=ConsolePartTypes.byId(p[2]);int w=Integer.parseInt(p[5]),h=Integer.parseInt(p[6]);if(w==0){w=t.w;h=t.h;}
   CompoundTag s=st(t);String js=p[7];if(js.contains("'Pos': 1"))s.putByte("Pos",(byte)1);{java.util.regex.Matcher mc=java.util.regex.Pattern.compile("'Code': ([0-9]+)").matcher(js);if(mc.find())s.putFloat("Code",Float.parseFloat(mc.group(1)));}if(js.contains("'Val'")){}
   if(t.id.equals("label")||t.id.equals("annunciator"))s.putString("Text",p[8]);
   TPART.put(p[0],new Object[]{TP.get(p[1]),new ConsolePart(ConsoleHit.cell(Integer.parseInt(p[3]),Integer.parseInt(p[4])),t,w,h,s,p[0])});}FRAMES=fr.toArray(new int[0][]);}
 static ConsoleCablePath.End tEnd(String ref,boolean[] isCore){if(ref.startsWith("core.")){isCore[0]=true;return coreEnd(ConsoleCorePorts.byId(ref.substring(5)).code());}
  String[] a=ref.split("[.]",2);Object[] pp=TPART.get(a[0]);ConsolePart part=(ConsolePart)pp[1];return partEnd((Panel)pp[0],part,ConsolePartPorts.slotIndex(part,a[1]));}
 static ConsoleSignal tType(String ref){if(ref.startsWith("core."))return ConsoleCorePorts.byId(ref.substring(5)).type();String[] a=ref.split("[.]",2);ConsolePart part=(ConsolePart)TPART.get(a[0])[1];
  return ConsoleSignal.byCode(part.type.portSignal(part.state,part.type.port(a[1])));}
 // old placeholder vertex count (git 792bf38c)
 static final class Count implements com.mojang.blaze3d.vertex.VertexConsumer{int v;public Count vertex(org.joml.Matrix4f m,float x,float y,float z){return this;}public Count color(int r,int g,int b,int a){return this;}public Count uv(float u,float vv){return this;}
  public Count overlayCoords(int o){return this;}public Count uv2(int l){return this;}public Count normal(org.joml.Matrix3f m,float x,float y,float z){return this;}public void endVertex(){v++;}}
 static int oldPart(ConsolePart p,int detail){Count c=new Count();OldPartModels.draw(p,new com.mojang.blaze3d.vertex.PoseStack(),c,0f,0f,0,0,detail,true,0f);return c.v;}
 static int oldCable(double[] ghost,ConsoleSignal t,boolean nearLod){int m=ghost.length/3;int step=nearLod||m<=3?1:Math.max(1,(m-1)/2);int v=0,prev=0;
  for(int i=step;i<m;i+=step){v+=8;if(t.ring!=0&&(i%2==0)&&i<m-1&&nearLod)v+=24;prev=i;}if(prev!=m-1)v+=8;return v;}
 static int newCable(double[] route,ConsoleSignal t,boolean nearLod,ConsolePortGeometry dummy){Cap c=new Cap();ConsoleMesh mm=new ConsoleMesh(c);ConsoleCableMesh.route(mm,route,t,t.body,nearLod);if(!nearLod)return c.v.size();
  ConsoleCableMesh.backPlug(mm,route,true,t);ConsoleCableMesh.backPlug(mm,route,false,t);return c.v.size();}
 public static void main(String[] args) throws Exception {
  // ================= A: 3D, textured, inside footprint
  int sprites=ConsolePartSprite.count();
  for(ConsolePartType t:ConsolePartTypes.all())for(int[] sz:t.sizes)for(int d=0;d<=2;d++)for(int pw=0;pw<2;pw++){
   CompoundTag s=st(t);if(t.id.equals("lamp"))s.putBoolean("On",true);if(t.id.equals("label"))s.putString("Text","PWR 1");if(t.id.equals("digits"))s.putFloat("Val",-12.5f);
   Cap c=mesh(t,sz[0],sz[1],s,d,pw==1);String tag=t.id+" "+sz[0]+"x"+sz[1]+" d"+d+(pw==1?"":" unpowered");
   req(!c.v.isEmpty()&&c.v.size()%4==0,tag+": quads");
   float x0=1e9f,y0=1e9f,z0=1e9f,x1=-1e9f,y1=-1e9f,z1=-1e9f;double side=0;
   for(int i=0;i<c.v.size();i++){float[] q=c.v.get(i);for(int k=1;k<=8;k++)req(Float.isFinite(q[k]),tag+": finite");
    req(q[0]>=0&&q[0]<sprites,tag+": sprite index");req(q[4]>=-1e-4&&q[4]<=16.0001&&q[5]>=-1e-4&&q[5]<=16.0001,tag+": uv in sprite 0..16 "+q[4]+","+q[5]);
    req(Math.abs(Math.sqrt(q[6]*q[6]+q[7]*q[7]+q[8]*q[8])-1)<1e-3,tag+": unit normal");
    x0=Math.min(x0,q[1]);y0=Math.min(y0,q[2]);z0=Math.min(z0,q[3]);x1=Math.max(x1,q[1]);y1=Math.max(y1,q[2]);z1=Math.max(z1,q[3]);
    if(i%4==0&&Math.abs(q[8])<0.5){float[] a=c.v.get(i),b=c.v.get(i+1),cc=c.v.get(i+2);double ux=b[1]-a[1],uy=b[2]-a[2],uz=b[3]-a[3],vx=cc[1]-a[1],vy=cc[2]-a[2],vz=cc[3]-a[3];
     double cx=uy*vz-uz*vy,cy=uz*vx-ux*vz,cz=ux*vy-uy*vx;side+=Math.sqrt(cx*cx+cy*cy+cz*cz);}
    if(i%4==0){req(!(q[8]<-0.99&&Math.abs(q[3])<1e-6&&!t.id.equals("toggle2")&&!t.id.equals("toggle3")),tag+": no bottom face glued to the panel (culled)");}}
   req(x0>=-0.051f&&y0>=-0.051f&&x1<=sz[0]+0.051f&&y1<=sz[1]+0.051f,tag+": inside footprint ["+x0+","+y0+"]-["+x1+","+y1+"]");
   req(z0>=-1e-4f&&z1<=(t.id.equals("joystick")?2.0f:1.3f),tag+": height 0.."+z1);
   req(z1-z0>=0.1f*ConsoleMesh.PX&&(x1-x0)*(y1-y0)*(z1-z0)>1e-4,tag+": non-zero volume / thickness "+(z1-z0));
   req(side>1e-4,tag+": has side faces (3D, not a decal)");
  }
  // ================= B: LOD
  req(ConsolePartMesh.segments(0)==4&&ConsolePartMesh.segments(1)==8&&ConsolePartMesh.segments(2)==8,"LOD segments 4/8/8 (polygonal, user r3)");
  for(ConsolePartType t:ConsolePartTypes.all()){int[] sz=t.sizes[t.sizes.length-1];CompoundTag s=st(t);if(t.id.equals("label"))s.putString("Text","AB");
   int q0=mesh(t,sz[0],sz[1],s,0,true).v.size(),q1=mesh(t,sz[0],sz[1],s,1,true).v.size(),q2=mesh(t,sz[0],sz[1],s,2,true).v.size();
   req(q0<=q1&&q1<=q2,t.id+": LOD monotone "+q0+"/"+q1+"/"+q2);req(q0<q2||q2<=48,t.id+": far LOD cheaper than near (parts of <= 2 boxes are already minimal)");}
  // ================= C: animation is geometry
  final float PX=ConsoleMesh.PX;
  for(float val:new float[]{0f,0.25f,0.5f,1f}){CompoundTag s=st(ConsolePartTypes.KNOB);s.putFloat("Val",val);Cap c=mesh(ConsolePartTypes.KNOB,1,1,s,2,true);
   double a=angleOf(c,0.5f,0.5f,q->c.argb(q)==0xFFF6F1E2);req(angDiff(a,90+ConsolePartMesh.knobAngle(val))<3,"knob pointer at "+(90+ConsolePartMesh.knobAngle(val))+" for val "+val+" got "+a);}
  req(near(ConsolePartMesh.knobAngle(0),135,1e-6)&&near(ConsolePartMesh.knobAngle(1),-135,1e-6),"knob range -135..+135");
  for(float ang:new float[]{0f,90f,200f}){CompoundTag s=st(ConsolePartTypes.WHEEL);s.putFloat("Ang",ang);Cap c=mesh(ConsolePartTypes.WHEEL,2,2,s,2,true);
   double a=angleOf(c,1f,1f,q->(int)q[0]==ConsolePartSprite.BAKELITE.ordinal());req(angDiff(a,-ang)<3,"wheel handle follows Ang clockwise: "+ang+" got "+a);}
  for(float val:new float[]{0f,0.5f,1f}){CompoundTag s=st(ConsolePartTypes.METER);s.putFloat("Val",val);Cap c=mesh(ConsolePartTypes.METER,1,1,s,2,true);
   double[] b=new double[2];int k=0;float top=-1;for(float[] q:c.v)if(c.argb(q)==0xFFB0281E)top=Math.max(top,q[2]);
   double a=angleOf(c,0.5f,0.25f,q->c.argb(q)==0xFFB0281E&&q[2]>0.55f);req(angDiff(a,90+50-100*val)<6,"needle angle val "+val+" got "+a);}
  for(String id:new String[]{"toggle2","toggle3"}){ConsolePartType t=ConsolePartTypes.byId(id);
   for(int p:id.equals("toggle2")?new int[]{0,1}:new int[]{-1,0,1}){CompoundTag s=st(t);s.putByte("Pos",(byte)p);Cap c=mesh(t,1,1,s,2,true);
    float tipZ=-1;for(float[] q:c.v)tipZ=Math.max(tipZ,q[3]);double tipY=0;int tk=0;for(float[] q:c.v)if(q[3]>tipZ-0.03f){tipY+=q[2];tk++;}tipY/=tk;
    double expect=-Math.signum(ConsolePartMesh.toggleTilt(id,p));
    if(expect>0)req(tipY>0.5f+0.1f,id+" pos "+p+" lever tip up");else if(expect<0)req(tipY<0.5f-0.1f,id+" pos "+p+" lever tip down");else req(Math.abs(tipY-0.5f)<0.1f,id+" centre lever upright");}}
  {Cap up=mesh(ConsolePartTypes.BUTTON,1,1,st(ConsolePartTypes.BUTTON),2,true);CompoundTag s=st(ConsolePartTypes.BUTTON);s.putBoolean("Down",true);Cap dn=mesh(ConsolePartTypes.BUTTON,1,1,s,2,true);
   float zu=0,zd=0;for(float[] q:up.v)zu=Math.max(zu,q[3]);for(float[] q:dn.v)zd=Math.max(zd,q[3]);req(near(zu-zd,2*ConsolePartMesh.TEXEL,1e-4),"button travel 1 px (2 texels): "+(zu-zd));
   boolean pressedTex=false;for(float[] q:dn.v)if((int)q[0]==ConsolePartSprite.BUTTON_RED_PRESSED.ordinal())pressedTex=true;req(pressedTex,"pressed button cap uses pressed texture");}
  for(int col=0;col<3;col++)for(int on=0;on<2;on++)for(int pw=0;pw<2;pw++){CompoundTag s=st(ConsolePartTypes.LAMP);s.putBoolean("On",on==1);s.putByte("Color",(byte)col);Cap c=mesh(ConsolePartTypes.LAMP,1,1,s,2,pw==1);
   boolean glow=false;for(float[] q:c.v)if(q[10]>0)glow=true;req(glow==(on==1&&pw==1),"lamp colour "+col+" on="+on+" powered="+pw+" glows only when lit");}
  {CompoundTag s=st(ConsolePartTypes.DIGITS);s.putFloat("Val",88f);int g=0;for(float[] q:mesh(ConsolePartTypes.DIGITS,2,1,s,2,true).v)if(q[10]>0)g++;req(g==2*13*4,"digits 88 = 2 x 13 lit font pixels: "+g/4);
   int g0=0;for(float[] q:mesh(ConsolePartTypes.DIGITS,2,1,s,2,false).v)if(q[10]>0)g0++;req(g0==0,"unpowered digits dark");}
  {CompoundTag s=st(ConsolePartTypes.LAMP);Cap a=mesh(ConsolePartTypes.LAMP,1,1,s,2,true),b=mesh(ConsolePartTypes.LAMP,1,1,s,2,false);int ca=a.argb(a.v.get(0)),cb=b.argb(b.v.get(0));req(((cb>>16)&255)<((ca>>16)&255),"unpowered parts dimmed");}
  // ================= C2: A4 parts are geometry-animated too
  {Cap shut=mesh(ConsolePartTypes.GUARDED_BUTTON,1,1,st(ConsolePartTypes.GUARDED_BUTTON),2,true);CompoundTag o=st(ConsolePartTypes.GUARDED_BUTTON);o.putBoolean("Cover",true);Cap open=mesh(ConsolePartTypes.GUARDED_BUTTON,1,1,o,2,true);
   float zs=0,zo=0;for(float[] q:shut.v)if((int)q[0]==ConsolePartSprite.GUARD.ordinal())zs=Math.max(zs,q[3]);for(float[] q:open.v)if((int)q[0]==ConsolePartSprite.GUARD.ordinal())zo=Math.max(zo,q[3]);
   req(zs<=0.8f&&zo>zs+2*PX,"guard cover flips up when open: "+zs+" -> "+zo);
   req(near(ConsolePartMesh.guardAngle(true),-110,1e-6)&&ConsolePartMesh.guardAngle(false)==0f,"guard angle");}
  for(int nPos=2;nPos<=8;nPos++)for(int p=0;p<nPos;p++){CompoundTag s=st(ConsolePartTypes.SELECTOR);s.putByte("Count",(byte)nPos);s.putByte("Pos",(byte)p);
   Cap c=mesh(ConsolePartTypes.SELECTOR,1,1,s,1,true);double a=angleOf(c,0.5f,0.5f,q->c.argb(q)==0xFFF6F1E2&&q[3]>1.3f*PX);
   req(angDiff(a,90+(nPos-1)*15-30*p)<4,"selector "+p+"/"+nPos+" handle at "+(90+(nPos-1)*15-30*p)+" got "+a);}
  for(int p=0;p<2;p++){CompoundTag s=st(ConsolePartTypes.KEY_SWITCH);s.putByte("Pos",(byte)p);Cap c=mesh(ConsolePartTypes.KEY_SWITCH,1,1,s,2,true);
   float minX=9,maxX=-9,minY=9,maxY=-9;for(float[] q:c.v)if(c.argb(q)==0xFFC9A227&&q[3]>1.0f*PX){minX=Math.min(minX,q[1]);maxX=Math.max(maxX,q[1]);minY=Math.min(minY,q[2]);maxY=Math.max(maxY,q[2]);}
   req(p==0?(maxY-minY)>(maxX-minX):(maxX-minX)>(maxY-minY),"key bow vertical at 0, horizontal at 1");}
  for(float[] xy:new float[][]{{1,0},{-1,0},{0,1},{0,-1}}){CompoundTag s=st(ConsolePartTypes.JOYSTICK);s.putFloat("X",xy[0]);s.putFloat("Y",xy[1]);Cap c=mesh(ConsolePartTypes.JOYSTICK,2,2,s,2,true);
   double gx=0,gy=0;int k=0;float top=0;for(float[] q:c.v)top=Math.max(top,q[3]);for(float[] q:c.v)if(q[3]>top-0.3f*PX){gx+=q[1];gy+=q[2];k++;}gx/=k;gy/=k;
   req(Math.signum(gx-1.0)==Math.signum(xy[0])||Math.abs(xy[0])<1e-6,"stick leans with X "+xy[0]+": "+gx);req(Math.signum(gy-1.0)==Math.signum(xy[1])||Math.abs(xy[1])<1e-6,"stick leans with Y "+xy[1]+": "+gy);}
  {float y0=ConsolePartMesh.sliderY(0f,2),y1=ConsolePartMesh.sliderY(1f,2);req(y1>y0+1f&&y0>0.3f&&y1<2f,"slider travel");
   for(float v:new float[]{0f,0.5f,1f}){CompoundTag s=st(ConsolePartTypes.SLIDER);s.putFloat("Val",v);Cap c=mesh(ConsolePartTypes.SLIDER,1,2,s,2,true);double ky=0;int k=0;float top=0;for(float[] q:c.v)top=Math.max(top,q[3]);
    for(float[] q:c.v)if(q[3]>top-0.06f*PX){ky+=q[2];k++;}req(near(ky/k,ConsolePartMesh.sliderY(v,2),0.05),"slider knob at "+v);}}
  for(int bits=0;bits<16;bits++){CompoundTag s=st(ConsolePartTypes.LAMP_ROW);s.putByte("Bits",(byte)bits);Cap c=mesh(ConsolePartTypes.LAMP_ROW,2,1,s,2,true);int g=0;for(int i=0;i<c.v.size();i+=4)if(c.v.get(i)[10]>0)g++;
   req(g==Integer.bitCount(bits)*5,"lamp row bits "+bits+" -> "+Integer.bitCount(bits)+" lit lenses ("+g+" glowing quads)");}
  for(String id:new String[]{"lit_button","annunciator"}){ConsolePartType t=ConsolePartTypes.byId(id);for(int on=0;on<2;on++){CompoundTag s=st(t);s.putBoolean("On",on==1);Cap c=mesh(t,t.w,t.h,s,2,true);
   boolean glow=false;for(float[] q:c.v)if(q[10]>0)glow=true;req(glow==(on==1),id+" glows iff on");}}
  // ================= C3: no stretching — material sprites keep a constant texel density on every face
  {int checked=0;Set<String> rotated=Set.of("knob","wheel","toggle2","toggle3","selector","key_switch","joystick","meter","guarded_button");
   for(ConsolePartType t:ConsolePartTypes.all())for(int[] szz:t.sizes){if(rotated.contains(t.id))continue;Cap c=mesh(t,szz[0],szz[1],st(t),2,true);
   for(int i=0;i+3<c.v.size();i+=4){float[] q=c.v.get(i);
    float[] a0=c.v.get(i),b0=c.v.get(i+1),c0=c.v.get(i+2);
    for(float[][] e:new float[][][]{{a0,b0},{b0,c0}}){double geo=Math.sqrt(Math.pow(e[1][1]-e[0][1],2)+Math.pow(e[1][2]-e[0][2],2)+Math.pow(e[1][3]-e[0][3],2));
     double tex=Math.hypot(e[1][4]-e[0][4],e[1][5]-e[0][5]);if(geo<1e-4)continue;
     double dens=tex/geo;req(dens<=ConsoleMesh.TEXELS_PER_UNIT*1.001,t.id+": material density above 8 texel/unit ("+dens+")");
     boolean axisFace=Math.max(Math.abs(q[6]),Math.max(Math.abs(q[7]),Math.abs(q[8])))>0.999f; // octagon diagonals are projected, not checked
     boolean xEdge=axisFace&&Math.abs(e[1][2]-e[0][2])<1e-6&&Math.abs(e[1][3]-e[0][3])<1e-6; // edge along local x on a flat-in-z face
     if(xEdge&&geo*ConsoleMesh.TEXELS_PER_UNIT<=16-1e-3){req(Math.abs(dens-ConsoleMesh.TEXELS_PER_UNIT)<0.05,t.id+": x edge "+geo+" mapped at "+dens+" texel/unit (stretch)");checked++;}}}}
   req(checked>100,"density checked on "+checked+" edges");}
  // ================= S: 30-degree slant wedge (baked model) == the panel's hit / part plane
  for(Direction fd:new Direction[]{Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST}){
   ConsoleFaceFrame fr=ConsoleFaceFrame.of(ConsolePanelKind.SLANT,fd,fd);float[][] fs=ConsoleSlantGeometry.faces();int tn=ConsoleSlantGeometry.turns(fd);
   float[] slope=ConsoleSlantGeometry.rotate(fs[0],tn);
   for(int i=0;i<4;i++){double[] h=fr.localToFace(slope[i*3],slope[i*3+1],slope[i*3+2]);req(Math.abs(h[2])<1e-5&&h[0]>-1e-5&&h[0]<1+1e-5&&h[1]>-1e-5&&h[1]<1+1e-5,"slant "+fd+" slope corner "+i+" on the part plane "+Arrays.toString(h));}
   float[] n0=ConsoleSlantGeometry.normal(slope);req(near(n0[0],fr.nx,1e-5)&&near(n0[1],fr.ny,1e-5)&&near(n0[2],fr.nz,1e-5),"slant "+fd+" slope normal = frame normal");
   double[] mid={0,0,0};for(float[] f:fs){float[] p=ConsoleSlantGeometry.rotate(f,tn);for(int i=0;i<4;i++){mid[0]+=p[i*3]/24;mid[1]+=p[i*3+1]/24;mid[2]+=p[i*3+2]/24;}}
   for(float[] f:fs){float[] p=ConsoleSlantGeometry.rotate(f,tn);float[] n=ConsoleSlantGeometry.normal(p);double cx=(p[0]+p[3]+p[6]+p[9])/4-mid[0],cy=(p[1]+p[4]+p[7]+p[10])/4-mid[1],cz=(p[2]+p[5]+p[8]+p[11])/4-mid[2];
    req(cx*n[0]+cy*n[1]+cz*n[2]>0,"slant "+fd+" faces point outward");for(int i=0;i<12;i++)req(p[i]>=-1e-6&&p[i]<=1+1e-6,"inside block");}
   float[] west=fs[4];req(near(west[11],ConsoleSlantGeometry.K,1e-6)&&near(ConsolePanelKind.SLANT_DEG,30,1e-9),"side is a trapezoid, top depth 1 - tan30");}
  // ================= D: no solder points on the front (A3 r5: connectors sit on the back exit); geometry on the 1/32 grid
  for(ConsolePartType t:ConsolePartTypes.all())for(int[] sz:t.sizes){Cap c=mesh(t,sz[0],sz[1],st(t),2,true);
   for(float[] q:c.v)req((int)q[0]!=ConsolePartSprite.SOCKET.ordinal(),t.id+": no front socket");}
  {int onGrid=0,total=0;for(String id:new String[]{"button","lit_button","guarded_button","buzzer","label","annunciator","digits","lamp_row","slider","crt_b","crt_a"}){ConsolePartType t=ConsolePartTypes.byId(id);
    Cap c=mesh(t,t.w,t.h,st(t),2,true);for(float[] q:c.v){if(Math.abs(q[8])<0.99f||(int)q[0]==ConsolePartSprite.PAINT.ordinal())continue;total++;
     double ux=2*q[1]/ConsolePartMesh.TEXEL,uy=2*q[2]/ConsolePartMesh.TEXEL;boolean crtInset=t.isCrt(); // A3 r7：细节台阶到半 texel（1/64 方块）
     if(crtInset||(Math.abs(ux-Math.round(ux))<1e-3&&Math.abs(uy-Math.round(uy))<1e-3))onGrid++;}}
   req(total>0&&onGrid==total,"box-part faces (non-text) sit on the 1/64-block half-texel grid: "+onGrid+"/"+total);}
  req(ConsolePartMesh.CRT_SCREEN_Z>ConsolePartMesh.CRT_GLASS_Z&&ConsolePartMesh.CRT_SCREEN_Z<ConsolePartMesh.CRT_FRAME_Z,"CRT screen between glass and bezel top");
  // ================= E: routing
  loadTemplate();
  List<Panel> tps=new ArrayList<>(TP.values());
  Map<String,double[]> tRoutes=new LinkedHashMap<>();int ci=0;
  for(String[] cab:T_CABLES){boolean[] ca=new boolean[1],cb=new boolean[1];ConsolePartTypes.all();
   ConsoleCablePath.End a=tEnd(cab[0],ca),b=tEnd(cab[1],cb);double[] r=checkRoute("template "+cab[0]+"->"+cab[1],a,b,ci%ConsoleCablePath.LANES,tps);tRoutes.put(cab[0]+">"+cab[1],r);ci++;}
  req(tRoutes.size()==T_CABLES.length&&T_CABLES.length=='''+str(n_cables)+'''&&T_CABLES.length>=26,"template: all cables routed");
  // visible on the back: every cable with a wall-panel end has trunk >= 0.5 block outside all solid blocks and behind the wall row (z > 1)
  {int wallEnded=0;for(String[] cab:T_CABLES){boolean wallEnd=false;for(String ref:cab){if(ref.startsWith("core."))continue;Panel p=(Panel)TPART.get(ref.split("[.]",2)[0])[0];if(p.f.kind==ConsolePanelKind.WALL||p.f.kind==ConsolePanelKind.SLANT)wallEnd=true;}
   if(!wallEnd)continue;wallEnded++;double[] r=tRoutes.get(cab[0]+">"+cab[1]);double exposed=0;
   for(int i=1;i<r.length/3-2;i++){double len=Math.abs(r[i*3+3]-r[i*3])+Math.abs(r[i*3+4]-r[i*3+1])+Math.abs(r[i*3+5]-r[i*3+2]);
    double inside=0;for(int[] b:solids(tps))inside+=ConsoleCablePath.buried(new double[]{0,0,0,0,0,0,r[i*3],r[i*3+1],r[i*3+2],r[i*3+3],r[i*3+4],r[i*3+5],0,0,0,0,0,0},List.of(b));
    if(Math.min(r[i*3+2],r[i*3+5])>1.0)exposed+=len-inside;}
   req(exposed>=0.5,"template "+cab[0]+"->"+cab[1]+": back run visible behind the panels ("+exposed+")");}
   req(wallEnded=='''+str(n_upper)+'''&&wallEnded>=6,"template upper-row (wall/slant) cables: "+wallEnded);}
  // all-pairs on extra layouts
  String[][][] L={
   {{"w1","wall","1","0","0","north"},{"w2","wall","2","0","0","north"},{"w3","wall","3","0","0","north"},{"w4","wall","4","0","0","north"}},
   {{"w1","wall","-1","1","0","north"},{"w2","wall","-2","1","0","north"},{"w3","wall","-3","1","0","north"},{"e1","wall","-4","1","1","east"},{"e2","wall","-4","1","2","east"},{"d1","desk","-1","0","-1","south"}},
   {{"s1","slant","-1","0","-1","north"},{"s2","slant","-2","0","-1","north"},{"w1","wall","-1","1","0","north"},{"w2","wall","-2","1","0","north"}},
   {{"n1","wall","-1","0","0","north"},{"n2","wall","-2","0","0","north"},{"b1","wall","-1","0","1","south"},{"b2","wall","-2","0","1","south"}},
   {{"d1","desk","1","0","-1","north"},{"d2","desk","2","0","-1","north"},{"w1","wall","1","1","0","north"},{"w2","wall","2","1","0","north"},{"t1","wall","1","2","0","north"}}};
  String[] names={"wall row","L corner + desk","slant + wall","back-to-back","two-tier desk/wall"};
  int[][] cells={{0,0},{3,0},{1,2},{2,3}};int[] coreCodes={0,7,15,16+3,32+1,48+5};
  int[][] tFrames=FRAMES;FRAMES=new int[0][];
  for(int li=0;li<L.length;li++){List<Panel> ps=new ArrayList<>();for(String[] b:L[li])ps.add(panel(b[0],b[1],Integer.parseInt(b[2]),Integer.parseInt(b[3]),Integer.parseInt(b[4]),b[5]));
   List<ConsolePartPortSpec> dummy=null;List<ConsoleCablePath.End> ends=new ArrayList<>();
   for(Panel p:ps)for(int[] cc:cells){ConsolePart part=new ConsolePart(ConsoleHit.cell(cc[0],cc[1]),ConsolePartTypes.KNOB,1,1,st(ConsolePartTypes.KNOB),null);ends.add(partEnd(p,part,0));}
   for(int code:coreCodes)ends.add(coreEnd(code));
   int lane=0;for(int i=0;i<ends.size();i++)for(int j=i+1;j<ends.size();j++)checkRoute(names[li]+" "+i+"-"+j,ends.get(i),ends.get(j),(lane++)%ConsoleCablePath.LANES,ps);}
  FRAMES=tFrames;
  // lanes deterministic + in range
  ConsoleCable cab=new ConsoleCable(ConsoleCableEnd.part(BlockPos.ZERO,new BlockPos(-1,1,0),5,"val"),ConsoleCableEnd.core(0,2,"set.range"),ConsoleSignal.N);
  int l1=ConsoleCablePath.lane(cab);req(l1>=0&&l1<ConsoleCablePath.LANES&&l1==ConsoleCablePath.lane(new ConsoleCable(cab.out(),cab.in(),cab.type())),"lane deterministic, in range");
  // ================= F: hit tests (wiring mode: ghost on the front; back route)
  int hitF=0,hitB=0;
  for(String[] c:T_CABLES){boolean[] x=new boolean[1];ConsoleCablePath.End a=tEnd(c[0],x),b=tEnd(c[1],x);
   double[] ghost=ConsoleCablePath.points(a.port(),a.normal(),b.port(),b.normal(),false);
   int mid=(ghost.length/3)/2;double gx=ghost[mid*3],gy=ghost[mid*3+1],gz=ghost[mid*3+2];
   // eye 2 blocks in front (operator side, -z and up a bit) looking at the ghost midpoint
   double ex=gx,ey=gy+0.6,ez=gz-2.0,dx=gx-ex,dy=gy-ey,dz=gz-ez,dl=Math.sqrt(dx*dx+dy*dy+dz*dz);
   if(!Double.isNaN(ConsoleCablePath.rayHit(ghost,ex,ey,ez,dx/dl,dy/dl,dz/dl,6)))hitF++;
   double[] r=tRoutes.get(c[0]+">"+c[1]);int s=1;double best=-1;for(int i=1;i<r.length/3-2;i++){double L2=Math.abs(r[i*3+3]-r[i*3])+Math.abs(r[i*3+4]-r[i*3+1])+Math.abs(r[i*3+5]-r[i*3+2]);if(L2>best){best=L2;s=i;}}
   double mx=(r[s*3]+r[s*3+3])/2,my=(r[s*3+1]+r[s*3+4])/2,mz=(r[s*3+2]+r[s*3+5])/2;
   double bx=mx+0.3,by=my+1.5,bz=mz+2.5,ddx=mx-bx,ddy=my-by,ddz=mz-bz,bl=Math.sqrt(ddx*ddx+ddy*ddy+ddz*ddz);
   if(!Double.isNaN(ConsoleCablePath.rayHit(r,bx,by,bz,ddx/bl,ddy/bl,ddz/bl,6)))hitB++;
   // a ray that misses everything (aimed 1 block above) must not hit
   req(Double.isNaN(ConsoleCablePath.rayHit(ghost,ex,ey+3,ez,0,0,1,6)),"miss ray does not hit ghost");}
  req(hitF==T_CABLES.length,"wiring-mode ghost hit for every template cable: "+hitF);
  req(hitB==T_CABLES.length,"back route hit for every template cable: "+hitB);
  if(BUDGET){
  // ================= G: vertex budget (old placeholder vs A3) — template x4 = 128 parts / 192 cables
  List<ConsolePart> parts=new ArrayList<>();for(Object[] o:TPART.values())parts.add((ConsolePart)o[1]);
  long[] oldP=new long[3],newP=new long[3];
  for(int d=0;d<=2;d++){int k=0;for(int rep=0;k<128;rep++)for(ConsolePart p:parts){if(k>=128)break;oldP[d]+=oldPart(p,d);newP[d]+=mesh(p.type,p.w,p.h,p.state,d,true).v.size();k++;}}
  long oldC=0,newC=0,oldCfar=0,newCfar=0;int k2=0;
  for(int rep=0;k2<192;rep++)for(String[] c:T_CABLES){if(k2>=192)break;boolean[] x=new boolean[1];ConsoleCablePath.End a=tEnd(c[0],x),b=tEnd(c[1],x);ConsoleSignal t=tType(c[0]);
   double[] ghost=ConsoleCablePath.points(a.port(),a.normal(),b.port(),b.normal(),false);double[] r=tRoutes.get(c[0]+">"+c[1]);
   oldC+=oldCable(ghost,t,true);newC+=newCable(r,t,true,null);oldCfar+=oldCable(ghost,t,false);newCfar+=newCable(r,t,false,null);k2++;}
  System.out.println("BUDGET parts old/new d2 "+oldP[2]+"/"+newP[2]+" d1 "+oldP[1]+"/"+newP[1]+" d0 "+oldP[0]+"/"+newP[0]+"  cables near "+oldC+"/"+newC+" far "+oldCfar+"/"+newCfar);
  if(System.getenv("A3_TYPES")!=null)for(ConsolePartType t:ConsolePartTypes.all()){int[] sz=t.sizes[t.sizes.length-1];ConsolePart p=new ConsolePart(0,t,sz[0],sz[1],st(t),null);if(t.id.equals("label"))p.state.putString("Text","PWR");
   System.out.println("TYPE "+t.id+" old "+oldPart(p,2)+"/"+oldPart(p,1)+"/"+oldPart(p,0)+" new "+mesh(t,sz[0],sz[1],p.state,2,true).v.size()+"/"+mesh(t,sz[0],sz[1],p.state,1,true).v.size()+"/"+mesh(t,sz[0],sz[1],p.state,0,true).v.size()+" ports "+t.ports.size());}
  long oldNear=oldP[2]+oldC,newNear=newP[2]+newC;
  System.out.println("BUDGET total near old/new "+oldNear+"/"+newNear+" = "+String.format(java.util.Locale.ROOT,"%.2f",(double)newNear/oldNear)+"x; mid "+(oldP[1]+oldCfar)+"/"+(newP[1]+newCfar)+"; far parts "+oldP[0]+"/"+newP[0]);
  req(newNear<=oldNear*BUDGET_NEAR,"near-LOD vertices within budget: "+newNear+" > "+BUDGET_NEAR+" x "+oldNear);
  req(newP[1]+newCfar<=(oldP[1]+oldCfar)*BUDGET_NEAR,"mid-LOD vertices within budget");
  req(newP[0]<=oldP[0]*1.0,"far-LOD part vertices not above the old placeholder: "+newP[0]+" > "+oldP[0]);
  req(newNear<=200000,"absolute cap 200k vertices per console (worst case)");
  // mesh cache: hit replays identical vertices, state change rebuilds, LRU bounded
  ConsolePartMeshCache.clear();{CompoundTag s=st(ConsolePartTypes.KNOB);s.putFloat("Val",0.3f);Cap a=new Cap(),b=new Cap(),c=mesh(ConsolePartTypes.KNOB,1,1,s,2,true);
   ConsolePartMeshCache.draw(ConsolePartTypes.KNOB,1,1,s,2,true,a);ConsolePartMeshCache.draw(ConsolePartTypes.KNOB,1,1,s,2,true,b);
   req(ConsolePartMeshCache.misses()==1&&ConsolePartMeshCache.hits()==1,"cache: second draw is a hit");boolean same=a.v.size()==c.v.size()&&b.v.size()==c.v.size();
   for(int i=0;same&&i<c.v.size();i++)same=Arrays.equals(a.v.get(i),c.v.get(i))&&Arrays.equals(b.v.get(i),c.v.get(i));req(same,"cache replay == fresh build");
   s.putFloat("Val",0.6f);ConsolePartMeshCache.draw(ConsolePartTypes.KNOB,1,1,s,2,true,new Cap());req(ConsolePartMeshCache.misses()==2,"cache: state change rebuilds");
   for(int i=0;i<600;i++){s.putFloat("Val",i/600f);ConsolePartMeshCache.draw(ConsolePartTypes.KNOB,1,1,s,2,true,new Cap());}req(ConsolePartMeshCache.size()==ConsolePartMeshCache.MAX,"cache LRU bounded");}
  // CPU proxy (stub consumers; informational): old placeholder draw vs cached replay, template x4 parts, near LOD
  {ConsolePartMeshCache.clear();ConsoleMeshSink nul=(sp,x,y,z,u,vv,nx,ny,nz,c,g)->{};long t0=0,t1=0;for(int rep=0;rep<3;rep++){
   long a0=System.nanoTime();for(int f=0;f<300;f++){int k=0;while(k<128)for(ConsolePart p:parts){if(k++>=128)break;oldPart(p,2);}}long a1=System.nanoTime();
   for(int f=0;f<300;f++){int k=0;while(k<128)for(ConsolePart p:parts){if(k++>=128)break;ConsolePartMeshCache.draw(p,2,true,nul);}}long a2=System.nanoTime();t0=a1-a0;t1=a2-a1;}
   System.out.println("CPU-PROXY us/frame old "+t0/300/1000+" new(cached) "+t1/300/1000+" (stub PoseStack is free, so old is understated)");}
  } // BUDGET: only on the phase-1 template (the old placeholder never drew A4 parts)
'''+(dump_code(dump, tag) if dump else "")+r'''
  System.out.println("A3 OK "+n+" checks ("+routeChecks+" routes)");
 }
 /** near LOD may cost up to 1.4x the old placeholder's vertices (true 3D + UV; offset by the mesh cache, see the card); mid / far must not exceed it */
 static final double BUDGET_NEAR=1.4;
 static final boolean BUDGET='''+("true" if path is None else "false")+r''';
'''+(dump_helpers() if dump else "")+r'''
}
'''


def dump_code(path, tag=""):
    return r'''  dumpAll("''' + str(path).replace("\\", "/") + r'''",tRoutes,tps,"''' + tag + r'''");
'''


def dump_helpers():
    return r'''
 static java.io.PrintWriter W;static String scene;
 static final class Dump implements ConsoleMeshSink{double[] m=null;float alpha=1;public void vertex(int s,float x,float y,float z,float u,float v,float nx,float ny,float nz,int argb,boolean glow){
  double X=x,Y=y,Z=z,NX=nx,NY=ny,NZ=nz;if(m!=null){X=m[0]*x+m[1]*y+m[2]*z+m[3];Y=m[4]*x+m[5]*y+m[6]*z+m[7];Z=m[8]*x+m[9]*y+m[10]*z+m[11];NX=m[0]*nx+m[1]*ny+m[2]*nz;NY=m[4]*nx+m[5]*ny+m[6]*nz;NZ=m[8]*nx+m[9]*ny+m[10]*nz;double L=Math.sqrt(NX*NX+NY*NY+NZ*NZ);if(L>1e-9){NX/=L;NY/=L;NZ/=L;}}
  W.printf(java.util.Locale.ROOT,"v %s %d %.5f %.5f %.5f %.4f %.4f %.4f %.4f %.4f %d %d %.3f%n",scene,s,X,Y,Z,u,v,NX,NY,NZ,argb,glow?1:0,alpha);}}
 static void begin(String s){scene=s;W.println("scene "+s);}
 /** operating animation (art/radar_console/manual/op_anim.py): A3_ANIM_SCRIPT lines "variant <tag|-> <vid> <part> key=t:value ..."
  *  (t = f float / b byte / z bool / s string) -> one scene "<tag>pv_<vid>" per part state, from the template's own state. */
 static void animVariants(Dump d,String tag,Map<String,CompoundTag> pristine)throws Exception{String sp=System.getenv("A3_ANIM_SCRIPT");if(sp==null)return;
  for(String line:java.nio.file.Files.readAllLines(java.nio.file.Path.of(sp))){String[] t=line.trim().split(" ");if(t.length<4||!t[0].equals("variant")||!t[1].equals(tag.isEmpty()?"-":tag))continue;
   Object[] o=TPART.get(t[3]);if(o==null)throw new IllegalArgumentException("anim: no part "+t[3]);ConsolePart base=(ConsolePart)o[1];CompoundTag st=pristine.get(t[3]).copy();
   for(int i=4;i<t.length;i++){String[] kv=t[i].split("=",2);String ty=kv[1].substring(0,1),v=kv[1].substring(2);
    switch(ty){case "f"->st.putFloat(kv[0],Float.parseFloat(v));case "b"->st.putByte(kv[0],(byte)Integer.parseInt(v));case "z"->st.putBoolean(kv[0],v.equals("1"));default->st.putString(kv[0],v.replace('_',' '));}}
   begin(tag+"pv_"+t[2]);partOn(d,(Panel)o[0],new ConsolePart(base.cell,base.type,base.w,base.h,st,base.label),2);}}
 static ConsoleCablePath.End altEnd(String ref,Map<String,Panel> alt){if(ref.startsWith("core."))return coreEnd(ConsoleCorePorts.byId(ref.substring(5)).code());
  String[] a=ref.split("[.]",2);Object[] pp=TPART.get(a[0]);ConsolePart part=(ConsolePart)pp[1];return partEnd(alt.get(((Panel)pp[0]).id),part,ConsolePartPorts.slotIndex(part,a[1]));}
 /** part placed on a panel face (block coords) */
 static void partOn(Dump d,Panel p,ConsolePart part,int detail){ConsoleFaceFrame f=p.f;float c=0.25f,cu=(float)(f.upLen/4);
  double ox=f.ox+p.bx+f.rx*part.cx()*c+f.ux*part.cy()*cu+f.nx*0.002,oy=f.oy+p.by+f.ry*part.cx()*c+f.uy*part.cy()*cu+f.ny*0.002,oz=f.oz+p.bz+f.rz*part.cx()*c+f.uz*part.cy()*cu+f.nz*0.002;
  d.m=new double[]{f.rx*c,f.ux*cu,f.nx*c,ox,f.ry*c,f.uy*cu,f.ny*c,oy,f.rz*c,f.uz*cu,f.nz*c,oz};
  if(scene!=null&&scene.endsWith("front")&&part.label!=null){double lx=part.w*0.5,ly=part.h*0.5,lz=0.35;double[] m=d.m; // manual: part centre for numbered callouts
   W.printf(java.util.Locale.ROOT,"anchor %s %s %.4f %.4f %.4f%n",scene,part.label,m[0]*lx+m[1]*ly+m[2]*lz+m[3],m[4]*lx+m[5]*ly+m[6]*lz+m[7],m[8]*lx+m[9]*ly+m[10]*lz+m[11]);}
  ConsolePartMesh.build(part,detail,true,new ConsoleMesh(d));screen(d,part.type,part.w,part.h,"fcscope".equals(part.label)?1:"fcrng".equals(part.label)?2:0);d.m=null;}
 /** preview only: where ConsoleCrtRenderer pastes the amber picture (sprite 1000+kind) */
 static void screen(Dump d,ConsolePartType t,int w,int h){screen(d,t,w,h,0);}
 static void screen(Dump d,ConsolePartType t,int w,int h,int fc){if(!t.isCrt())return;int k=fc==1?1004:fc==2?1005:t.id.equals("crt_ppi")?1000:t.id.equals("crt_a")?1001:t.id.equals("crt_e")?1003:1002;
  float i=ConsolePartMesh.SCREEN_INSET,z=ConsolePartMesh.CRT_SCREEN_Z;
  d.vertex(k,i,i,z,0,16,0,0,1,-1,true);d.vertex(k,w-i,i,z,16,16,0,0,1,-1,true);d.vertex(k,w-i,h-i,z,16,0,0,0,1,-1,true);d.vertex(k,i,h-i,z,0,0,0,0,1,-1,true);}
 static void blocks(List<Panel> ps,int[][] frames,boolean core){for(Panel p:ps)W.printf(java.util.Locale.ROOT,"block %s %s %d %d %d %s %s%n",scene,p.f.kind,p.bx,p.by,p.bz,p.f.facing,p.f.orientation);
  for(int[] f:frames)W.printf("block %s FRAME %d %d %d NORTH NORTH%n",scene,f[0],f[1],f[2]);if(core)W.printf("block %s CORE 0 0 0 NORTH NORTH%n",scene);}
 static void dumpAll(String path,Map<String,double[]> routes,List<Panel> tps,String tag)throws Exception{W=new java.io.PrintWriter(path,"UTF-8");Dump d=new Dump();
  int[][] frames=FRAMES;
  Map<String,CompoundTag> pristine=new HashMap<>();for(Map.Entry<String,Object[]> e:TPART.entrySet())pristine.put(e.getKey(),((ConsolePart)e.getValue()[1]).state.copy());
  animVariants(d,tag,pristine);
  for(String sc:new String[]{"front","back","wiring"}){begin(tag+sc);blocks(tps,frames,true);
   for(Object[] o:TPART.values()){ConsolePart part=(ConsolePart)o[1];if(part.type.id.equals("lamp")){part.state.putBoolean("On",part.label.hashCode()%2==0);}
    if(part.type.id.equals("knob"))part.state.putFloat("Val",0.35f);if(part.type.id.equals("wheel"))part.state.putFloat("Ang",40f);if(part.type.id.equals("digits"))part.state.putFloat("Val",125f);
    if(part.type.id.equals("meter"))part.state.putFloat("Val",0.6f);if(part.type.id.equals("iff_panel"))part.state.putBoolean("Friend",true);if(part.type.id.equals("ant_panel")){part.state.putString("Name","BRAVO");part.state.putString("Bound","BRAVO");part.state.putBoolean("Remote",true);part.state.putByte("Count",(byte)3);part.state.putByte("Pos",(byte)2);}partOn(d,(Panel)o[0],part,2);}
   int i=0;for(String[] c:T_CABLES){boolean[] x=new boolean[1];ConsoleCablePath.End a=tEnd(c[0],x),b=tEnd(c[1],x);ConsoleSignal t=tType(c[0]);double[] r=routes.get(c[0]+">"+c[1]);
    ConsoleMesh mm=new ConsoleMesh(d);ConsoleCableMesh.route(mm,r,t,t.body,true);ConsoleCableMesh.backPlug(mm,r,true,t);ConsoleCableMesh.backPlug(mm,r,false,t);
    if(sc.endsWith("wiring")){d.alpha=0.45f;ConsoleCableMesh.ghost(new ConsoleMesh(d),ConsoleCablePath.points(a.port(),a.normal(),b.port(),b.normal(),false),t,t.ring!=0?t.ring:t.body);d.alpha=1;}i++;}}
  if(!tag.isEmpty()){W.close();return;}
  // close-ups: each part type, states
  String[][] shots={{"knob","Val","0"},{"knob","Val","0.5"},{"knob","Val","1"},{"toggle2","Pos","0"},{"toggle2","Pos","1"},{"toggle3","Pos","-1"},{"toggle3","Pos","0"},{"toggle3","Pos","1"},
   {"button","Down","0"},{"button","Down","1"},{"lamp","On","0"},{"lamp","On","1"},{"wheel","Ang","0"},{"wheel","Ang","60"},{"meter","Val","0.1"},{"meter","Val","0.9"},
   {"digits","Val","88.8"},{"terminal","Type","3"},{"label","Text","RANGE"},{"crt_ppi","Bright","1"},{"crt_a","Bright","1"},{"crt_b","Bright","1"},
   {"guarded_button","Cover","0"},{"guarded_button","Cover","1"},{"lit_button","On","0"},{"lit_button","On","1"},{"selector","Pos","0"},{"selector","Pos","2"},
   {"key_switch","Pos","0"},{"key_switch","Pos","1"},{"annunciator","On","0"},{"annunciator","On","1"},{"buzzer","On","1"},{"joystick","X","0.8"},
   {"slider","Val","0.7"},{"lamp_row","Bits","11"},{"crt_e","Bright","1"},
   {"iff_panel","Code","1234"},{"ant_panel","Name","OWN1"},{"ant_panel","Name","BRAVO"}};
  for(String[] s:shots){ConsolePartType t=ConsolePartTypes.byId(s[0]);begin("part_"+s[0]+"_"+s[1]+"_"+s[2]);CompoundTag st=st(t);
   if(s[1].equals("Val")||s[1].equals("Ang")||s[1].equals("X")||s[1].equals("Y"))st.putFloat(s[1],Float.parseFloat(s[2]));else if(s[1].equals("Text"))st.putString("Text",s[2]);
   else if(s[1].equals("Pos")||s[1].equals("Type")||s[1].equals("Bits"))st.putByte(s[1],(byte)Integer.parseInt(s[2]));else if(s[1].equals("Down")||s[1].equals("On")||s[1].equals("Cover"))st.putBoolean(s[1],s[2].equals("1"));
   if(t.id.equals("annunciator"))st.putString("Text","LOCK ON");if(t.id.equals("joystick"))st.putFloat("Y",0.5f);if(t.id.equals("selector"))st.putByte("Count",(byte)5);
   if(t.id.equals("digits"))st.putByte("Fmt",(byte)1);
   if(t.id.equals("iff_panel")){st.putFloat("Code",1234f);st.putBoolean("Unknown",true);}
   if(t.id.equals("ant_panel")){st.putString("Name",s[2]);st.putByte("Count",(byte)3);boolean rem=s[2].equals("BRAVO");st.putByte("Pos",(byte)(rem?2:0));st.putString("Bound",s[2]);st.putBoolean("Remote",rem);if(rem)st.putByte("Btn",(byte)1);}int w=t.id.equals("crt_ppi")?3:t.w,h=t.id.equals("crt_ppi")?3:t.h;
   W.printf("size %s %d %d%n",scene,w,h);ConsolePartMesh.build(t,w,h,st,2,true,new ConsoleMesh(d));screen(d,t,w,h);}
  for(ConsolePartType t:ConsolePartTypes.all())for(int[] sz:t.sizes){begin("item_"+t.id+"_"+sz[0]);W.printf("size %s %d %d%n",scene,sz[0],sz[1]);
   ConsoleMesh mm=new ConsoleMesh(d);float tt=ConsoleMesh.PX;mm.box(-0.08f,-0.08f,-tt,sz[0]+0.08f,sz[1]+0.08f,0f,ConsolePartSprite.PAINT,ConsoleMesh.FULL,ConsoleMesh.FULL,0xFF5F6B61,false,true);
   ConsolePartMesh.build(t,sz[0],sz[1],st(t),2,true,mm);}
  W.close();}
'''


MUTATIONS = {
    "knob angle sign": ("client/console/ConsolePartMesh.java", "return 135f - 270f * clamp01(val);", "return 135f + 270f * clamp01(val);"),
    "button no travel": ("client/console/ConsolePartMesh.java", "return (down ? 2f : 4f) / 8f;", "return 4f / 8f;"),
    "lamp glows when off": ("client/console/ConsolePartMesh.java", "boolean lit = s.getBoolean(\"On\") && powered;\n                ConsolePartSprite lens", "boolean lit = powered;\n                ConsolePartSprite lens"),
    "flat decal (no thickness)": ("client/console/ConsoleMesh.java", "        // −Y（下沿，朝观众下方）", "        if (true) return;\n        // −Y（下沿，朝观众下方）"),
    "off the texel grid": ("client/console/ConsolePartMesh.java", "bx(m, cx - 3, cy - 3, 0, cx + 3, cy + 3, 1, ConsolePartSprite.RUBBER, WHITE, false, false);", "bx(m, cx - 2.7, cy - 2.7, 0, cx + 2.7, cy + 2.7, 1, ConsolePartSprite.RUBBER, WHITE, false, false);"),
    "LOD flat": ("client/console/ConsolePartMesh.java", "return detail >= 1 ? 8 : 4;", "return 8;"),
    "route ignores front check": ("console/ConsoleCablePath.java", "double score = blocked(pts, fronts) * 1000.0 + buried(pts, solids);", "double score = buried(pts, solids);"),
    "exit through the front": ("console/ConsoleCablePath.java", "        double[] s = {p[0] - n[0] * in, p[1] - n[1] * in, p[2] - n[2] * in};", "        double[] s = {p[0] + n[0] * in, p[1] + n[1] * in, p[2] + n[2] * in};"),
    "slab depth zero": ("console/ConsoleCablePath.java", "{ax * f[9] + ay * f[10] + az * f[11], dx * f[9] + dy * f[10] + dz * f[11], 1e-3, FRONT_DEPTH}", "{ax * f[9] + ay * f[10] + az * f[11], dx * f[9] + dy * f[10] + dz * f[11], 1e-3, 1e-3}"),
    "wheel no rotation": ("client/console/ConsolePartMesh.java", "        return -ang;", "        return 0f;"),
    "routes tunnel through frames": ("console/ConsoleCablePath.java", "double score = blocked(pts, fronts) * 1000.0 + buried(pts, solids);", "double score = blocked(pts, fronts) * 1000.0;"),
    "decal UV stretched again": ("client/console/ConsoleMesh.java", "            float[] uv = worldUv(sp.material, nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz);", "            float[] uv = sp.material ? worldUv(true, nx, ny, nz, ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz) : new float[]{au, av, bu, bv, cu, cv, du, dv};"),
    "fat cable tubes": ("client/console/ConsoleCableMesh.java", "        int sides = near ? 4 : 1;", "        int sides = 4;"),
}


def tree(rev=None, mutations=None, dump=None, path=None, tag=""):
    t = fx.real_tree(rev)
    mutations = mutations or {}
    for k, v in STUBS.items():
        t.add(k, v)
    for rel in A3_REAL + ["console/ConsoleCablePath.java", "console/ConsolePortGeometry.java"]:
        t.real(rel, rev, mutations.get(rel))
    old = fx.source("client/console/ConsolePartModels.java", OLD_REV_A3)
    old = old.replace("public final class ConsolePartModels", "public final class OldPartModels").replace("private ConsolePartModels()", "private OldPartModels()")
    t.files[fx.PKG + "client/console/OldPartModels.java"] = old
    t.files["A3Checks.java"] = harness(dump, path, tag)
    return t


def assets_checks():
    bad = []
    n = 0
    for p in sorted((ASSETS / "models/item").glob("console_part_*.json")):
        d = json.loads(p.read_text(encoding="utf-8"))
        n += 1
        if d.get("parent") != "builtin/entity":
            bad.append(f"{p.name}: parent {d.get('parent')} (want builtin/entity, not item/generated)")
        if "gui" not in d.get("display", {}):
            bad.append(f"{p.name}: no gui display transform")
    if n != 26:
        bad.append(f"{n} part item models (want 26 = 14 + A4 10 + FC-3 iff_panel + FC-4 ant_panel)")
    item = (fx.JAVA / fx.PKG / "console/ConsolePartItem.java").read_text(encoding="utf-8")
    if "initializeClient" not in item or "ConsolePartItemExtension" not in item:
        bad.append("ConsolePartItem not wired to the BEWLR")
    ext = (fx.JAVA / fx.PKG / "client/console/ConsolePartItemRenderer.java").read_text(encoding="utf-8")
    if "ConsolePartMesh.build" not in ext:
        bad.append("item renderer does not reuse ConsolePartMesh")
    sprites = (fx.JAVA / fx.PKG / "client/console/ConsolePartSprite.java").read_text(encoding="utf-8")
    import re
    for path in re.findall(r'\("(part_[a-z_]+)"', sprites):
        if not (ASSETS / "textures/block/console" / (path + ".png")).is_file():
            bad.append(f"missing texture {path}.png")
        n += 1
    for model, want in (("console_core", "core_front"), ("console_panel_desk", "desk_face"), ("console_frame", "frame"),
                        ("console_panel_wall", "panel_face")):
        txt = (ASSETS / "models/block" / (model + ".json")).read_text(encoding="utf-8")
        if f"radaraddon:block/console/{want}" not in txt:
            bad.append(f"{model} does not use A+ {want}")
        n += 1
    crt_gate = (fx.JAVA / fx.PKG / "client/console/ConsoleCrtGate.java").read_text(encoding="utf-8")
    if "SCREEN_INSET = 0.2f" not in crt_gate:
        bad.append("ConsolePartMesh.SCREEN_INSET != ConsoleCrtGate.SCREEN_INSET")
    crt = (fx.JAVA / fx.PKG / "client/console/ConsoleCrtRenderer.java").read_text(encoding="utf-8")
    if "ConsolePartMesh.CRT_SCREEN_Z" not in crt:
        bad.append("CRT renderer screen depth not tied to the 3D bezel")
    cables = (fx.JAVA / fx.PKG / "console/ConsoleCables.java").read_text(encoding="utf-8")
    if "ghostPoints" not in cables or "ConsoleCableGeometry.points(sl, core, c, fronts, solids)" not in cables:
        bad.append("server cut does not test both back route and wiring ghost")
    rend = (fx.JAVA / fx.PKG / "client/console/ConsoleCableRenderer.java").read_text(encoding="utf-8")
    if "wiringMode()" not in rend or "entityTranslucent" not in rend:
        bad.append("ghost not gated on wiring mode / not translucent")
    for f in ("ConsolePanelRenderer.java", "ConsoleCableRenderer.java", "ConsolePartItemRenderer.java"):
        if "Tesselator" in (fx.JAVA / fx.PKG / "client/console" / f).read_text(encoding="utf-8"):
            bad.append(f"{f} uses the global Tesselator")
    n += 6
    return n, bad


def preview(outdir):
    out = Path(outdir).resolve()
    out.mkdir(parents=True, exist_ok=True)
    dump = out / "_mesh.txt"
    t = tree(dump=dump)
    ok, log = fx.compile_run(t, "A3Checks", timeout=300)
    print(log.strip().splitlines()[-1] if log.strip() else "")
    if not ok:
        print(log)
        sys.exit(1)
    dump_fc = out / "_mesh_fc.txt"
    ok, log = fx.compile_run(tree(dump=dump_fc, path=FC_TEMPLATE, tag="fc_"), "A3Checks", timeout=300)
    if not ok:
        print(log)
        sys.exit(1)
    with open(dump, "a", encoding="utf-8") as f:
        f.write(dump_fc.read_text(encoding="utf-8"))
    dump_fc.unlink(missing_ok=True)
    r = subprocess.run([sys.executable, str(ROOT / "art/radar_console/a3/render_a3.py"), str(dump), str(out)])
    if not os.environ.get("A3_KEEP_MESH"):  # the manual builder (art/radar_console/manual) re-renders from the dump
        dump.unlink(missing_ok=True)
    sys.exit(r.returncode)


def main():
    if "--old" in sys.argv:
        ok = fx.source("client/console/ConsolePartMesh.java", OLD_REV_A3) is not None
        print(("UNEXPECTED-PASS" if ok else "EXPECTED-FAIL") + " ConsolePartMesh absent on " + OLD_REV_A3)
        sys.exit(1 if not ok else 0)
    if "--preview" in sys.argv:
        preview(sys.argv[sys.argv.index("--preview") + 1])
    if "--mutate" in sys.argv:
        killed = 0
        for label, (rel, old, new) in MUTATIONS.items():
            ok, out = fx.compile_run(tree(mutations={rel: (old, new)}), "A3Checks", timeout=300)
            tail = [x for x in out.strip().splitlines() if x.strip()][-1:] if out.strip() else []
            print(f"  mutation {label}: {'KILLED' if not ok else 'SURVIVED'} {' '.join(tail)[:170]}")
            killed += 0 if ok else 1
        print(f"MUTATION-KILLED {killed}/{len(MUTATIONS)}")
        sys.exit(0 if killed == len(MUTATIONS) else 3)
    na, bad = assets_checks()
    for b in bad:
        print("ASSET FAIL", b)
    ok, out = fx.compile_run(tree(), "A3Checks", timeout=300)
    print(out.strip())
    ok2, out2 = fx.compile_run(tree(path=FC_TEMPLATE), "A3Checks", timeout=300)
    print("fire_control template: " + (out2.strip().splitlines()[-1] if out2.strip() else ""))
    ok = ok and ok2
    print(f"assets: {na} checks, {len(bad)} failures")
    sys.exit(0 if ok and not bad else 1)


if __name__ == "__main__":
    main()
