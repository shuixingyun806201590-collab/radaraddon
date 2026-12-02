#!/usr/bin/env python3
"""Execute the real coverage texture manager against stateful GL/API fixtures.

The GL fixture models errors as return state, not Java exceptions, and keeps
driver bindings independent from Minecraft's texture cache. This checks the
production control flow and Java language target, not native-driver behavior
or full Forge/LWJGL binary compatibility. coverage_gpu.py supplies real GL.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client"
SOURCES = {
    "com/yourname/radaraddon/RadarAddonMod.java": r'''
package com.yourname.radaraddon;
public final class RadarAddonMod {
    public static final Log LOGGER = new Log();
    public static final class Log { public void warn(String message, Object... args) {} }
}
''',
    "net/minecraft/client/Minecraft.java": r'''
package net.minecraft.client;
public final class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();
    public net.minecraft.client.multiplayer.ClientLevel level = new net.minecraft.client.multiplayer.ClientLevel();
    public static Minecraft getInstance() { return INSTANCE; }
}
''',
    "net/minecraft/client/multiplayer/ClientLevel.java": r'''
package net.minecraft.client.multiplayer;
public final class ClientLevel {}
''',
    "net/minecraft/world/phys/Vec3.java": r'''
package net.minecraft.world.phys;
public final class Vec3 {
    public final double x, y, z;
    public Vec3(double x, double y, double z) { this.x=x; this.y=y; this.z=z; }
}
''',
    "net/minecraft/client/renderer/ShaderInstance.java": r'''
package net.minecraft.client.renderer;
import java.util.*;
public final class ShaderInstance {
    public final Map<String, Integer> samplers = new HashMap<>();
    public final Map<String, Uniform> uniforms = new HashMap<>();
    public Uniform safeGetUniform(String name) { return uniforms.computeIfAbsent(name, key -> new Uniform()); }
    public void setSampler(String name, int texture) { samplers.put(name, texture); }
    public static final class Uniform {
        public int[] ints; public float[] floats;
        public void set(int value) { ints = new int[]{value}; }
        public void set(int x, int z) { ints = new int[]{x,z}; }
        public void set(float x, float z) { floats = new float[]{x,z}; }
        public void set(float x, float y, float z) { floats = new float[]{x,y,z}; }
    }
}
''',
    PACKAGE + "/DhGroundMeshDh.java": r'''
package com.yourname.radaraddon.dhground.client;
final class DhGroundMeshDh {
    static boolean required = true;
    static boolean ownershipRequired() { return required; }
}
''',
    PACKAGE + "/DhGroundDhCoverage.java": r'''
package com.yourname.radaraddon.dhground.client;
final class DhGroundDhCoverage {
    static boolean frame, proof;
    static int[] rectangles = {0,0,16};
    static boolean hasFrame() { return frame; }
    static boolean ready() { return frame && proof; }
    static int count() { return rectangles.length / 3; }
    static int minX(int i) { return rectangles[3*i]; }
    static int minZ(int i) { return rectangles[3*i+1]; }
    static int width(int i) { return rectangles[3*i+2]; }
}
''',
    PACKAGE + "/DhGroundNearCoverage.java": r'''
package com.yourname.radaraddon.dhground.client;
final class DhGroundNearCoverage {
    static boolean valid = true;
    static int[] rectangles = new int[0];
    static boolean sample(net.minecraft.world.phys.Vec3 camera) { return valid; }
    static void bind(net.minecraft.client.renderer.ShaderInstance shader, net.minecraft.world.phys.Vec3 camera) {
        shader.safeGetUniform("FarNearOrigin").set(0f,0f,valid ? 0f : -1040f);
    }
    static int count() { return valid ? rectangles.length / 3 : 0; }
    static void copyRectangles(int[] target,int offset) { System.arraycopy(rectangles,0,target,offset,count()*3); }
    static String status() { return "fixture near coverage"; }
}
''',
    "org/lwjgl/BufferUtils.java": r'''
package org.lwjgl;
public final class BufferUtils {
    public static java.nio.IntBuffer createIntBuffer(int capacity) { return java.nio.IntBuffer.allocate(capacity); }
}
''',
    "org/lwjgl/opengl/Fixture.java": r'''
package org.lwjgl.opengl;
import java.util.*;
public final class Fixture {
    public static int active, cachedActive;
    public static final int[] textures = new int[16], samplers = new int[16], cachedTextures = new int[16];
    public static final Map<Integer,Integer> pixel = new HashMap<>();
    public static int pbo, uploads, nextUploadError, error, generated=800, width, height;
    public static int[] data;
    public static void resetBindings(boolean staleCache) {
        active=GL13.GL_TEXTURE0+3;
        cachedActive=staleCache ? GL13.GL_TEXTURE0+7 : active;
        for (int i=0;i<16;i++) {
            textures[i]=200+i; samplers[i]=300+i; cachedTextures[i]=staleCache ? 900+i : textures[i];
        }
        pixel.put(GL11.GL_UNPACK_ROW_LENGTH, 91); pixel.put(GL11.GL_UNPACK_SKIP_ROWS, 2);
        pixel.put(GL11.GL_UNPACK_SKIP_PIXELS, 3); pixel.put(GL11.GL_UNPACK_SWAP_BYTES, 1);
        pbo=451;
    }
}
''',
    "org/lwjgl/opengl/GL11.java": r'''
package org.lwjgl.opengl;
import java.nio.IntBuffer;
public final class GL11 {
    public static final int GL_MAX_TEXTURE_SIZE=1, GL_TEXTURE_BINDING_2D=2, GL_UNPACK_ROW_LENGTH=3,
        GL_UNPACK_SKIP_ROWS=4, GL_UNPACK_SKIP_PIXELS=5, GL_UNPACK_SWAP_BYTES=6, GL_TEXTURE_2D=7,
        GL_TEXTURE_MIN_FILTER=8, GL_TEXTURE_MAG_FILTER=9, GL_NEAREST=10, GL_TEXTURE_WRAP_S=11,
        GL_TEXTURE_WRAP_T=12, GL_INT=13, GL_NO_ERROR=0, GL_OUT_OF_MEMORY=0x0505;
    public static int glGetInteger(int key) {
        if(key==GL_MAX_TEXTURE_SIZE) return 4096;
        if(key==GL_TEXTURE_BINDING_2D) return Fixture.textures[Fixture.active-GL13.GL_TEXTURE0];
        if(key==GL13.GL_ACTIVE_TEXTURE) return Fixture.active;
        if(key==GL21.GL_PIXEL_UNPACK_BUFFER_BINDING) return Fixture.pbo;
        return Fixture.pixel.getOrDefault(key,0);
    }
    public static void glPixelStorei(int key,int value) { Fixture.pixel.put(key,value); }
    public static int glGenTextures() { return ++Fixture.generated; }
    public static void glBindTexture(int target,int value) { Fixture.textures[Fixture.active-GL13.GL_TEXTURE0]=value; }
    public static void glDeleteTextures(int value) {}
    public static void glTexParameteri(int target,int key,int value) {}
    public static int glGetError() { int result=Fixture.error; Fixture.error=0; return result; }
    public static void glTexImage2D(int target,int level,int internal,int width,int height,int border,int format,int type,IntBuffer data) {
        if(Fixture.pbo!=0 || Fixture.pixel.values().stream().anyMatch(value -> value!=0))
            throw new AssertionError("upload used caller pixel-unpack state");
        if(internal!=GL30.GL_RGBA32I || format!=GL30.GL_RGBA_INTEGER || type!=GL_INT)
            throw new AssertionError("atlas must stay signed integer RGBA32I");
        Fixture.uploads++;
        if(Fixture.nextUploadError!=0) {
            Fixture.error=Fixture.nextUploadError; Fixture.nextUploadError=0;
            return; // Native GL errors do not throw a Java exception.
        }
        Fixture.width=width; Fixture.height=height;
        Fixture.data=new int[data.remaining()]; data.duplicate().get(Fixture.data);
    }
}
''',
    "org/lwjgl/opengl/GL12.java": r'''
package org.lwjgl.opengl;
public final class GL12 { public static final int GL_CLAMP_TO_EDGE=20, GL_TEXTURE_MAX_LEVEL=21; }
''',
    "org/lwjgl/opengl/GL13.java": r'''
package org.lwjgl.opengl;
public final class GL13 {
    public static final int GL_ACTIVE_TEXTURE=30, GL_TEXTURE0=100;
    public static void glActiveTexture(int value) { Fixture.active=value; }
}
''',
    "org/lwjgl/opengl/GL15.java": r'''
package org.lwjgl.opengl;
public final class GL15 { public static void glBindBuffer(int target,int value) { Fixture.pbo=value; } }
''',
    "org/lwjgl/opengl/GL21.java": r'''
package org.lwjgl.opengl;
public final class GL21 { public static final int GL_PIXEL_UNPACK_BUFFER_BINDING=40, GL_PIXEL_UNPACK_BUFFER=41; }
''',
    "org/lwjgl/opengl/GL30.java": r'''
package org.lwjgl.opengl;
public final class GL30 {
    public static final int GL_RGBA32I=50, GL_RGBA_INTEGER=51;
    public static int glGetIntegeri(int key,int unit) { return Fixture.samplers[unit]; }
}
''',
    "org/lwjgl/opengl/GL33.java": r'''
package org.lwjgl.opengl;
public final class GL33 {
    public static final int GL_SAMPLER_BINDING=60;
    public static void glBindSampler(int unit,int value) { Fixture.samplers[unit]=value; }
}
''',
    "org/lwjgl/opengl/GL.java": r'''
package org.lwjgl.opengl;
public final class GL {
    public static final Capabilities CAPABILITIES = new Capabilities();
    public static Capabilities getCapabilities() { return CAPABILITIES; }
    public static final class Capabilities { public boolean OpenGL33=true; }
}
''',
    "com/mojang/blaze3d/platform/GlStateManager.java": r'''
package com.mojang.blaze3d.platform;
import org.lwjgl.opengl.*;
public final class GlStateManager {
    public static void _activeTexture(int value) {
        if(Fixture.cachedActive!=value) { Fixture.cachedActive=value; GL13.glActiveTexture(value); }
    }
    public static void _bindTexture(int value) {
        int index=Fixture.cachedActive-GL13.GL_TEXTURE0;
        if(Fixture.cachedTextures[index]!=value) { Fixture.cachedTextures[index]=value; GL11.glBindTexture(GL11.GL_TEXTURE_2D,value); }
    }
}
''',
    PACKAGE + "/TextureProbe.java": r'''
package com.yourname.radaraddon.dhground.client;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.*;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.*;

public final class TextureProbe {
    static int checks;
    static final ShaderInstance shader = new ShaderInstance();
    static final Vec3 camera = new Vec3(-17.25, 64.0, 29999999.75);

    static void check(boolean ok,String label) {
        checks++; if(!ok) throw new AssertionError(label);
    }
    static int levels() { return shader.safeGetUniform("FarDhCoverageLevels").ints[0]; }
    static void unpackRestored() {
        check(Fixture.pbo==451, "pixel unpack buffer restored");
        check(Fixture.pixel.get(GL11.GL_UNPACK_ROW_LENGTH)==91, "unpack row length restored");
        check(Fixture.pixel.get(GL11.GL_UNPACK_SKIP_ROWS)==2, "unpack skip rows restored");
        check(Fixture.pixel.get(GL11.GL_UNPACK_SKIP_PIXELS)==3, "unpack skip pixels restored");
        check(Fixture.pixel.get(GL11.GL_UNPACK_SWAP_BYTES)==1, "unpack endian state restored");
    }
    static boolean guardedBind(boolean staleCache) {
        Fixture.resetBindings(staleCache);
        int[] saved=new int[4];
        DhGroundDhCoverageTexture.saveBinding(saved);
        check(Fixture.active==GL13.GL_TEXTURE0+6 && Fixture.samplers[6]==0, "atlas unit selected with own texture sampler");
        boolean result;
        try {
            result=DhGroundDhCoverageTexture.bind(shader,camera);
            unpackRestored();
            check(Fixture.textures[6]==206, "upload restores caller texture before shader application");
            if(result) {
                // Simulate ShaderInstance.apply/clear mutating the texture cache.
                GlStateManager._activeTexture(GL13.GL_TEXTURE0+6);
                GlStateManager._bindTexture(shader.samplers.get("FarDhCoverage"));
                GlStateManager._activeTexture(GL13.GL_TEXTURE0+1);
            }
        } finally {
            DhGroundDhCoverageTexture.restoreBinding(saved);
        }
        check(Fixture.active==GL13.GL_TEXTURE0+3 && Fixture.cachedActive==Fixture.active, "active unit and cache restored");
        check(Fixture.textures[6]==206 && Fixture.cachedTextures[6]==206, "texture unit and cache restored");
        check(Fixture.samplers[6]==306, "sampler object restored");
        return result;
    }
    static void backgroundFirst() {
        Fixture.resetBindings(true);
        int[] saved=new int[4];
        DhGroundDhCoverageTexture.saveBinding(saved);
        try {
            Fixture.nextUploadError=GL11.GL_OUT_OF_MEMORY;
            check(!DhGroundDhCoverageTexture.bindBackground(shader), "background initial native upload error is contained");
            check(!shader.samplers.containsKey("FarDhCoverage"), "failed first allocation does not publish a texture");
            unpackRestored();
            check(DhGroundDhCoverageTexture.bindBackground(shader), "background first use succeeds");
            check(levels()==0, "background bypasses terrain ownership");
            check(shader.samplers.getOrDefault("FarDhCoverage",0)>0, "background assigns integer sampler before first terrain draw");
            check(Fixture.uploads==2 && Fixture.width==1 && Fixture.height==2, "background retries to create complete empty integer atlas");
            unpackRestored();
        } finally { DhGroundDhCoverageTexture.restoreBinding(saved); }
        check(Fixture.active==GL13.GL_TEXTURE0+3 && Fixture.cachedActive==Fixture.active, "background active state restored");
        check(Fixture.textures[6]==206 && Fixture.cachedTextures[6]==206 && Fixture.samplers[6]==306, "background unit state restored");
    }
    static void frameCases() {
        DhGroundMeshDh.required=true; DhGroundDhCoverage.frame=false; DhGroundDhCoverage.proof=false;
        int calls=Fixture.uploads;
        check(!guardedBind(false), "active DH without frame holds terrain");
        check(levels()==-1 && Fixture.uploads==calls, "missing frame never publishes or uploads coverage");
        DhGroundDhCoverage.frame=true;
        check(!guardedBind(true), "depth frame without ownership proof holds terrain");
        check(levels()==-1 && Fixture.uploads==calls, "depth alone does not authorize approximate terrain");

        DhGroundDhCoverage.proof=true;
        check(guardedBind(true), "valid opaque proof binds terrain atlas");
        check(levels()==1 && Fixture.uploads==calls+1, "real atlas published after upload");
        check(Arrays.equals(shader.safeGetUniform("FarDhCoverageCameraCell").ints,new int[]{-2,1874999}), "camera floor cell handles negative and large coordinates");
        check(Arrays.equals(shader.safeGetUniform("FarDhCoverageCameraFraction").floats,new float[]{14.75f,15.75f}), "camera fraction stays local and exact");
        check(guardedBind(false) && Fixture.uploads==calls+1, "unchanged owned set reuses uploaded texture");

        DhGroundMeshDh.required=false; DhGroundDhCoverage.frame=false; DhGroundDhCoverage.proof=false;
        check(guardedBind(false), "explicitly inactive DH allows terrain");
        check(levels()==0, "DH-off publishes no ownership");
    }
    static void errorRetry() {
        DhGroundMeshDh.required=true; DhGroundDhCoverage.frame=true; DhGroundDhCoverage.proof=true;
        DhGroundDhCoverage.rectangles=new int[]{-32,-32,32};
        Fixture.nextUploadError=GL11.GL_OUT_OF_MEMORY;
        int before=Fixture.uploads;
        check(!guardedBind(true), "native GL upload error holds terrain");
        check(levels()==-1 && Fixture.uploads==before+1, "GL error does not publish a known-coverage level");
        check(guardedBind(false), "same rectangle set retries after failed upload");
        check(levels()==1 && Fixture.uploads==before+2, "retry uploads before publishing again");
        check(guardedBind(false) && Fixture.uploads==before+2, "successful retry then caches normally");
    }
    static boolean covers(int worldChunkX,int worldChunkZ) {
        int[] p=Fixture.data;int stride=Fixture.width;
        for(int h=0;h<levels();h++) {
            int at=h*4, dx=worldChunkX-p[at], dz=worldChunkZ-p[at+1];
            if(dx<0||dz<0)continue;
            int x=dx>>p[at+2],z=dz>>p[at+2],meta=(stride+h)*4;
            if(x<p[meta]&&z<p[meta+1]&&p[((p[at+3]+z)*stride+x)*4]!=0)return true;
        }
        return false;
    }
    static void nearUnion() {
        DhGroundNearCoverage.valid=true;
        DhGroundNearCoverage.rectangles=new int[]{-496,0,16,384,0,16,512,0,16};
        DhGroundMeshDh.required=false;
        check(guardedBind(false), "vanilla-only coverage uses existing integer sampler");
        check(covers(-31,0)&&covers(24,0)&&covers(32,0)&&!covers(1,0), "near outer-ring rectangles are uploaded without inventing adjacent ownership");
        check(shader.safeGetUniform("FarNearOrigin").floats[2]==0f, "normal shared atlas disables old near bitmap");
        DhGroundMeshDh.required=true;DhGroundDhCoverage.frame=true;DhGroundDhCoverage.proof=true;
        DhGroundDhCoverage.rectangles=new int[]{0,0,64};
        check(guardedBind(false), "DH and vanilla ownership share one upload");
        check(covers(2,2)&&covers(-31,0)&&covers(32,0), "union preserves both independent owners");
        DhGroundNearCoverage.valid=false;
        check(guardedBind(false), "unknown vanilla coverage does not globally stop distant mesh");
        check(covers(2,2)&&!covers(32,0)&&shader.safeGetUniform("FarNearOrigin").floats[2]<0f,
              "unknown near state uses finite local hold and is not published as verified ownership");
        DhGroundDhCoverage.proof=false;
        check(!guardedBind(false)&&levels()==-1, "local near fallback cannot bypass unknown DH ownership");
        DhGroundNearCoverage.valid=true;DhGroundNearCoverage.rectangles=new int[0];DhGroundDhCoverage.proof=true;
    }
    static void actualDrawWrapper() {
        Fixture.resetBindings(false);
        // A shader pack may change the real active unit without updating the
        // game's cache. The first ShaderInstance sampler is unit zero.
        Fixture.cachedActive=GL13.GL_TEXTURE0;
        check(MeshWrapper.call(shader,camera)==5, "production draw wrapper synchronizes cache before the first shader sampler");
        check(Fixture.active==GL13.GL_TEXTURE0+3 && Fixture.cachedActive==Fixture.active,
              "production wrapper restores active unit after drawing");
        check(Fixture.textures[6]==206 && Fixture.cachedTextures[6]==206 && Fixture.samplers[6]==306,
              "production wrapper restores integer sampler state after drawing");
    }
    public static void main(String[] args) {
        backgroundFirst();
        frameCases();
        nearUnion();
        errorRetry();
        actualDrawWrapper();
        System.out.println("{\"checks\":"+checks+",\"passed\":"+checks+",\"failed\":0,\"upload_calls\":"+Fixture.uploads+"}");
    }
}
''',
}


def draw_wrapper_source(path):
    source = path.read_text()
    signature = "private static int drawTiers(ShaderInstance shader, Matrix4f camView, Matrix4f proj, Vec3 cam, boolean afterPack, boolean waterPass)"
    start = source.index(signature)
    body = source.index("{", start)
    nesting = 1
    end = body + 1
    while nesting:
        nesting += (source[end] == "{") - (source[end] == "}")
        end += 1
    method = source[start:end]
    return r'''
package com.yourname.radaraddon.dhground.client;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.*;
import com.mojang.blaze3d.platform.GlStateManager;
final class MeshWrapper {
    static final int[] TIER_OWNERSHIP_BINDING=new int[4];
    static final class Matrix4f {}
''' + method + r'''
    static int call(ShaderInstance shader,Vec3 camera) { return drawTiers(shader,null,null,camera,true,false); }
    private static int drawOwnedTiers(ShaderInstance shader,Matrix4f view,Matrix4f projection,Vec3 camera,boolean pack,boolean water) {
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._bindTexture(7777);
        if(Fixture.textures[0]!=7777) throw new AssertionError("first ShaderInstance sampler bound on wrong real texture unit");
        return 5;
    }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    files = [args.root / "src/main/java" / PACKAGE / name for name in
             ("DhGroundDhCoverageAtlas.java", "DhGroundDhCoverageTexture.java")]
    mesh = args.root / "src/main/java" / PACKAGE / "DhGroundMesh.java"
    with tempfile.TemporaryDirectory(prefix="farmesh-texture-") as work:
        work = Path(work)
        source_root = work / "src"
        for name, content in SOURCES.items():
            path = source_root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        for production in files:
            shutil.copy2(production, source_root / PACKAGE)
        (source_root / PACKAGE / "MeshWrapper.java").write_text(draw_wrapper_source(mesh))
        classes = work / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-d", str(classes), *map(str, sorted(source_root.rglob("*.java")))], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes), PACKAGE.replace("/", ".") + ".TextureProbe"],
                                text=True, capture_output=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        report = json.loads(result.stdout)
        report["scope"] = "actual_Atlas_and_Texture_plus_extracted_draw_wrapper_Java17_language_target_on_JDK21_with_stateful_GL_and_MC_API_fixtures"
        report["production_sha256"] = {path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in [*files, mesh]}
        formatted = json.dumps(report, indent=2)
        if args.report:
            args.report.write_text(formatted + "\n")
        print(formatted)


if __name__ == "__main__":
    main()
