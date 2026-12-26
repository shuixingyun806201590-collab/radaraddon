#!/usr/bin/env python3
"""Compile production object meshing/client state with capture/fault-injection API boundaries.

The geometry, queue, subscription, residency, ownership atlas, and vertex writer are production.
Minecraft/network/GL boundaries are fixtures: this is not a Forge build or visual acceptance.
"""
import argparse
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
P = "com/yourname/radaraddon/"
D = P + "dhground/"
C = D + "client/"
STUBS = {
    P + "RadarAddonMod.java": """package com.yourname.radaraddon;
public final class RadarAddonMod { public static final Log LOGGER=new Log();
 public static final class Log { public void warn(String s,Object...args){} } }""",
    D + "DhGroundConfig.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig { public static boolean ENABLED=true;public static int RADIUS=2048;
 public static boolean meshVisualUpgrade(){return true;} public static boolean meshObjects(){return ENABLED;}public static int meshObjectsRadius(){return RADIUS;}
 public static boolean client(){return true;} }""",
    D + "DhGroundObjectDemandPacket.java": """package com.yourname.radaraddon.dhground;
public record DhGroundObjectDemandPacket(boolean enabled,int radius,long subscription){}""",
    D + "DhGroundNetwork.java": """package com.yourname.radaraddon.dhground;
public final class DhGroundNetwork {public static int TICK; public static final Channel CHANNEL=new Channel();
 public static final class Channel {public final java.util.List<DhGroundObjectDemandPacket> sent=new java.util.ArrayList<>();
 public final java.util.List<Integer> times=new java.util.ArrayList<>();
 public boolean isRemotePresent(Object c){return true;}
 public void sendToServer(Object o){sent.add((DhGroundObjectDemandPacket)o);times.add(TICK);} } }""",
    C + "DhGroundMesh.java": """package com.yourname.radaraddon.dhground.client;
public final class DhGroundMesh {public static boolean ON=true; public static boolean on(){return ON;}}""",
    C + "DhGroundMeshShader.java": """package com.yourname.radaraddon.dhground.client;
public final class DhGroundMeshShader {public static final com.mojang.blaze3d.vertex.VertexFormat FORMAT=new com.mojang.blaze3d.vertex.VertexFormat();}""",
    C + "DhGroundMeshAfterPack.java": """package com.yourname.radaraddon.dhground.client;
public final class DhGroundMeshAfterPack {public static void draw(com.mojang.blaze3d.vertex.VertexBuffer b,org.joml.Matrix4f v,org.joml.Matrix4f p,net.minecraft.client.renderer.ShaderInstance s){b.drawWithShader(v,p,s);}}""",
    C + "DhGroundFrameClock.java": """package com.yourname.radaraddon.dhground.client;
public final class DhGroundFrameClock {public static final int UPLOAD=7;public static void uploaded(long b){}public static void sub(int p,long ns){}}""",
    "net/minecraft/world/phys/Vec3.java": """package net.minecraft.world.phys;
public class Vec3 {public static final Vec3 ZERO=new Vec3(0,0,0);public final double x,y,z;public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}}""",
    "net/minecraft/client/multiplayer/ClientLevel.java": """package net.minecraft.client.multiplayer;
public class ClientLevel {public String name="minecraft:overworld";public Dimension dimension(){return new Dimension(name);}
 public Type dimensionType(){return new Type();} public record Dimension(String name){public String location(){return name;}}
 public static class Type {public boolean hasCeiling(){return false;}} }""",
    "net/minecraft/client/Minecraft.java": """package net.minecraft.client;
public class Minecraft {private static final Minecraft INSTANCE=new Minecraft();public static Minecraft getInstance(){return INSTANCE;}
 public net.minecraft.client.multiplayer.ClientLevel level=new net.minecraft.client.multiplayer.ClientLevel();
 public Object player=new Object();public Listener connection=new Listener();public Listener getConnection(){return connection;}
 public static class Listener {private final Object connection=new Object();public Object getConnection(){return connection;}} }""",
    "net/minecraft/client/renderer/ShaderInstance.java": """package net.minecraft.client.renderer;
public class ShaderInstance {public Uniform safeGetUniform(String s){return new Uniform();}
 public static class Uniform {public void set(float a){}public void set(float a,float b,float c){}} }""",
    "org/lwjgl/opengl/GL11.java": """package org.lwjgl.opengl;
public final class GL11 {public static final int GL_NO_ERROR=0;public static int ERROR;public static int glGetError(){int e=ERROR;ERROR=0;return e;}}""",
    "com/mojang/blaze3d/vertex/VertexFormat.java": """package com.mojang.blaze3d.vertex;
public class VertexFormat {public enum Mode {TRIANGLES}}""",
    "com/mojang/blaze3d/vertex/VertexBuffer.java": """package com.mojang.blaze3d.vertex;
public class VertexBuffer {public enum Usage{STATIC}public static int UPLOADS,FAIL_AT=-1,CLOSED,DRAWS;private boolean closed;
 public VertexBuffer(Usage u){}public void bind(){}public static void unbind(){}
 public void upload(BufferBuilder.RenderedBuffer r){if(++UPLOADS==FAIL_AT)throw new IllegalStateException("injected upload failure");r.release();}
 public void drawWithShader(org.joml.Matrix4f v,org.joml.Matrix4f p,net.minecraft.client.renderer.ShaderInstance s){if(closed)throw new AssertionError("draw retired VBO");DRAWS++;}
 public void close(){if(closed)throw new AssertionError("double VBO close");closed=true;CLOSED++;} public boolean closed(){return closed;}}""",
    "com/mojang/blaze3d/vertex/BufferBuilder.java": """package com.mojang.blaze3d.vertex;
import java.nio.*;
/** Capture exact production vertex attributes, and fail on double-release/builder ownership mistakes. */
public class BufferBuilder {private ByteBuffer b;private int n;private boolean building,leased;
 public BufferBuilder(int capacity){b=ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder());}
 public void begin(VertexFormat.Mode m,VertexFormat f){if(building||leased)throw new AssertionError("builder still owned");b.clear();n=0;building=true;}
 private void grow(){if(b.remaining()>=64)return;ByteBuffer q=ByteBuffer.allocateDirect(b.capacity()*2).order(ByteOrder.nativeOrder());b.flip();q.put(b);b=q;}
 public BufferBuilder vertex(float x,float y,float z){grow();b.putFloat(x).putFloat(y).putFloat(z);return this;}
 public BufferBuilder uv(float u,float v){b.putFloat(u).putFloat(v);return this;}
 public BufferBuilder color(int r,int g,int bl,int a){b.put((byte)r).put((byte)g).put((byte)bl).put((byte)a);return this;}
 public BufferBuilder normal(float x,float y,float z){b.put((byte)(x*127)).put((byte)(y*127)).put((byte)(z*127)).put((byte)0);return this;}
 public BufferBuilder uv2(int u,int v){b.putShort((short)u).putShort((short)v);return this;}
 public void endVertex(){n++;}
 public RenderedBuffer end(){if(!building||n==0)throw new AssertionError("empty/not building");building=false;leased=true;ByteBuffer q=b.duplicate().order(ByteOrder.nativeOrder());q.flip();return new RenderedBuffer(q.slice().order(ByteOrder.nativeOrder()),n);}
 public record DrawState(int vertexCount){}
 public final class RenderedBuffer {private final ByteBuffer bytes;private final int count;private boolean released;
 private RenderedBuffer(ByteBuffer b,int count){bytes=b;this.count=count;}
 public ByteBuffer vertexBuffer(){return bytes.duplicate().order(ByteOrder.nativeOrder());}public DrawState drawState(){return new DrawState(count);}
 public void release(){if(released)throw new AssertionError("double CPU release");released=true;leased=false;}}
}""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--source-target", action="store_true", help="Use source/target 17 when this runtime lacks ct.sym")
    parser.add_argument("--joml", type=Path, default=ROOT.parent / "continent-real-runtime/bundled/META-INF/libraries/org/joml/joml/1.10.5/joml-1.10.5.jar")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    classes = args.output / "classes"
    classes.mkdir(exist_ok=True)
    files = [ROOT / "src/main/java" / (D + "DhGroundObjectChunk.java")]
    names = ["DhGroundObjectFaceSink", "DhGroundObjectFaceKey", "DhGroundObjectGeometry", "DhGroundObjectBufferPart",
             "DhGroundObjectBuilt", "DhGroundObjectGpuPart", "DhGroundObjectLive", "DhGroundObjectUpload", "DhGroundObjectMeshBuild",
             "DhGroundObjectJob", "DhGroundObjectClient", "DhGroundPartBounds", "DhGroundDhCoverageAtlas", "DhGroundUploadPacer"]
    files += [ROOT / "src/main/java" / (C + n + ".java") for n in names]
    for name, body in STUBS.items():
        path = args.output / "fixtures" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(path)
    files += [Path(__file__).with_name(n + ".java") for n in ("ObjectGeometryReview", "ObjectClientReview")]
    flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
    compile = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8",
                              "-cp", str(args.joml), "-d", str(classes), *map(str, files)], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (args.output / "compile.log").write_text(f"compiler_exit_code={compile.returncode}\n" + compile.stdout)
    print(compile.stdout, end="", flush=True)
    if compile.returncode:
        return compile.returncode
    for name in ("ObjectGeometryReview", "ObjectClientReview"):
        run = subprocess.run(["java", "-ea", "-Xmx512m", "-cp", f"{classes}:{args.joml}", "com.yourname.radaraddon.dhground.client." + name],
                             text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        (args.output / (name + ".log")).write_text(run.stdout)
        print(run.stdout, end="", flush=True)
        if run.returncode:
            return run.returncode
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
