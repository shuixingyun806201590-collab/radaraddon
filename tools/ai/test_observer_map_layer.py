"""Run the real async map layer with GPU boundary doubles; no Minecraft window required."""
from pathlib import Path
import os
import shutil
import struct
import subprocess
import tempfile
import zlib

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java"
PKG = SRC / "com/yourname/radaraddon/client/observer"
STUBS = {
"com/yourname/radaraddon/client/ShaderPipelineCompat.java": "package com.yourname.radaraddon.client;public class ShaderPipelineCompat{public static boolean failAfterUpload;public static void aroundTextureUpload(Runnable r){r.run();if(failAfterUpload)throw new IllegalStateException(\"injected upload failure\");}}",
"com/mojang/blaze3d/platform/NativeImage.java": "package com.mojang.blaze3d.platform;public class NativeImage{public static int live,writes;public final int w,h;public int[] pixels;public NativeImage(int w,int h,boolean unused){this.w=w;this.h=h;pixels=new int[w*h];live++;}public void setPixelRGBA(int x,int y,int c){writes++;pixels[y*w+x]=c;}public void close(){if(pixels==null)throw new AssertionError(\"double image close\");pixels=null;live--;}}",
"net/minecraft/client/renderer/texture/DynamicTexture.java": "package net.minecraft.client.renderer.texture;import com.mojang.blaze3d.platform.NativeImage;public class DynamicTexture{public static int live,uploads,centre;public static boolean blur,mipmap;private NativeImage image;public DynamicTexture(NativeImage i){image=i;live++;uploads++;centre=i.pixels[(i.h/2)*i.w+i.w/2];}public void setFilter(boolean b,boolean m){blur=b;mipmap=m;}public int getId(){return 1;}public void close(){if(image==null)throw new AssertionError(\"double texture close\");image.close();image=null;live--;}}",
"com/mojang/blaze3d/systems/RenderSystem.java": "package com.mojang.blaze3d.systems;public class RenderSystem{public static void disableCull(){}public static void setShader(java.util.function.Supplier<Object> s){}public static void setShaderTexture(int slot,int id){}}",
"net/minecraft/client/renderer/GameRenderer.java": "package net.minecraft.client.renderer;public class GameRenderer{public static Object getPositionColorShader(){return null;}public static Object getPositionTexColorShader(){return null;}}",
"org/joml/Vector3d.java": "package org.joml;public class Vector3d{public double x,y,z;public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}",
"org/joml/Matrix4f.java": "package org.joml;public class Matrix4f{public double x,y,z;public Matrix4f(){}public Matrix4f(Matrix4f m){x=m.x;y=m.y;z=m.z;}public Matrix4f translate(float x,float y,float z){this.x+=x;this.y+=y;this.z+=z;return this;}}",
"com/mojang/blaze3d/vertex/VertexFormat.java": "package com.mojang.blaze3d.vertex;public class VertexFormat{public enum Mode{TRIANGLES}}",
"com/mojang/blaze3d/vertex/DefaultVertexFormat.java": "package com.mojang.blaze3d.vertex;public class DefaultVertexFormat{public static final Object POSITION_COLOR=null,POSITION_TEX_COLOR=null;}",
"com/mojang/blaze3d/vertex/BufferBuilder.java": '''package com.mojang.blaze3d.vertex;
public class BufferBuilder{public static int live,emitted;private boolean building;private int count,color;
public BufferBuilder(int n){}public void begin(VertexFormat.Mode m,Object f){if(building)throw new AssertionError("nested builder");building=true;count=0;}
public boolean building(){return building;}public BufferBuilder vertex(double x,double y,double z){return this;}
public BufferBuilder uv(float u,float v){return this;}public BufferBuilder color(int r,int g,int b,int a){color=(r<<16)|(g<<8)|b;return this;}public void endVertex(){count++;emitted++;}
public RenderedBuffer end(){if(!building)throw new AssertionError("not begun");building=false;return new RenderedBuffer(count,color);}
public static class RenderedBuffer{public final int count,color;boolean released;public RenderedBuffer(int n,int c){count=n;color=c;live++;}public void release(){if(released)throw new AssertionError("double release");released=true;live--;}}}''',
"com/mojang/blaze3d/vertex/VertexBuffer.java": '''package com.mojang.blaze3d.vertex;import org.joml.Matrix4f;
public class VertexBuffer{public enum Usage{STATIC}public static int live,uploads,lastColor,lastCount;public static Matrix4f lastMatrix;private boolean closed;
public VertexBuffer(Usage u){live++;}public void bind(){}public static void unbind(){}
public void upload(BufferBuilder.RenderedBuffer b){uploads++;lastColor=b.color;lastCount=b.count;b.release();}
public void close(){if(closed)throw new AssertionError("double close");closed=true;live--;}
public void drawWithShader(Matrix4f view,Matrix4f proj,Object shader){if(closed)throw new AssertionError("drawing closed");lastMatrix=view;}}''',
}
PROBE = r'''
package com.yourname.radaraddon.client.observer;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import com.yourname.radaraddon.client.observer.replay.*;
import com.mojang.blaze3d.vertex.*;import com.mojang.blaze3d.platform.NativeImage;import net.minecraft.client.renderer.texture.DynamicTexture;import org.joml.*;
public class MapLayerProbe{
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static void waitFor(java.util.function.BooleanSupplier test,Runnable advance)throws Exception{long end=System.nanoTime()+5_000_000_000L;while(!test.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("worker timeout");advance.run();Thread.sleep(2);}}
 public static void main(String[] a)throws Exception{
  var clip=new ReplayClip(2,"minecraft:overworld",1,"",List.of(),List.of(),"one");
  var layer=new ReplayMapLayer(Path.of(a[0]),clip);
  ((Future<?>)field(layer,"catalog")).get(5,TimeUnit.SECONDS);
  layer.update(0,0,180);ok(!layer.enabled()&&field(layer,"pending")==null,"map opt-in, no tile reads while disabled");
  ExecutorService io=(ExecutorService)field(layer,"io");CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
  io.submit(()->{blocked.countDown();try{release.await();}catch(InterruptedException ignored){}});blocked.await();
  layer.cycle();layer.update(0,0,180);ok(layer.enabled()&&field(layer,"pending")!=null,"preferred group queued on worker");
  layer.cycle();release.countDown();waitFor(()->VertexBuffer.uploads>0,()->layer.update(0,0,180));
  ok(VertexBuffer.uploads==1&&DynamicTexture.centre==0xffaa4422,"switch during read discards old red group");
  ok(VertexBuffer.lastCount==128*128*6&&VertexBuffer.live==1,"bounded full terrain mesh, one unknown corner does not erase neighbouring known cells");
  ok(BufferBuilder.live==0,"upload releases staging buffer");
  ok(!DynamicTexture.blur&&!DynamicTexture.mipmap&&DynamicTexture.live==1,"sharp native pixel texture, one resident texture");
  ok(NativeImage.live==1,"one texture owns its bounded native image");
  layer.draw(new Matrix4f(),new Matrix4f(),new Vector3d(30,100,-20));
  ok(VertexBuffer.lastMatrix.x==-286&&VertexBuffer.lastMatrix.y==-100&&VertexBuffer.lastMatrix.z==-236,"terrain positioned by world origin exactly once");
  int uploads=VertexBuffer.uploads;layer.update(0,0,180);ok(uploads==VertexBuffer.uploads&&field(layer,"pending")==null,"stationary playback avoids repeated IO/rebake");
  ok(layer.status().startsWith("与录像来源不同"),"manually selected other map clearly marked as mismatched source");
  layer.update(63,0,180);layer.update(65,0,180);layer.update(63,0,180);
  ok(field(layer,"pending")==null&&VertexBuffer.uploads==uploads,"small crossing of old quantisation boundary does not reload");
  layer.cycle();ok(!layer.enabled()&&VertexBuffer.live==0&&DynamicTexture.live==0&&NativeImage.live==0,"disable closes old mesh and texture");
  layer.cycle();int emitted=BufferBuilder.emitted;layer.update(0,0,180);
  int painted=NativeImage.writes;
  waitFor(()->NativeImage.writes>painted,()->layer.update(0,0,180));
  ok(NativeImage.writes-painted<=16384,"texture staging per frame bounded");
  waitFor(()->BufferBuilder.emitted>emitted,()->layer.update(0,0,180));
  ok(BufferBuilder.emitted-emitted<=1024*6,"one render advance has bounded geometry work");
  layer.close();layer.close();ok(VertexBuffer.live==0&&BufferBuilder.live==0&&DynamicTexture.live==0&&NativeImage.live==0,"close during bake releases staging, idempotent");
  layer.update(2000,2000,500);ok(io.isShutdown(),"closed screen never queues more IO");
  var failureLayer=new ReplayMapLayer(Path.of(a[0]),clip);((Future<?>)field(failureLayer,"catalog")).get(5,TimeUnit.SECONDS);
  failureLayer.cycle();com.yourname.radaraddon.client.ShaderPipelineCompat.failAfterUpload=true;
  boolean failed=false;long deadline=System.nanoTime()+5_000_000_000L;
  while(!failed&&System.nanoTime()<deadline){try{failureLayer.update(0,0,180);}catch(IllegalStateException expected){failed=true;}Thread.sleep(2);}
  com.yourname.radaraddon.client.ShaderPipelineCompat.failAfterUpload=false;
  failureLayer.close();ok(failed&&NativeImage.live==0&&DynamicTexture.live==0&&BufferBuilder.live==0&&VertexBuffer.live==0,"failure after texture ownership transfer releases resources exactly once");
  var closing=new ReplayMapLayer(Path.of(a[0]),clip);((Future<?>)field(closing,"catalog")).get(5,TimeUnit.SECONDS);
  var closingIo=(ExecutorService)field(closing,"io");CountDownLatch started=new CountDownLatch(1);
  closingIo.submit(()->{started.countDown();try{new CountDownLatch(1).await();}catch(InterruptedException done){}});started.await();
  closing.cycle();closing.update(0,0,180);closing.close();
  ok(closingIo.awaitTermination(2,TimeUnit.SECONDS),"close interrupts worker and drops queued map load without waiting on UI");
  ok(NativeImage.live==0&&DynamicTexture.live==0&&BufferBuilder.live==0,"closing pending IO allocates no late GPU resources");
  var unknown=new ReplayClip(4,"minecraft:overworld",1,"",List.of(),List.of(),"new_world_identity");
  var missing=new ReplayMapLayer(Path.of(a[0]),unknown);((Future<?>)field(missing,"catalog")).get(5,TimeUnit.SECONDS);
  missing.update(0,0,180);ok(missing.status().contains("尚无此录像同源底图"),"absent matching cache explains how to create it instead of implying still loading");
  missing.cycle();ok(missing.status().contains("其他世界参考图"),"old same-dimension cache is never described as this recording's map");
  missing.close();
  System.out.println("PASS: "+checks+" production map worker/stale-result/bake/resource checks (GPU doubles; real GL NOT_RUN)");
 }
}'''


def main():
    home = Path(os.environ.get("JAVA_HOME", "C:/Program Files/BellSoft/LibericaJDK-17"))
    javac, java = home / "bin/javac.exe", home / "bin/java.exe"
    if not javac.exists():
        javac, java = shutil.which("javac"), shutil.which("java")
    with tempfile.TemporaryDirectory(prefix="observer-map-layer-") as temp:
        work = Path(temp)
        files = []
        for name, code in STUBS.items():
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(code, encoding="utf8")
            files.append(path)
        for key, color in [("one", 0xffaa2222), ("two", 0xff2244aa)]:
            folder = work / "radaraddon/worldmap" / key / "minecraft_overworld"
            folder.mkdir(parents=True)
            for x in [-1, 0]:
                for z in [-1, 0]:
                    data = struct.pack(">IBBii", 0x5241574d, 7, 0, x, z) + b"\xff" * 32
                    pixels = bytearray(struct.pack(">I", color) * 65536)
                    if key == "two" and x == -1 and z == -1:
                        pixels[(4*256+4)*4:(4*256+5)*4] = struct.pack(">I", 0xff05080c)
                    data += pixels + struct.pack(">h", 75) * 65536
                    (folder / f"l0_{x}_{z}.bin").write_bytes(zlib.compress(data))
        probe = work / "MapLayerProbe.java"
        probe.write_text(PROBE, encoding="utf8")
        files.append(probe)
        files.append(PKG / "ReplayMapLayer.java")
        files.extend(p for p in (PKG / "replay").glob("*.java") if p.name not in {"ReplayRecorder.java", "ReplayBodyCapture.java", "ReplayAppearanceCapture.java", "ReplayFeed.java"})
        files.extend(SRC / "com/yourname/radaraddon/gps" / name for name in ["GpsTileCodec.java", "GpsTileData.java"])
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([str(java), "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.MapLayerProbe", str(work)], check=True)


if __name__ == "__main__":
    main()
