"""Production replay sky geometry/render seam, real JOML and GPU boundary doubles.

No Minecraft window or graphics driver is exercised: GL/VS/shader-pack = NOT_RUN.
Use --mutations to prove regression assertions reject the targeted broken variants.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "src/main/java/com/yourname/radaraddon/client/observer"
STUBS = {
    "com/mojang/blaze3d/systems/RenderSystem.java": r'''
package com.mojang.blaze3d.systems;
public class RenderSystem {
 public static boolean depth=true,write=true,cull=true,blend=false;
 public static void disableDepthTest(){depth=false;}public static void enableDepthTest(){depth=true;}
 public static void depthMask(boolean value){write=value;}public static void disableCull(){cull=false;}
 public static void enableBlend(){blend=true;}public static void defaultBlendFunc(){}
}''',
    "net/minecraft/client/renderer/GameRenderer.java": r'''
package net.minecraft.client.renderer;
public class GameRenderer {public static Object getPositionColorShader(){return null;}}
''',
    "com/mojang/blaze3d/vertex/VertexFormat.java": r'''
package com.mojang.blaze3d.vertex;public class VertexFormat{public enum Mode{TRIANGLES}}
''',
    "com/mojang/blaze3d/vertex/DefaultVertexFormat.java": r'''
package com.mojang.blaze3d.vertex;public class DefaultVertexFormat{public static final Object POSITION_COLOR=null;}
''',
    "com/mojang/blaze3d/vertex/BufferBuilder.java": r'''
package com.mojang.blaze3d.vertex;
public class BufferBuilder {
 public static int allocations,live;private boolean building;private int count;
 public BufferBuilder(int size){allocations++;}
 public void begin(VertexFormat.Mode mode,Object format){if(building)throw new AssertionError("nested begin");building=true;count=0;}
 public boolean building(){return building;}
 public BufferBuilder vertex(double x,double y,double z){return this;}
 public BufferBuilder color(float r,float g,float b,float a){return this;}
 public void endVertex(){count++;}
 public RenderedBuffer end(){if(!building)throw new AssertionError("end without begin");building=false;return new RenderedBuffer(count);}
 public static class RenderedBuffer {
  public final int count;private boolean released;
  public RenderedBuffer(int count){this.count=count;live++;}
  public void release(){if(released)throw new AssertionError("double staging release");released=true;live--;}
 }
}''',
    "com/mojang/blaze3d/vertex/VertexBuffer.java": r'''
package com.mojang.blaze3d.vertex;
import org.joml.Matrix4f;import com.mojang.blaze3d.systems.RenderSystem;
public class VertexBuffer {
 public enum Usage{STATIC}
 public static int live,uploads,draws,count;public static boolean bound,failUpload,failBind,failDraw;
 public static Matrix4f view,projection;private boolean closed;
 public VertexBuffer(Usage usage){live++;}
 public void bind(){if(failBind){failBind=false;throw new IllegalStateException("injected bind failure");}bound=true;}
 public static void unbind(){bound=false;}
 // Forge 1.20.1 upload owns and releases the RenderedBuffer even on upload failure.
 public void upload(BufferBuilder.RenderedBuffer data){try{uploads++;count=data.count;if(failUpload)throw new IllegalStateException("injected upload failure");}finally{data.release();}}
 public void drawWithShader(Matrix4f v,Matrix4f p,Object shader){
  if(closed||!bound)throw new AssertionError("invalid mesh draw");
  if(RenderSystem.depth||RenderSystem.write)throw new AssertionError("sky must not read or write scene depth");
  if(RenderSystem.cull||!RenderSystem.blend)throw new AssertionError("sky must render sphere inside and halo blend");
  draws++;view=new Matrix4f(v);projection=new Matrix4f(p);
  if(failDraw)throw new IllegalStateException("injected draw failure");
 }
 public void close(){if(closed)throw new AssertionError("double GPU close");closed=true;live--;}
}''',
}

PROBE = r'''
package com.yourname.radaraddon.client.observer;
import com.yourname.radaraddon.client.observer.replay.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Vector4f;
public class ReplaySkyProbe {
 static int checks;
 static void ok(boolean value,String text){checks++;if(!value)throw new AssertionError(text);}
 static void near(double a,double b,String text){ok(Math.abs(a-b)<1e-5,text+": "+a+" != "+b);}
 static boolean matrixEqual(Matrix4f a,Matrix4f b){return a.equals(b,1e-5f);}
 static void restored(){ok(RenderSystem.depth&&RenderSystem.write&&!VertexBuffer.bound,"scene depth/write and VAO restored before terrain");}
 static boolean hit(float[] data,double x,double y,double z){
  // Two-sided Moller-Trumbore against actual generated background triangles.
  for(int i=0;i<48*24*6*7;i+=21){
   double ax=data[i],ay=data[i+1],az=data[i+2];
   double ex=data[i+7]-ax,ey=data[i+8]-ay,ez=data[i+9]-az;
   double fx=data[i+14]-ax,fy=data[i+15]-ay,fz=data[i+16]-az;
   double px=y*fz-z*fy,py=z*fx-x*fz,pz=x*fy-y*fx;
   double det=ex*px+ey*py+ez*pz;if(Math.abs(det)<1e-12)continue;
   double u=(-ax*px-ay*py-az*pz)/det;if(u< -1e-6||u>1+1e-6)continue;
   double qx=-ay*ez+az*ey,qy=-az*ex+ax*ez,qz=-ax*ey+ay*ex;
   double v=(x*qx+y*qy+z*qz)/det;if(v< -1e-6||u+v>1+1e-6)continue;
   double t=(fx*qx+fy*qy+fz*qz)/det;if(t>.98&&t<1.01)return true;
  }return false;
 }
 static void geometry(){
  float[] day=ReplaySkyMesh.build(ReplaySkyStyle.DAY),night=ReplaySkyMesh.build(ReplaySkyStyle.NIGHT);
  ok(ReplaySkyMesh.build(ReplaySkyStyle.OFF).length==0,"off has no geometry");
  ok(!Arrays.equals(day,night),"night is different from daylight");
  for(ReplaySkyStyle style:ReplaySkyStyle.values()){
   float[] data=ReplaySkyMesh.build(style);
   ok(data.length%21==0&&data.length<=8192*7,"complete triangles and hard geometry budget: "+style);
   ok(Arrays.equals(data,ReplaySkyMesh.build(style)),"fixed mesh is deterministic: "+style);
   if(style==ReplaySkyStyle.OFF)continue;
   boolean finite=true,unit=true,colors=true;
   for(int i=0;i<data.length;i++)finite&=Float.isFinite(data[i]);
   for(int i=0;i<48*24*6*7;i+=7){
    double r=Math.sqrt(data[i]*data[i]+data[i+1]*data[i+1]+data[i+2]*data[i+2]);unit&=Math.abs(r-1)<1e-5;
   }
   for(int i=0;i<data.length;i+=7)for(int j=3;j<7;j++)colors&=data[i+j]>=0&&data[i+j]<=1;
   ok(finite&&unit&&colors,"finite unit background and normalized colors: "+style);
   boolean covered=true;
   for(int pitch=-90;pitch<=90;pitch+=5)for(int yaw=0;yaw<360;yaw+=11){
    double p=Math.toRadians(pitch),a=Math.toRadians(yaw);
    covered&=hit(data,Math.cos(p)*Math.cos(a),Math.sin(p),Math.cos(p)*Math.sin(a));
   }
   ok(covered,"ray-tested complete sphere including poles, underside and longitude seam: "+style);
  }
  ReplaySkyStyle style=ReplaySkyStyle.DAY;
  for(int i=0;i<4;i++)style=style.next();
  ok(style==ReplaySkyStyle.DAY,"style cycle returns to daylight after four choices");
 }
 static void render(){
  ReplaySky sky=new ReplaySky();
  Matrix4f input=new Matrix4f().rotationYXZ(.81f,-.61f,.44f).setTranslation(1234,-900,28000000);
  Matrix4f original=new Matrix4f(input),expected=new Matrix4f(input).setTranslation(0,0,0);
  sky.draw(ReplaySkyStyle.DAY,input,62,16f/9);restored();
  ok(matrixEqual(input,original),"renderer does not mutate caller camera");
  ok(matrixEqual(VertexBuffer.view,expected),"sky strips position and preserves yaw pitch roll");
  int uploads=VertexBuffer.uploads;
  Matrix4f first=new Matrix4f(VertexBuffer.view);
  sky.draw(ReplaySkyStyle.DAY,new Matrix4f(input).setTranslation(-14000,320,-28000000),62,16f/9);
  ok(matrixEqual(VertexBuffer.view,first),"camera translation including shipyard scale cannot move sky");
  ok(VertexBuffer.uploads==uploads,"same style uploads once instead of rebuilding every frame");
  for(float fov:new float[]{20,62,140})for(float aspect:new float[]{.2f,16f/9,4}){
   sky.draw(ReplaySkyStyle.DAY,input,fov,aspect);
   Matrix4f p=VertexBuffer.projection;
   near(p.m11(),1/Math.tan(Math.toRadians(fov)/2),"vertical FOV follows camera");
   near(p.m00(),p.m11()/aspect,"aspect follows scene viewport");
   for(float distance:new float[]{.94f,.96f,1.01f}){
    Vector4f clip=new Vector4f(0,0,-distance,1).mul(p);
    ok(clip.w>0&&Math.abs(clip.z)<clip.w,"unit backdrop remains inside independent near/far planes");
   }
  }
  Matrix4f sceneFar=new Matrix4f().perspective((float)Math.toRadians(62),16f/9,3.2768f,200000);
  Vector4f wrong=new Vector4f(0,0,-.96f,1).mul(sceneFar);
  ok(Math.abs(wrong.z)>wrong.w,"counterexample: tactical near plane would clip a unit sky");
  for(float pitch:new float[]{-(float)Math.PI/2,-1.4f,0,1.4f,(float)Math.PI/2})for(float roll:new float[]{-.9f,0,.9f}){
   Matrix4f rotated=new Matrix4f().rotationYXZ(1.2f,pitch,roll);
   sky.draw(ReplaySkyStyle.DAY,rotated,62,16f/9);
   ok(matrixEqual(VertexBuffer.view,rotated),"near-pole camera and roll retained together");
  }
  sky.draw(ReplaySkyStyle.DUSK,input,62,16f/9);
  ok(VertexBuffer.live==1&&VertexBuffer.uploads==uploads+1,"mode change replaces one GPU mesh");
  sky.draw(ReplaySkyStyle.NIGHT,input,62,16f/9);
  ok(VertexBuffer.live==1&&VertexBuffer.count<=8192,"night stars stay within mesh budget");
  int draws=VertexBuffer.draws;
  sky.draw(ReplaySkyStyle.OFF,input,62,16f/9);
  ok(VertexBuffer.live==0&&VertexBuffer.draws==draws,"off releases mesh and performs no draw");
  sky.close();sky.close();ok(VertexBuffer.live==0,"close is idempotent");
  int allocations=BufferBuilder.allocations;
  for(int i=0;i<40;i++){ReplaySky opened=new ReplaySky();opened.draw(ReplaySkyStyle.DAY,input,62,1);opened.close();}
  ok(BufferBuilder.allocations==allocations,"reopening screens cannot leak new native builders");
  ok(VertexBuffer.live==0&&BufferBuilder.live==0,"repeated screens release GPU and staged buffers");
  sky.draw(ReplaySkyStyle.DAY,input,62,1);VertexBuffer.failDraw=true;boolean failed=false;
  try{sky.draw(ReplaySkyStyle.DAY,input,62,1);}catch(IllegalStateException expectedFailure){failed=true;}finally{VertexBuffer.failDraw=false;}
  ok(failed,"draw failure was injected");restored();
  VertexBuffer.failUpload=true;failed=false;
  try{sky.draw(ReplaySkyStyle.NIGHT,input,62,1);}catch(IllegalStateException expectedFailure){failed=true;}finally{VertexBuffer.failUpload=false;}
  ok(failed&&VertexBuffer.live==1&&BufferBuilder.live==0&&!VertexBuffer.bound,"failed replacement upload releases resources and retains previous sky");
  uploads=VertexBuffer.uploads;sky.draw(ReplaySkyStyle.DAY,input,62,1);
  ok(VertexBuffer.uploads==uploads,"failed replacement does not invalidate working style");
  sky.close();VertexBuffer.failBind=true;failed=false;
  try{sky.draw(ReplaySkyStyle.DAY,input,62,1);}catch(IllegalStateException expectedFailure){failed=true;}
  ok(failed&&VertexBuffer.live==0&&BufferBuilder.live==0&&!VertexBuffer.bound,"failed bind releases unsubmitted staging and GPU allocation");
  sky.draw(ReplaySkyStyle.DAY,input,62,1);sky.close();restored();
  ok(VertexBuffer.live==0&&BufferBuilder.live==0,"recovery and final close leave no owned resources");
 }
 public static void main(String[] args){geometry();render();System.out.println("PASS "+checks+" replay sky geometry/render seam; real JOML; GL/shader-pack NOT_RUN");}
}
'''


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--mutations", action="store_true")
    args = parser.parse_args()
    javac, java = java_tools()
    cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle"))) / "caches/modules-2/files-2.1/org.joml/joml"
    jars = sorted(p for p in cache.glob("1.10.5/*/joml-*.jar") if "sources" not in p.name and "javadoc" not in p.name)
    if not jars:
        raise RuntimeError("Project JOML 1.10.5 missing from Gradle cache")
    source = (BASE / "ReplaySky.java").read_text(encoding="utf-8")
    variants = [("production", source)]
    if args.mutations:
        changes = [
            ("retain camera translation", ".setTranslation(0,0,0)", ""),
            ("write scene depth", "RenderSystem.depthMask(false)", "RenderSystem.depthMask(true)"),
            ("rebuild every frame", "if(mesh==null||style!=baked)", "if(true)"),
            ("native builder per Screen", "private static final BufferBuilder BUILDER", "private final BufferBuilder BUILDER"),
            ("forget depth restoration", "RenderSystem.depthMask(true);RenderSystem.enableDepthTest();", ""),
        ]
        for name, before, after in changes:
            if source.count(before) != 1:
                raise AssertionError(f"mutation anchor changed: {name}")
            variants.append((name, source.replace(before, after)))
    with tempfile.TemporaryDirectory(prefix="replay-sky-") as temp:
        work = Path(temp)
        sources = []
        for name, text in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            sources.append(path)
        probe = work / "ReplaySkyProbe.java"
        probe.write_text(PROBE, encoding="utf-8")
        changed = work / "ReplaySky.java"
        sources += [probe, changed, BASE / "replay/ReplaySkyStyle.java", BASE / "replay/ReplaySkyMesh.java"]
        out = work / "classes"
        out.mkdir()
        for index, (name, content) in enumerate(variants):
            changed.write_text(content, encoding="utf-8")
            subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-cp", str(jars[0]), "-d", str(out), *map(str, sources)], check=True, capture_output=True, text=True, encoding="utf-8")
            result = subprocess.run([java, "-cp", str(out) + os.pathsep + str(jars[0]), "com.yourname.radaraddon.client.observer.ReplaySkyProbe"], capture_output=True, text=True, encoding="utf-8")
            if index == 0:
                if result.returncode:
                    raise AssertionError(result.stdout + result.stderr)
                print(result.stdout.strip())
            else:
                if result.returncode == 0 or "AssertionError" not in result.stderr:
                    raise AssertionError(f"mutant not rejected by assertion: {name}\n{result.stdout}{result.stderr}")
                message = next(line for line in result.stderr.splitlines() if "AssertionError" in line)
                print(f"KILLED {name}: {message.split('AssertionError:', 1)[-1].strip()}")
        if args.mutations:
            print(f"PASS {len(variants)-1}/{len(variants)-1} replay sky mutations rejected")


if __name__ == "__main__":
    main()
