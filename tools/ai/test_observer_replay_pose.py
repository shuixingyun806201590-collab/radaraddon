"""Production pose/cache math with real JOML; tiny render-type identity doubles at the MC boundary."""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

ROOT=Path(__file__).resolve().parents[2]
BASE=ROOT/'src/main/java/com/yourname/radaraddon/client/observer'
HARNESS=r'''
package com.yourname.radaraddon.client.observer;
import com.yourname.radaraddon.client.observer.replay.*;
import org.joml.Vector3f;
import java.util.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
public class ReplayPoseChecks {
 static int n;
 static void check(boolean ok,String reason){n++;if(!ok)throw new AssertionError(reason);}
 static void near(double a,double b,double tolerance,String reason){check(Double.isFinite(a)&&Math.abs(a-b)<=tolerance,reason+" "+a+" != "+b);}
 static ReplayVec3 v(double x,double y,double z){return new ReplayVec3(x,y,z);}
 public static void main(String[] args){
  ReplayPose a=new ReplayPose(4,v(28000000.125,40,-28000000.125),v(1,0,0),v(0,1,0),v(0,0,1));
  ReplayPose b=new ReplayPose(4,v(28000000.375,60,-28000000.375),v(-1,0,0),v(0,1,0),v(0,0,-1));
  ReplayScreenPose middle=ReplayScreenPose.interpolate(a,b,.5f);
  near(middle.position().x,28000000.25,1e-8,"world double precision");
  near(middle.position().z,-28000000.25,1e-8,"negative world double precision");
  near(middle.position().y,50,1e-8,"position midpoint");
  Vector3f x=middle.axes().getColumn(0,new Vector3f()),y=middle.axes().getColumn(1,new Vector3f()),z=middle.axes().getColumn(2,new Vector3f());
  near(x.length(),1,1e-5,"180 turn does not collapse X");near(y.length(),1,1e-5,"180 turn does not collapse Y");near(z.length(),1,1e-5,"180 turn does not collapse Z");
  near(Math.abs(z.x),1,1e-5,"half turn passes through side");near(z.z,0,1e-5,"half turn Z");
  near(x.dot(y),0,1e-5,"orthogonal xy");near(x.dot(z),0,1e-5,"orthogonal xz");near(y.dot(z),0,1e-5,"orthogonal yz");
  near(middle.axes().determinant(),1,1e-5,"right-handed interpolation");
  ReplayPose sa=new ReplayPose(4,v(0,0,0),v(2,0,0),v(0,3,0),v(0,0,4));
  ReplayPose sb=new ReplayPose(4,v(0,0,0),v(-4,0,0),v(0,5,0),v(0,0,-6));
  var scaled=ReplayScreenPose.interpolate(sa,sb,.5f);
  near(scaled.axes().getColumn(0,new Vector3f()).length(),3,1e-5,"nonuniform X scale");
  near(scaled.axes().getColumn(1,new Vector3f()).length(),4,1e-5,"nonuniform Y scale");
  near(scaled.axes().getColumn(2,new Vector3f()).length(),5,1e-5,"nonuniform Z scale");
  var missing=ReplayScreenPose.interpolate(a,null,.9f);
  near(missing.position().x,a.position().x(),0,"missing next pose holds observed position");
  near(missing.axes().m00(),1,1e-5,"missing next pose holds rotation");
  check(a.axisX().equals(v(1,0,0))&&b.axisZ().equals(v(0,0,-1)),"input records unchanged");
  ReplayPose parallel=new ReplayPose(4,v(0,0,0),v(0,1,0),v(0,1,0),v(0,0,0));
  var repaired=ReplayScreenPose.interpolate(parallel,parallel,.5f);
  check(repaired.axes().isFinite(),"parallel basis repairs to finite matrix");
  for(int i=0;i<=100;i++){
   var p=ReplayScreenPose.interpolate(a,b,i/100f);
   check(p.axes().isFinite(),"finite interpolation sweep");
   near(p.axes().determinant(),1,1e-5,"no handedness/scale collapse");
  }
  Map<Long,Integer> cached=new LinkedHashMap<>(16,.75f,true);
  for(long id=1;id<=12;id++)cached.put(id,10);
  Set<Long> wanted=new LinkedHashSet<>();wanted.add(13L);for(long id=1;id<12;id++)wanted.add(id);
  int builds=0;
  for(int frame=0;frame<100;frame++) {
   ReplayMeshesRetention.retain(cached,wanted,Integer::longValue,ignored->{});
   for(long id:wanted)if(!cached.containsKey(id)){cached.put(id,10);builds++;}
   for(long id=1;id<=13;id++)cached.get(id); // draw and fallback inspections formerly pinned the unwanted hull
   check(cached.size()==12&&cached.containsKey(13L)&&!cached.containsKey(12L),"13th selection has stable residency");
  }
  check(builds==1,"no repeated rebakes over 100 frames after selecting ship 13");
  wanted.remove(13L);wanted.add(12L);
  near(ReplayMeshesRetention.retain(cached,wanted,Integer::longValue,ignored->{}),10,0,"departed focus releases its memory");
  check(!cached.containsKey(13L),"old focus cannot pin the GPU cache");
  check(ReplayMeshesRenderTypes.standalone(Sheets.translucentItemSheet())==Sheets.translucentCullBlockSheet(),"Fabulous glass uses GUI-compatible block sheet");
  RenderType ordinary=new RenderType();check(ReplayMeshesRenderTypes.standalone(ordinary)==ordinary,"ordinary render layer unchanged");
  System.out.println("PASS: "+n+" replay pose/cache/layer checks (production Java, real JOML, render-type boundary doubles).");
 }
}
'''

def main():
    java_home=Path(os.environ.get('JAVA_HOME','C:/Program Files/BellSoft/LibericaJDK-17'))
    javac=str(java_home/'bin/javac.exe') if (java_home/'bin/javac.exe').is_file() else shutil.which('javac')
    java=str(java_home/'bin/java.exe') if (java_home/'bin/java.exe').is_file() else shutil.which('java')
    cache=Path(os.environ.get('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'caches/modules-2/files-2.1/org.joml/joml'
    jars=sorted(cache.glob('1.10.5/*/joml-*.jar'))
    if not jars: raise RuntimeError('Project JOML 1.10.5 not present in Gradle cache')
    with tempfile.TemporaryDirectory(prefix='replay-pose-') as temporary:
        p=Path(temporary);harness=p/'ReplayPoseChecks.java';harness.write_text(HARNESS,encoding='utf-8')
        sources=[BASE/'ReplayScreenPose.java',BASE/'ReplayMeshesRetention.java',BASE/'ReplayMeshesRenderTypes.java',BASE/'replay/ReplayPose.java',BASE/'replay/ReplayVec3.java']
        stub=p/'net/minecraft/client/renderer';stub.mkdir(parents=True)
        (stub/'RenderType.java').write_text('package net.minecraft.client.renderer; public class RenderType {}',encoding='utf-8')
        (stub/'Sheets.java').write_text('package net.minecraft.client.renderer; public class Sheets {private static final RenderType ITEM=new RenderType(),BLOCK=new RenderType();public static RenderType translucentItemSheet(){return ITEM;}public static RenderType translucentCullBlockSheet(){return BLOCK;}}',encoding='utf-8')
        sources.extend([stub/'RenderType.java',stub/'Sheets.java'])
        subprocess.run([javac,'--release','17','-encoding','UTF-8','-cp',str(jars[0]),'-d',temporary,*map(str,sources),str(harness)],check=True)
        subprocess.run([java,'-cp',temporary+os.pathsep+str(jars[0]),'com.yourname.radaraddon.client.observer.ReplayPoseChecks'],check=True)

if __name__=='__main__':main()
