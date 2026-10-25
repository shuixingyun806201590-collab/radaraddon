"""Run the real camera readiness/clip code with loaded-chunk and exact-ray boundary doubles."""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
STUBS = {
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
public Vec3 add(double x,double y,double z){return new Vec3(this.x+x,this.y+y,this.z+z);}}''',
    'net/minecraft/client/multiplayer/ClientLevel.java': '''package net.minecraft.client.multiplayer;
import java.util.function.BiPredicate;
public class ClientLevel {public boolean live=true;public final Source source=new Source();public Source getChunkSource(){return source;}
public static class Source {public int reads;public BiPredicate<Integer,Integer> loaded=(x,z)->true;
public Object getChunkNow(int x,int z){reads++;return loaded.test(x,z)?this:null;}}}''',
    'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.client.multiplayer.ClientLevel;public class VsPhysics {public static boolean isLiveLevel(ClientLevel l){return l.live;}}''',
    'com/yourname/radaraddon/vs2/WorldShipRayClip.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.phys.Vec3;
public class WorldShipRayClip {public static int calls;public static Vec3 forced;public static boolean absent;
public static Hit clipWorld(ClientLevel level,Vec3 from,Vec3 to){calls++;return absent?null:new Hit(forced==null,forced==null?to:forced);}
public record Hit(boolean miss,Vec3 location){}}'''
}
HARNESS = r'''
import com.yourname.radaraddon.client.observer.ObserverTerrain;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.world.phys.Vec3;
import java.util.*;
public class ObserverTerrainChecks {
 static int checks;static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
 static Vec3 v(double x,double y,double z){return new Vec3(x,y,z);}
 static String key(int x,int z){return x+","+z;}
 static Set<String> seen(Vec3 a,Vec3 b){Set<String>s=new HashSet<>();check(ObserverTerrain.ready(a,b,(x,z)->{s.add(key(x,z));return true;}),"valid segment ready");return s;}
 static boolean intersects(Vec3 a,Vec3 b,int x,int z){
  double lo=0,hi=1;double[] p={a.x,a.z},d={b.x-a.x,b.z-a.z},mn={x*16.0,z*16.0};
  for(int i=0;i<2;i++){if(d[i]==0){if(p[i]<mn[i]||p[i]>mn[i]+16)return false;}else{
   double q=(mn[i]-p[i])/d[i],r=(mn[i]+16-p[i])/d[i];lo=Math.max(lo,Math.min(q,r));hi=Math.min(hi,Math.max(q,r));if(lo>hi+1e-12)return false;}}
  return true;
 }
 static Set<String> oracle(Vec3 a,Vec3 b){Set<String>s=new HashSet<>();
  for(int x=(int)Math.floor(Math.min(a.x,b.x)/16)-1;x<=(int)Math.floor(Math.max(a.x,b.x)/16);x++)
   for(int z=(int)Math.floor(Math.min(a.z,b.z)/16)-1;z<=(int)Math.floor(Math.max(a.z,b.z)/16);z++)if(intersects(a,b,x,z))s.add(key(x,z));return s;}
 static boolean near(double a,double b){return Math.abs(a-b)<1e-7;}
 public static void main(String[]args){
  Vec3 a=v(1,64,1),b=v(1025,64,31.9);
  Set<String>s=seen(a,b);check(s.contains("31,0"),"long shallow ray includes narrow intermediate column");
  check(!ObserverTerrain.ready(a,b,(x,z)->!(x==31&&z==0)),"missing intermediate column fails closed");
  a=v(1,64,1);b=v(31,64,31);s=seen(a,b);check(s.equals(Set.of("0,0","1,0","0,1","1,1")),"diagonal corner checks both side columns");
  check(!ObserverTerrain.ready(a,b,(x,z)->!(x==1&&z==0)),"missing first corner side rejected");
  check(!ObserverTerrain.ready(a,b,(x,z)->!(x==0&&z==1)),"missing second corner side rejected");
  check(seen(b,a).equals(s),"reverse diagonal same supercover");
  a=v(16,64,1);b=v(16,64,31);check(seen(a,b).equals(s),"line along chunk boundary checks both sides");
  a=v(16,64,16);b=v(16,66,16);check(seen(a,b).equals(s),"vertical corner checks all four columns");
  check(!ObserverTerrain.ready(a,b,(x,z)->!(x==0&&z==0)),"vertical missing corner rejected");
  a=v(16,64,16);b=v(17,64,17);check(seen(a,b).equals(s),"start corner conservatively includes touched neighbours");
  a=v(15,64,15);b=v(16,64,16);check(seen(a,b).equals(s),"end corner conservatively includes touched neighbours");
  a=v(-31,64,-31);b=v(-1,64,-1);check(seen(a,b).equals(Set.of("-2,-2","-2,-1","-1,-2","-1,-1")),"negative floor and diagonal");
  a=v(28_000_001,64,-28_000_001);b=v(28_000_095,90,-27_999_937);check(seen(a,b).equals(oracle(a,b)),"VS-sized coordinates match closed-cell oracle");
  Random random=new Random(20261025);
  for(int n=0;n<200;n++){
   a=v(random.nextInt(257)-128,random.nextInt(128),random.nextInt(257)-128);
   b=v(random.nextInt(257)-128,random.nextInt(128),random.nextInt(257)-128);
   check(seen(a,b).equals(oracle(a,b)),"analytic segment/closed-column oracle "+n);
  }
  a=v(1,64,1);b=v(2049,64,1);s=seen(a,b);check(s.size()==129,"maximum axis distance covers every column");
  check(!ObserverTerrain.ready(a,v(2049.01,64,1),(x,z)->{throw new AssertionError("overlength cannot query");}),"length cap before reads");
  for(int n=0;n<64;n++){
   double angle=n*Math.PI/32;double dx=2047*Math.cos(angle)/Math.sqrt(2),dy=2047/Math.sqrt(2),dz=2047*Math.sin(angle)/Math.sqrt(2);
   b=v(a.x+dx,a.y+dy,a.z+dz);s=seen(a,b);
   long sections=4+Math.abs((long)Math.floor(b.x/16)-(long)Math.floor(a.x/16))+Math.abs((long)Math.floor(b.y/16)-(long)Math.floor(a.y/16))+Math.abs((long)Math.floor(b.z/16)-(long)Math.floor(a.z/16));
   check(sections<=ObserverTerrain.MAX_SECTION_STEPS&&sections<1024,"delegated section DDA fits its guard");
   check(s.size()<=ObserverTerrain.MAX_COLUMN_QUERIES,"column calls bounded");
  }
  check(ObserverTerrain.MAX_SECTION_STEPS<1024,"strictly below generic DDA guard");
  for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,30_000_001}){
   check(!ObserverTerrain.ready(v(bad,0,0),v(1,1,1),(x,z)->{throw new AssertionError("bad point queried");}),"invalid coordinate before query");
   check(!ObserverTerrain.ready(v(0,0,0),v(1,bad,1),(x,z)->true),"invalid destination rejected");
  }
  check(!ObserverTerrain.ready(null,v(1,1,1),(x,z)->true),"null origin");
  check(!ObserverTerrain.ready(v(0,0,0),v(0,0,0),(x,z)->true),"zero ray cannot prove point unoccupied");
  check(ObserverTerrain.ready(v(-0.0,0,1),v(0.0,5,1),(x,z)->true),"signed zero does not produce DDA NaN");
  ClientLevel level=new ClientLevel();a=v(1,64,1);b=v(40,64,1);WorldShipRayClip.calls=0;
  level.source.loaded=(x,z)->x!=1;check(ObserverTerrain.clip(level,a,b)==null&&WorldShipRayClip.calls==0,"unknown prevents generic miss-as-air delegation");
  level.source.loaded=(x,z)->true;check(ObserverTerrain.clip(level,a,b)==b&&WorldShipRayClip.calls==1,"fully loaded ray delegates once and keeps miss endpoint");
  WorldShipRayClip.forced=v(10,64,1);Vec3 clipped=ObserverTerrain.clip(level,a,b);check(clipped!=null&&near(clipped.x,9.65)&&near(clipped.y,64),"hit margin follows incoming ray");
  a=v(0,0,0);b=v(6,8,0);WorldShipRayClip.forced=v(3,4,0);clipped=ObserverTerrain.clip(level,a,b);check(clipped!=null&&near(clipped.x,2.79)&&near(clipped.y,3.72),"diagonal hit backs up 0.35 world units");
  for(Vec3 invalid:new Vec3[]{v(.06,.08,0),v(7,9,0),v(3,4,1),v(Double.NaN,0,0)}){WorldShipRayClip.forced=invalid;check(ObserverTerrain.clip(level,a,b)==null,"unusable hit cannot move camera through/behind obstruction");}
  WorldShipRayClip.forced=null;WorldShipRayClip.absent=true;check(ObserverTerrain.clip(level,a,b)==null,"null query result unavailable");WorldShipRayClip.absent=false;
  level.live=false;int calls=WorldShipRayClip.calls,reads=level.source.reads;check(ObserverTerrain.clip(level,a,b)==null&&calls==WorldShipRayClip.calls&&reads==level.source.reads,"fake level checked before chunk access");
  System.out.println("PASS "+checks+" observer terrain assertions; production readiness/clip, exact-ray boundary double; no live VS/game claim");
 }
}
'''


def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='observer-terrain-') as folder:
        work = Path(folder)
        sources = []
        for name, source in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding='utf-8')
            sources.append(str(path))
        harness = work / 'ObserverTerrainChecks.java'
        harness.write_text(HARNESS, encoding='utf-8')
        production = ROOT / 'src/main/java/com/yourname/radaraddon/client/observer/ObserverTerrain.java'
        subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(work / 'out'), str(production), *sources, str(harness)], check=True)
        subprocess.run([java, '-cp', str(work / 'out'), 'ObserverTerrainChecks'], check=True)


if __name__ == '__main__':
    main()
