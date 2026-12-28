"""Production trail history/math/mesh checks with minimal rendering fixtures; no Minecraft boot.
Also exports actual old/new mesh vertices for an explicitly offline art comparison.
"""
from pathlib import Path
import os, subprocess, json
ROOT=Path(__file__).resolve().parents[2]; OUT=ROOT/'build/far-trail-test'
FILES={
'net/minecraft/world/phys/Vec3.java':r"""package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z;public static final Vec3 ZERO=new Vec3(0,0,0);
public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
public Vec3 add(Vec3 v){return add(v.x,v.y,v.z);}public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);}
public Vec3 subtract(Vec3 v){return add(-v.x,-v.y,-v.z);}public Vec3 scale(double s){return new Vec3(x*s,y*s,z*s);}
public double dot(Vec3 v){return x*v.x+y*v.y+z*v.z;}public Vec3 cross(Vec3 v){return new Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x);}
public double lengthSqr(){return dot(this);}public double length(){return Math.sqrt(lengthSqr());}
public Vec3 normalize(){double l=length();return l<1e-9?ZERO:scale(1/l);}public Vec3 lerp(Vec3 v,double u){return add(v.subtract(this).scale(u));}
public double distanceToSqr(Vec3 v){return subtract(v).lengthSqr();}public double distanceTo(Vec3 v){return Math.sqrt(distanceToSqr(v));}}
""",
'org/joml/Matrix4f.java':'package org.joml; public class Matrix4f {}',
'com/mojang/blaze3d/vertex/BufferBuilder.java':r"""package com.mojang.blaze3d.vertex;
import java.util.*;import org.joml.Matrix4f;
public class BufferBuilder {public final List<float[]> vertices=new ArrayList<>();float[] v;
public BufferBuilder vertex(Matrix4f m,float x,float y,float z){v=new float[]{x,y,z,1,1,1,1,-1,-1};return this;}
public BufferBuilder color(float r,float g,float b,float a){v[3]=r;v[4]=g;v[5]=b;v[6]=a;return this;}
public BufferBuilder uv(float u,float w){v[7]=u;v[8]=w;return this;}public void endVertex(){vertices.add(v);}}
""",
'Probe.java':r"""import com.yourname.radaraddon.client.*;import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.BufferBuilder;import org.joml.Matrix4f;import java.util.*;import java.nio.file.*;
public class Probe {
static int count;static void ok(boolean v,String why){count++;if(!v)throw new AssertionError(why);}
static boolean near(double a,double b){return Math.abs(a-b)<1e-6;}static Vec3 R=new Vec3(1,0,0),U=new Vec3(0,1,0);static Matrix4f M=new Matrix4f();
static boolean same(float[] a,float[] b){for(int i=0;i<3;i++)if(!near(a[i],b[i]))return false;return true;}
public static void main(String[] args)throws Exception{
 ok(near(MissileTrailStyle.fade(20),1),"one second hot core");ok(near(MissileTrailStyle.fade(70),.5),"smooth fade midpoint");ok(MissileTrailStyle.fade(120)==0,"fade end");
 // user 10-25: trail drawn out to 5000 m (was 2000)
 for(double d:new double[]{0,50,500,1000,1850,1950,1999,2500,3500,4500,4840,4999}){
  ok(MissileTrailStyle.range(d)>0,"visible inside radius "+d);
  if(d<=2000)ok(MissileTrailStyle.width(1400,d)<4.5,"width cap "+d);
  else ok(MissileTrailStyle.width(1400,d)/d>=.0015&&MissileTrailStyle.width(1400,d)<10,"far trail stays over a pixel wide, bounded "+d);
  for(double age:new double[]{0,4,20,70,100,120})ok(MissileTrailStyle.ribbonAlpha(age,d)>=0&&MissileTrailStyle.ribbonAlpha(age,d)<.7,"bounded alpha");
 }
 ok(MissileTrailStyle.range(5000)==0&&MissileTrailStyle.range(5100)==0,"outside range");
 for(double d=0;d<=2000;d+=50)for(double age:new double[]{0,80,500,1400}){double g=Math.sqrt(age)*.15;
  ok(near(MissileTrailStyle.width(age,d),(.18+2.15*(1-Math.exp(-g/2.15)))*Math.min(1.9,1+d/1500)),"width unchanged inside 2000 m "+d);}
 ok(MissileTrailStyle.billows(40,2,4900)>0&&MissileTrailStyle.billows(40,2,5000)==0,"billow detail out to the radius");
 ok(MissileTrailStyle.billows(100000,2,100)<=8,"long segment cap");ok(MissileTrailStyle.billows(Double.NaN,2,100)==0,"bad geometry no detail");
 for(int setting=0;setting<3;setting++){int budget=MissileTrailStyle.detailBudget(setting),used=0;for(int i=0;i<2048;i++){int n=Math.min(budget,MissileTrailStyle.billows(40,2,100));budget-=n;used+=n;}ok(used==MissileTrailStyle.detailBudget(setting),"global budget");}
 ok(MissileTrailStyle.detailBudget(2)<MissileTrailStyle.detailBudget(1)&&MissileTrailStyle.detailBudget(1)<MissileTrailStyle.detailBudget(0),"particle tiers");
 Vec3 a=new Vec3(-15,0,100),b=new Vec3(0,12,100),c=new Vec3(17,14,100);
 Vec3 na=MissileTrailCurve.side(a,a,b,R,null),nb=MissileTrailCurve.side(a,b,c,R,na),nc=MissileTrailCurve.side(b,c,c,R,nb);
 ok(near(na.length(),1)&&near(nb.length(),1)&&near(nc.length(),1),"unit sides");
 Vec3 endOn=MissileTrailCurve.side(new Vec3(0,0,20),new Vec3(0,0,30),new Vec3(0,0,40),R,null);
 ok(near(endOn.dot(R),1),"end-on fallback");
 ok(MissileTrailStyle.axisVisibility(30,1)<MissileTrailStyle.axisVisibility(30,0),"end-on density reduced");
 var s1=new MissileTrailSegment(a,b,na,nb,30,60,1.2,1.5,10000,17);
 var s2=new MissileTrailSegment(b,c,nb,nc,60,90,1.5,1.8,10000,41);
 var v1=new BufferBuilder();var v2=new BufferBuilder();MissileTrailMesh.smoke(v1,M,s1);MissileTrailMesh.smoke(v2,M,s2);
 ok(v1.vertices.size()==30,"ribbon vertex count");
 var indexed=new BufferBuilder();var light=new BufferBuilder();
 MissileTrailMesh.smoke(indexed,M,s1,false,true);
 MissileTrailMesh.smoke(light,M,s1,true,true);
 ok(indexed.vertices.size()==20 && light.vertices.size()==8,"indexed and pressure vertex counts");
 int[] indices={0,1,2,2,3,0};
 for(int lane=0;lane<5;lane++)for(int j=0;j<6;j++){
  var idx=indexed.vertices.get(lane*4+indices[j]);
  var orig=v1.vertices.get(lane*6+new int[]{0,1,2,4,5,3}[j]);
  ok(java.util.Arrays.equals(idx,orig),"indexed attributes");
 }
 ok(!MissileTrailStyle.thin(0,4000000,1000)&&!MissileTrailStyle.thin(2,4000000,5)
  &&!MissileTrailStyle.thin(2,10000,50)&&MissileTrailStyle.thin(2,1000000,50),"near and fresh smoke kept");
 var sprite=new BufferBuilder();
 MissileTrailMesh.texture(sprite,M,s1,8,true,0,1,0,1);
 ok(sprite.vertices.size()==32,"indexed sprites");
 var old1=new BufferBuilder();var old2=new BufferBuilder();LegacyTrailMesh.smoke(old1,M,s1,R,U,true);LegacyTrailMesh.smoke(old2,M,s2,R,U,true);
 ok(!same(old1.vertices.get(2),old2.vertices.get(1)),"old independent normals reproduce join gap");
 ok(old1.vertices.size()>v1.vertices.size()+8*6,"textured detail uses fewer vertices than old billows");
 for(int lane=0;lane<5;lane++)ok(same(v1.vertices.get(lane*6+2),v2.vertices.get(lane*6+1))&&same(v1.vertices.get(lane*6+5),v2.vertices.get(lane*6)),"shared join lane "+lane);
 var billow=new BufferBuilder();MissileTrailMesh.texture(billow,M,s1,8,false,0,1,0,1);ok(billow.vertices.size()==48,"billow vertex bound");
 // Contiguous joins, including a turn between segments with different tessellation budgets.
 var sparse=new BufferBuilder();MissileTrailMesh.texture(sparse,M,s2,3,false,0,1,0,1);
 for(int i=1;i<8;i++){
  int j=i*6;
  ok(same(billow.vertices.get(j-1),billow.vertices.get(j))&&same(billow.vertices.get(j-2),billow.vertices.get(j+1)),"no gap inside a subdivision");
  ok(near(billow.vertices.get(j-1)[7],billow.vertices.get(j)[7]),"mirrored UVs agree");
 }
 ok(same(billow.vertices.get(47),sparse.vertices.get(0))&&same(billow.vertices.get(46),sparse.vertices.get(1)),"curved strip shares both sides across LOD");
 ok(MissileTrailStyle.billows(30,1,127)>MissileTrailStyle.billows(30,1,1400),"distance increases step");
 var hot=new BufferBuilder();MissileTrailMesh.texture(hot,M,new MissileTrailSegment(a,b,na,nb,0,110,.2,1.5,10000,17),4,false,0,1,0,1);
 var jet=hot.vertices.get(0);var cold=hot.vertices.get(23);
 ok(jet[3]>jet[5]&&cold[5]>cold[3]&&jet[6]>cold[6]&&cold[6]>0,"warm jet to translucent cool grey");
 // far-plane pull: a 4 km segment drawn with a 1000-block cap keeps every vertex on its own view ray, inside the cap
 var far=new MissileTrailSegment(a.scale(40),b.scale(40),na,nb,30,60,8,9,b.scale(40).lengthSqr(),23);
 var raw=new BufferBuilder();MissileTrailMesh.smoke(raw,M,far);MissileTrailMesh.texture(raw,M,far,4,false,0,1,0,1);
 MissileTrailMesh.farCap(1000);var pulled=new BufferBuilder();MissileTrailMesh.smoke(pulled,M,far);MissileTrailMesh.texture(pulled,M,far,4,false,0,1,0,1);
 MissileTrailMesh.farCap(Double.POSITIVE_INFINITY);var again=new BufferBuilder();MissileTrailMesh.smoke(again,M,far);MissileTrailMesh.texture(again,M,far,4,false,0,1,0,1);
 ok(raw.vertices.size()==pulled.vertices.size()&&raw.vertices.size()==again.vertices.size(),"pull keeps the vertex count");
 for(int i=0;i<raw.vertices.size();i++){
  float[] r=raw.vertices.get(i),q=pulled.vertices.get(i);double lr=Math.sqrt(r[0]*r[0]+r[1]*r[1]+r[2]*r[2]),lq=Math.sqrt(q[0]*q[0]+q[1]*q[1]+q[2]*q[2]);
  if(lq>1000.01)throw new AssertionError("vertex past the cap "+lq);
  for(int k=0;k<3;k++)if(Math.abs(r[k]/lr-q[k]/lq)>1e-5)throw new AssertionError("vertex left its view ray");
  for(int k=3;k<9;k++)if(r[k]!=q[k])throw new AssertionError("pull changed colour/uv");
  if(!same(r,again.vertices.get(i)))throw new AssertionError("cap off: vertices unchanged");
 }
 ok(true,"far-plane pull: on its view ray, inside the cap, colour and uv kept; off again = unchanged");
 for(var v:billow.vertices){for(float f:v)if(!Float.isFinite(f))throw new AssertionError("nonfinite vertex");if(v[6]<0||v[6]>1||v[7]<0||v[7]>1||v[8]<0||v[8]>1)throw new AssertionError("bad UV/alpha");}ok(true,"finite textured geometry");
 var t=new MissileFarTrailTrack(UUID.fromString("00000000-0000-0000-0000-000000000013"));
 t.push(0,0,0,true,0,0);t.push(10,0,0,true,2,2);ok(t.joined[t.prev(0)],"continuous emission");
 Vec3 drawn=new Vec3(19,1,0);t.noteHead(7,drawn);
 ok(t.modelHead(7,2.5)==drawn && t.modelHead(8,2.5)==null,"nozzle belongs to the current rendered frame");
 ok(t.modelHead(7,8)==null && near(t.last().x,10),"stale model cannot extend deposited smoke");
 t.noteHead(8,new Vec3(2000,0,0));ok(t.modelHead(8,3)==null,"teleported model cannot drag smoke across the world");
 t.push(99,0,0,true,1,3);ok(near(t.last().x,10),"stale packet ignored");
 t.push(20,0,0,false,4,4);ok(t.count==2&&!t.powered&&!t.expired(50),"burnout preserves smoke");
 t.push(30,0,0,true,6,6);ok(!t.joined[t.prev(0)],"restart never bridges");
 t.push(1000,0,0,true,8,8);ok(!t.joined[t.prev(0)],"teleport never bridges");
 t.push(1001,0,0,true,30,30);ok(!t.joined[t.prev(0)],"packet gap never bridges");
 // Every five 2-tick samples, a stalled renderer gets a larger world-time correction.
 var slow=new MissileFarTrailTrack(UUID.randomUUID());long clock=0;
 for(int i=0;i<21;i++){
  clock+=i>0&&i%5==0?22:2;
  slow.push(i*36,Math.sin(i*.3)*5,0,true,clock,clock);
  ok(i==0||slow.joined[slow.prev(0)],"low FPS clock correction does not cut out an entire span");
 }
 slow.push(19*36,0,0,true,clock+22,clock+22);
 ok(!slow.joined[slow.prev(0)],"clock correction cannot join a reversal");
 var stale=new MissileFarTrailTrack(UUID.randomUUID());
 stale.push(0,0,0,true,0,0);stale.push(12,0,0,true,2,2);stale.push(24,0,0,true,90,90);
 ok(!stale.joined[stale.prev(0)],"stale run remains disconnected");
 var jump=new MissileFarTrailTrack(UUID.randomUUID());
 jump.push(0,0,0,true,0,0);jump.push(12,0,0,true,2,2);jump.push(92,0,0,true,24,24);
 ok(!jump.joined[jump.prev(0)],"large position jump cannot bridge a clock correction");
 var longTrail=new MissileFarTrailTrack(UUID.randomUUID());for(int tick=0;tick<=2000;tick+=2){longTrail.push(tick,0,0,true,tick,tick);if(tick%20==0)longTrail.compact(tick);}
 ok(longTrail.count<=MissileFarTrailTrack.CAP,"history capacity");ok(2000-longTrail.time[longTrail.prev(longTrail.count-1)]>=120,"visible wake survives wrapping");
 ok(!longTrail.expired(2120)&&longTrail.expired(2125),"expiry follows last smoke");
 var gap=new MissileFarTrailTrack(UUID.randomUUID());for(int tick=0;tick<=2000;tick+=2){gap.push(tick,0,0,tick%100<50,tick,tick);if(tick%20==0)gap.compact(tick);}
 boolean intact=true;for(int age=0;age<gap.count-1;age++){int i=gap.prev(age),j=gap.prev(age+1);if(gap.joined[i]&&((long)gap.time[i]/100!=(long)gap.time[j]/100))intact=false;}ok(intact,"compression preserves all restart breaks");
 Files.createDirectories(Path.of(args[0]));
 for(int distance:new int[]{150,750,1750}){
  List<MissileTrailSegment> segs=new ArrayList<>();Vec3[] points=new Vec3[121],sides=new Vec3[121];double[] widths=new double[121];
  for(int i=0;i<points.length;i++){double x=(i-60)/60.0;points[i]=new Vec3(x*distance*.65,(.18*Math.sin(x*2.5)+x*.08)*distance,distance);widths[i]=MissileTrailStyle.width(i,points[i].length())*MissileTrailStyle.turbulence(1000-i*6,19);}
  for(int i=0;i<points.length;i++)sides[i]=MissileTrailCurve.side(points[Math.max(0,i-1)],points[i],points[Math.min(120,i+1)],R,i==0?null:sides[i-1]);
  for(int i=0;i<120;i++)segs.add(new MissileTrailSegment(points[i],points[i+1],sides[i],sides[i+1],i,i+1,widths[i],widths[i+1],points[i].lerp(points[i+1],.5).lengthSqr(),19+(1000-i*6)*31));
  segs.sort(Comparator.comparingDouble(MissileTrailSegment::distanceSquared).reversed());
  var old=new BufferBuilder();var fresh=new BufferBuilder();
  for(var s:segs){LegacyTrailMesh.smoke(old,M,s,R,U,true);MissileTrailMesh.smoke(fresh,M,s);}
  for(var s:segs)MissileTrailMesh.texture(fresh,M,s,MissileTrailStyle.billows(s.a().distanceTo(s.b()),(s.widthA()+s.widthB())*.5,Math.sqrt(s.distanceSquared())),false,0,1,0,1);
  write(Path.of(args[0],"old-"+distance+".json"),old);write(Path.of(args[0],"new-"+distance+".json"),fresh);
 }
 System.out.println("PASS "+count+" production math/history/mesh assertions; Minecraft NOT_RUN");
}
static void write(Path p,BufferBuilder b)throws Exception{var s=new StringBuilder("[");for(int i=0;i<b.vertices.size();i++){if(i>0)s.append(',');s.append(Arrays.toString(b.vertices.get(i)));}Files.writeString(p,s.append(']').toString());}
}
"""
}
OUT.mkdir(parents=True,exist_ok=True)
for name,source in FILES.items():
 p=OUT/'src'/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source,encoding='utf8')
base='src/main/java/com/yourname/radaraddon/client/'
legacy=subprocess.check_output(['git','show','c5a4f2b9:'+base+'MissileTrailMesh.java'],cwd=ROOT,text=True)
p=OUT/'src/com/yourname/radaraddon/client/LegacyTrailMesh.java';p.parent.mkdir(parents=True,exist_ok=True);p.write_text(legacy.replace('MissileTrailMesh','LegacyTrailMesh'),encoding='utf8')
sources=list((OUT/'src').rglob('*.java'))+[ROOT/base/(n+'.java') for n in ['MissileFarTrailTrack','MissileTrailStyle','MissileTrailCurve','MissileTrailSegment','MissileTrailMesh']]
jdk=Path(os.environ['JAVA_HOME'])/'bin'
exe='.exe' if (jdk/'javac.exe').exists() else ''
subprocess.run([str(jdk/('javac'+exe)),'-encoding','UTF-8','-d',str(OUT/'classes'),*map(str,sources)],check=True)
result=subprocess.check_output([str(jdk/('java'+exe)),'-cp',str(OUT/'classes'),'Probe',str(OUT/'meshes')],text=True)
print(result,end='');(OUT/'result.txt').write_text(result,encoding='utf8')
