package com.yourname.radaraddon.dhground.client.cloud;

import java.io.IOException;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import static org.lwjgl.opengl.GL43C.*;

/** On-demand camera-ray prefixes for transparent effects, never a mean-depth cloud mask. */
public final class CloudPrefixVolume {
 private static final CloudPixelUnpack UNPACK=new CloudPixelUnpack();
    private static final int SLICES = 64;
    private static final Matrix4f inverseProjection = new Matrix4f();
    private static CloudProgram program;
    private static int texture, width, height, scene;
    private static boolean requested, ready;
    private static float reach;
    private CloudPrefixVolume() {}
    public static boolean supported() { return com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread() && GL.getCapabilities().OpenGL43; }
    public static void request(double distance) {
        if (!Double.isFinite(distance) || distance < 0) return;
        requested = true; reach = Math.max(reach, (float)Math.min(14000, Math.max(32, distance)));
    }
    static boolean needsDispatch() { return requested && supported(); }
    static void beginFrame() { ready = false; requested = false; reach = 32; }
    static CloudProgram prepare(int screenWidth, int screenHeight) throws IOException {
        if (!needsDispatch()) return null;
        if (program == null) program = new CloudProgram("prefix.comp", true);
        double scale = Math.min(160.0 / screenWidth, 90.0 / screenHeight);
        int w = Math.max(16, (int)Math.ceil(screenWidth * scale));
        int h = Math.max(8, (int)Math.ceil(screenHeight * scale));
        if (texture == 0) texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, texture);
        if (width != w || height != h) {
            width = w; height = h;
            UNPACK.begin();try{glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, width, height * SLICES, 0, GL_RGBA, GL_FLOAT, (ByteBuffer)null);}finally{UNPACK.restore();}
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        }
        return program;
    }
    static void dispatch(Matrix4f inverse, int sceneDepth) {
        int name=glGetIntegeri(GL_IMAGE_BINDING_NAME,0), level=glGetIntegeri(GL_IMAGE_BINDING_LEVEL,0);
        int layered=glGetIntegeri(GL_IMAGE_BINDING_LAYERED,0), layer=glGetIntegeri(GL_IMAGE_BINDING_LAYER,0);
        int access=glGetIntegeri(GL_IMAGE_BINDING_ACCESS,0), format=glGetIntegeri(GL_IMAGE_BINDING_FORMAT,0);
        try {
            program.intPair("PrefixSize",width,height);
            program.scalar("PrefixReach",reach);
            glBindImageTexture(0,texture,0,false,0,GL_WRITE_ONLY,GL_RGBA16F);
            glDispatchCompute((width+7)/8,(height+7)/8,1);
            glMemoryBarrier(GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
            inverseProjection.set(inverse); scene=sceneDepth; ready=true;
        } finally {
            glBindImageTexture(0,name,level,layered!=0,layer,access,format==0?GL_RGBA8:format);
        }
    }
    public static void bind(ShaderInstance shader) {
        shader.safeGetUniform("CloudPrefixReady").set(ready ? 1 : 0);
        shader.setSampler("CloudPrefix",ready ? texture : 0);
        shader.setSampler("CloudSceneDepth",ready ? scene : 0);
        shader.safeGetUniform("CloudPrefixSize").set((float)width,(float)height);
        shader.safeGetUniform("CloudPrefixRange").set(reach);
        shader.safeGetUniform("CloudInverseProjection").set(inverseProjection);
    }
    static void bind(CloudProgram shader) {
        glActiveTexture(GL_TEXTURE3);glBindTexture(GL_TEXTURE_2D,ready?texture:0);
        shader.integer("CloudPrefix",3);shader.integer("CloudSceneDepth",0);
        shader.integer("CloudPrefixReady",ready?1:0);shader.pair("CloudPrefixSize",width,height);
        shader.scalar("CloudPrefixRange",reach);shader.matrix("CloudInverseProjection",inverseProjection);
    }
    static void release() {
        if(program!=null)program.close();program=null;
        if(texture!=0)glDeleteTextures(texture);
        texture=width=height=scene=0;ready=requested=false;
    }
}
