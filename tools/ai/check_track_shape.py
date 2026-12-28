"""Compare cached renderer geometry to the pre-cache implementation using real pure Java classes."""
from pathlib import Path
from test_track_sim import PURE
import tempfile, subprocess
root=Path(__file__).resolve().parents[2]
wheel=Path('src/main/java/com/yourname/radaraddon/vehicle/wheel')
ref=subprocess.check_output(['git','show','a0abc28b6fcd:'+(wheel/'TrackChain.java').as_posix()],cwd=root).decode('utf8')
src="""package com.yourname.radaraddon.vehicle.wheel;
import java.util.Arrays;
class ShapeCheck {
 // Renderer order: step once, place B, then use A only for interpolation.
 static void checkEndpoints() throws ReflectiveOperationException {
  var recent=TrackChain.class.getDeclaredField("recent");
  var previous=TrackChain.class.getDeclaredField("previous");
  recent.setAccessible(true); previous.setAccessible(true);
  WheelKind kind=WheelKind.TRACK_HEAVY;
  int n=10,count=TrackLoop.linkCount(kind,n,0,0,0,0);
  double[] y=new double[count],z=y.clone(),r=y.clone();
  double[] us=new double[n];boolean[] f=new boolean[n];
  TrackChain chain=new TrackChain();
  TrackLoop last=TrackLoop.of(kind,us,0,0,0,0);
  Object anchor=null;
  for(int t=0;t<16;t++){
   double[] next=us.clone();next[3]+=.001;
   TrackLoop cur=TrackLoop.of(kind,next,0,0,0,0);
   double dist=t*.01;
   chain.step(t*.05,dist,.2,0);
   cur.links(dist,count,y,z,r);
   chain.apply(cur,kind,next,0,0,0,0,0,0,f,0,dist,count,y,z,r);
   if(t>0 && previous.get(chain)!=anchor) throw new AssertionError("overwrote previous B");
   anchor=recent.get(chain);
   last.links(dist,count,y,z,r);
   chain.apply(last,kind,us,0,0,0,0,0,0,f,0,dist,count,y,z,r);
   if(anchor==null || recent.get(chain)!=anchor) throw new AssertionError("A evicted current B");
   last=cur;us=next;
  }
 }
 public static void main(String[] args) throws ReflectiveOperationException {
  checkEndpoints();
  int checks=0;
  for(WheelKind kind:WheelKind.values()) if(kind.isTrack()) for(int n=2;n<=14;n+=2){
   double[] us=new double[n];boolean[] f=new boolean[n];
   TrackLoop a=TrackLoop.of(kind,us,0,0,0,0);
   TrackLoop b=TrackLoop.of(kind,us,1,0,0,0);
   TrackChain current=new TrackChain();ReferenceChain old=new ReferenceChain();
   for(int j=0;j<500;j++){
    var loop=j%2==0?a:b;
    double dist=Math.sin(j*.05)*4;
    int count=TrackLoop.linkCount(kind,n,0,0,0,0)+(j/60)%2;
    double[] y=new double[count],z=y.clone(),r=y.clone();
    loop.links(dist,count,y,z,r);
    double[] y2=y.clone(),z2=z.clone(),r2=r.clone();
    if(j%37==0)f[j%n]=!f[j%n];
    if(j%41==0)us[j%n]=(j%7)*.1;
    int drop=j/90;
    current.step(j*.01,dist,.7,.2);old.step(j*.01,dist,.7,.2);
    int p=current.apply(loop,kind,us,0,0,0,0,0,0,f,drop,dist,count,y,z,r);
    int q=old.apply(loop,kind,us,0,0,0,0,0,0,f,drop,dist,count,y2,z2,r2);
    if(p!=q||!Arrays.equals(y,y2)||!Arrays.equals(z,z2)||!Arrays.equals(r,r2))throw new AssertionError(kind+" "+j);
    checks++;
   }
  }
  System.out.println("Bit-identical chain samples "+checks);
 }
}
"""
with tempfile.TemporaryDirectory() as t:
 p=Path(t)
 (p/'ReferenceChain.java').write_text(ref.replace('TrackChain','ReferenceChain'),encoding='utf8')
 (p/'ShapeCheck.java').write_text(src,encoding='utf8')
 subprocess.run(['javac','-encoding','UTF-8','-d',t,*[str(root/wheel/(n+'.java')) for n in PURE],str(p/'ReferenceChain.java'),str(p/'ShapeCheck.java')],check=True)
 subprocess.run(['java','-cp',t,'com.yourname.radaraddon.vehicle.wheel.ShapeCheck'],check=True)
