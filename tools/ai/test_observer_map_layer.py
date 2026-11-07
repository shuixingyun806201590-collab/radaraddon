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
"com/mojang/blaze3d/systems/RenderSystem.java": "package com.mojang.blaze3d.systems;public class RenderSystem{public static boolean write=true;public static void disableCull(){}public static void enableBlend(){}public static void defaultBlendFunc(){}public static void depthMask(boolean b){write=b;}public static void setShader(java.util.function.Supplier<Object> s){}public static void setShaderTexture(int slot,int id){}}",
"net/minecraft/client/renderer/GameRenderer.java": "package net.minecraft.client.renderer;public class GameRenderer{public static Object getPositionColorShader(){return null;}public static Object getPositionTexColorShader(){return null;}}",
"org/joml/Vector3d.java": "package org.joml;public class Vector3d{public double x,y,z;public Vector3d(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}",
"org/joml/Matrix4f.java": "package org.joml;public class Matrix4f{public double x,y,z;public Matrix4f(){}public Matrix4f(Matrix4f m){x=m.x;y=m.y;z=m.z;}public Matrix4f translate(float x,float y,float z){this.x+=x;this.y+=y;this.z+=z;return this;}}",
"com/mojang/blaze3d/vertex/VertexFormat.java": "package com.mojang.blaze3d.vertex;public class VertexFormat{public enum Mode{TRIANGLES}}",
"com/mojang/blaze3d/vertex/DefaultVertexFormat.java": "package com.mojang.blaze3d.vertex;public class DefaultVertexFormat{public static final Object POSITION_COLOR=null,POSITION_TEX_COLOR=null;}",
"com/mojang/blaze3d/vertex/BufferBuilder.java": '''package com.mojang.blaze3d.vertex;
public class BufferBuilder{public static int live,emitted;private boolean building;private int count,color;private double maxY;
public BufferBuilder(int n){}public void begin(VertexFormat.Mode m,Object f){if(building)throw new AssertionError("nested builder");building=true;count=0;maxY=-Double.MAX_VALUE;}
public boolean building(){return building;}public BufferBuilder vertex(double x,double y,double z){maxY=Math.max(maxY,y);return this;}
public BufferBuilder uv(float u,float v){return this;}public BufferBuilder color(int r,int g,int b,int a){color=(r<<16)|(g<<8)|b;return this;}public void endVertex(){count++;emitted++;}
public RenderedBuffer end(){if(!building)throw new AssertionError("not begun");building=false;return new RenderedBuffer(count,color,maxY);}
public static class RenderedBuffer{public final int count,color;public final double maxY;boolean released;public RenderedBuffer(int n,int c,double y){count=n;color=c;maxY=y;live++;}public void release(){if(released)throw new AssertionError("double release");released=true;live--;}}}''',
"com/mojang/blaze3d/vertex/VertexBuffer.java": '''package com.mojang.blaze3d.vertex;import org.joml.Matrix4f;
public class VertexBuffer{public enum Usage{STATIC}public static int live,uploads,lastColor,lastCount;public static Matrix4f lastMatrix;public static java.util.List<Matrix4f> draws=new java.util.ArrayList<>();public int count;public double maxY;private boolean closed;
public VertexBuffer(Usage u){live++;}public void bind(){}public static void unbind(){}
public void upload(BufferBuilder.RenderedBuffer b){uploads++;lastColor=b.color;lastCount=b.count;count=b.count;maxY=b.maxY;b.release();}
public void close(){if(closed)throw new AssertionError("double close");closed=true;live--;}
public static java.util.List<Boolean> depthWrites=new java.util.ArrayList<>();
public void drawWithShader(Matrix4f view,Matrix4f proj,Object shader){if(closed)throw new AssertionError("drawing closed");lastMatrix=view;draws.add(view);depthWrites.add(com.mojang.blaze3d.systems.RenderSystem.write);}}''',
}
PROBE = r'''
package com.yourname.radaraddon.client.observer;
import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import com.yourname.radaraddon.client.observer.replay.*;
import com.mojang.blaze3d.vertex.*;import com.mojang.blaze3d.platform.NativeImage;import net.minecraft.client.renderer.texture.DynamicTexture;import org.joml.*;
public class MapLayerProbe{
 static int checks;static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static Object field(Object o,String name){try{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(ReflectiveOperationException ex){throw new AssertionError(ex);}}
 static void waitFor(java.util.function.BooleanSupplier test,Runnable advance)throws Exception{long end=System.nanoTime()+5_000_000_000L;while(!test.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("worker timeout");advance.run();Thread.sleep(2);}}
 static boolean ready(Object layer){try{return field(layer,"patch")!=null&&field(field(layer,"detail"),"patch")!=null;}catch(Exception e){throw new RuntimeException(e);}}
 static boolean spans(Object layer,double wide,double near){try{return ready(layer)&&((ReplayMapPatch)field(layer,"patch")).span()==wide&&((ReplayMapPatch)field(field(layer,"detail"),"patch")).span()==near;}catch(Exception e){throw new RuntimeException(e);}}
 static int centre(Object layer)throws Exception{Object image=field(field(layer,"texture"),"image");NativeImage i=(NativeImage)image;return i.pixels[i.h/2*i.w+i.w/2];}
 static ExecutorService worker(ReplayMapLayer layer)throws Exception{return (ExecutorService)field(layer,"io");}
 static void drainWorker(ReplayMapLayer layer)throws Exception{worker(layer).submit(()->{}).get(5,TimeUnit.SECONDS);}
 static void expectUnavailable(Path game,String key,String dimension)throws Exception {
  var clip=new ReplayClip(key.isEmpty()?1:4,dimension,1,"",List.of(),List.of(),key);
  var layer=new ReplayMapLayer(game,clip);
  try {
   drainWorker(layer);layer.update(0,0,180);
   ok(!layer.enabled()&&field(layer,"pending")==null,"unmatched source cannot schedule tile reads: "+key+"/"+dimension);
   String reason=key.isEmpty()||key.equals("session")?"世界标识":dimension;
   ok(!layer.canToggle()&&layer.status().contains(reason),"unavailable map explains missing identity or dimension and cannot be switched");
   layer.toggle();drainWorker(layer);layer.update(0,0,180);
   ok(!layer.enabled()&&field(layer,"patch")==null&&field(field(layer,"detail"),"patch")==null,"toggle cannot substitute another world's overview or detail");
  } finally {layer.close();}
 }
 public static void main(String[] a)throws Exception{
  Path game=Path.of(a[0]);
  var clip=new ReplayClip(2,"minecraft:overworld",1,"",List.of(),List.of(),"world_05");
  var layer=new ReplayMapLayer(game,clip);
  Object nativePool=field(field(layer,"detail"),"builder");
  drainWorker(layer);
  layer.update(0,0,180);
  ok(layer.enabled()&&field(layer,"pending")!=null,"recorded world's map auto-enables and queues reads before any click");
  waitFor(()->ready(layer),()->layer.update(0,0,180));
  Object detail=field(layer,"detail");
  ok(centre(layer)==0xffaa4422&&centre(detail)==0xffaa4422,"without touching the map control, both layers render the recorded world's pixels among nine caches");
  int initialUploads=VertexBuffer.uploads;
  ExecutorService io=worker(layer);CountDownLatch blocked=new CountDownLatch(1),release=new CountDownLatch(1);
  io.submit(()->{blocked.countDown();try{release.await();}catch(InterruptedException ignored){}});blocked.await();
  layer.update(8192,0,180);
  try {
   ok(field(layer,"pending")!=null&&field(detail,"pending")!=null,"pan queues new wide and near reads");
   ok(!layer.label().matches(".*[0-9]+/[0-9]+.*"),"replay toolbar never exposes a list of unrelated maps");
   layer.toggle();ok(!layer.enabled(),"hide cancels both pending layers");
  } finally {release.countDown();}
  drainWorker(layer);layer.update(0,0,180);
  ok(field(layer,"patch")==null&&field(detail,"patch")==null&&VertexBuffer.uploads==initialUploads,"stale work cannot publish a hidden map");
  layer.toggle();
  waitFor(()->ready(layer),()->layer.update(0,0,180));
  ok(centre(layer)==0xffaa4422&&centre(detail)==0xffaa4422,"overview and detail use the same recorded world among nine same-dimension caches");
  ok(((VertexBuffer)field(layer,"mesh")).count==128*128*6&&VertexBuffer.live==2,"bounded wide mesh plus independent near mesh");
  ok(((VertexBuffer)field(layer,"mesh")).maxY==64&&((VertexBuffer)field(detail,"mesh")).maxY==75,"unknown wide corners do not flatten real nearby terrain");
  NativeImage nearImage=(NativeImage)field(field(detail,"texture"),"image");
  ok(nearImage.pixels[8*1024+8]==0,"unknown detail texels are transparent instead of covering mapped background with gray");
  ok(((VertexBuffer)field(detail,"mesh")).count==256*256*6,"one missing texel at a corner does not drop the known remainder of any near cell");
  ok(BufferBuilder.live==0,"both uploads release staging buffers");
  ok(!DynamicTexture.blur&&!DynamicTexture.mipmap&&DynamicTexture.live==2,"sharp pixel textures with two resident layers");
  ok(NativeImage.live==2,"each texture owns exactly one bounded native image");
  VertexBuffer.draws.clear();layer.draw(new Matrix4f(),new Matrix4f(),new Vector3d(30,100,-20));
  ok(VertexBuffer.depthWrites.equals(List.of(false,true)),"overview cannot fight coplanar near terrain or hide real terrain below Y64");
  ok(VertexBuffer.draws.size()==2&&VertexBuffer.draws.get(0).x==-4126&&VertexBuffer.draws.get(0).y==-100
      &&VertexBuffer.draws.get(0).z==-4076&&VertexBuffer.draws.get(1).x==-286,"wide and near terrain each positioned by world origin exactly once");
  int uploads=VertexBuffer.uploads;layer.update(0,0,180);ok(uploads==VertexBuffer.uploads&&field(layer,"pending")==null,"stationary playback avoids repeated IO/rebake");
  layer.update(63,0,180);layer.update(65,0,180);layer.update(63,0,180);
  ok(field(layer,"pending")==null&&field(detail,"pending")==null&&VertexBuffer.uploads==uploads,"small crossing of old quantisation boundary does not reload");
  ok(((ReplayMapPatch)field(layer,"patch")).span()==8192&&((ReplayMapPatch)field(layer,"patch")).step()==4,"wide context retains 4-block pixels independent of close camera zoom");
  ok(((ReplayMapPatch)field(detail,"patch")).span()==512&&((ReplayMapPatch)field(detail,"patch")).step()==.5,"near detail restores sub-block display resolution");
  waitFor(()->{
    ReplayMapPatch wide=(ReplayMapPatch)field(layer,"patch");
    return wide!=null&&wide.x()<=0&&wide.x()+wide.span()>=6000;
  },()->layer.updatePair(0,0,6000,0,180));
  ReplayMapPatch pairDetail=(ReplayMapPatch)field(detail,"patch");
  ok(pairDetail.span()==512&&pairDetail.x()<=0&&pairDetail.x()+512>=0,"J covers both aircraft 6 km apart and retains fine terrain under own aircraft");
  layer.update(0,0,6000);waitFor(()->spans(layer,16384,2048),()->layer.update(0,0,6000));
  int wideUploads=VertexBuffer.uploads;layer.update(0,0,20);
  ok(((ReplayMapPatch)field(layer,"patch")).span()==16384&&field(layer,"pending")==null,"zoom in retains the known wide background without IO");
  waitFor(()->spans(layer,16384,512),()->layer.update(0,0,20));
  ok(((ReplayMapPatch)field(detail,"patch")).step()==.5&&VertexBuffer.uploads==wideUploads+1,"zooming near after wide view rebuilds only fine detail");
  layer.toggle();ok(!layer.enabled()&&VertexBuffer.live==0&&DynamicTexture.live==0&&NativeImage.live==0,"disable closes both meshes and textures");
  layer.toggle();int emitted=BufferBuilder.emitted;layer.update(0,0,180);
  int painted=NativeImage.writes;
  waitFor(()->NativeImage.writes>painted,()->layer.update(0,0,180));
  ok(NativeImage.writes-painted<=81920,"wide plus detail texture staging per frame bounded");
  waitFor(()->BufferBuilder.emitted>emitted,()->layer.update(0,0,180));
  ok(BufferBuilder.emitted-emitted<=(1024+512)*6,"both render advances have bounded geometry work");
  layer.close();layer.close();ok(VertexBuffer.live==0&&BufferBuilder.live==0&&DynamicTexture.live==0&&NativeImage.live==0,"close during both bakes releases staging, idempotent");
  layer.update(2000,2000,500);ok(io.isShutdown(),"closed screen never queues more IO");
  var failureLayer=new ReplayMapLayer(game,clip);drainWorker(failureLayer);
  com.yourname.radaraddon.client.ShaderPipelineCompat.failAfterUpload=true;
  boolean failed=false;long deadline=System.nanoTime()+5_000_000_000L;
  while(!failed&&System.nanoTime()<deadline){try{failureLayer.update(0,0,180);}catch(IllegalStateException expected){failed=true;}Thread.sleep(2);}
  com.yourname.radaraddon.client.ShaderPipelineCompat.failAfterUpload=false;
  failureLayer.close();ok(failed&&NativeImage.live==0&&DynamicTexture.live==0&&BufferBuilder.live==0&&VertexBuffer.live==0,"failure after texture ownership transfer releases resources exactly once");
  var closing=new ReplayMapLayer(game,clip);ok(field(field(closing,"detail"),"builder")==nativePool,"reopening reuses native BufferBuilder storage instead of leaking an uncloseable allocation");drainWorker(closing);
  var closingIo=worker(closing);CountDownLatch started=new CountDownLatch(1);
  closingIo.submit(()->{started.countDown();try{new CountDownLatch(1).await();}catch(InterruptedException done){}});started.await();
  closing.update(0,0,180);closing.close();
  ok(closingIo.awaitTermination(2,TimeUnit.SECONDS),"close interrupts worker and drops queued map load without waiting on UI");
  ok(NativeImage.live==0&&DynamicTexture.live==0&&BufferBuilder.live==0,"closing pending IO allocates no late GPU resources");
  expectUnavailable(game,"new_world_identity","minecraft:overworld");
  expectUnavailable(game,"","minecraft:overworld");
  expectUnavailable(game,"world_05","minecraft:the_nether");
  Path session=Files.createDirectories(game.resolve("radaraddon/worldmap/session/minecraft_overworld"));
  Files.copy(game.resolve("radaraddon/worldmap/world_00/minecraft_overworld/l0_0_0.bin"),session.resolve("l0_0_0.bin"));
  expectUnavailable(game,"session","minecraft:overworld");
  ok(VertexBuffer.live==0&&NativeImage.live==0&&DynamicTexture.live==0,"missing sources allocate no rendering resources");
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
        # Each world has a different centre pixel. Selecting alphabetically first/last is observable.
        for index in range(9):
            key, color = f"world_{index:02}", (0xff2244aa if index == 5 else 0xffaa2230 + index)
            folder = work / "radaraddon/worldmap" / key / "minecraft_overworld"
            folder.mkdir(parents=True)
            for x in [-1, 0]:
                for z in [-1, 0]:
                    data = struct.pack(">IBBii", 0x5241574d, 7, 0, x, z) + b"\xff" * 32
                    pixels = bytearray(struct.pack(">I", color) * 65536)
                    if index == 5 and x == -1 and z == -1:
                        pixels[(4*256+4)*4:(4*256+5)*4] = struct.pack(">I", 0xff05080c)
                    data += pixels + struct.pack(">h", 75) * 65536
                    (folder / f"l0_{x}_{z}.bin").write_bytes(zlib.compress(data))
        (work / "radaraddon/worldmap/world_00/minecraft_the_nether").mkdir()
        probe = work / "MapLayerProbe.java"
        probe.write_text(PROBE, encoding="utf8")
        files.append(probe)
        files.append(PKG / "ReplayMapLayer.java")
        files.append(PKG / "ReplayMapDetail.java")
        files.append(SRC / "com/yourname/radaraddon/observer/ReplayCombatEvent.java")
        files.extend(p for p in (PKG / "replay").glob("*.java") if p.name not in {"ReplayRecorder.java", "ReplayBodyCapture.java", "ReplayAppearanceCapture.java", "ReplayFeed.java"})
        files.extend(SRC / "com/yourname/radaraddon/gps" / name for name in ["GpsTileCodec.java", "GpsTileData.java","GpsWorldProfile.java"])
        classes = work / "classes"
        classes.mkdir()
        subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([str(java), "-Xmx256m", "-cp", str(classes), "com.yourname.radaraddon.client.observer.MapLayerProbe", str(work)], check=True)


if __name__ == "__main__":
    main()
