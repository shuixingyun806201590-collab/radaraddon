package com.yourname.radaraddon.dhground.client.cloud;

import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Standalone GLFW test. No Minecraft classes needed. */
public final class CloudDepthCheck {
    private static int target(int image, int format, int data, int type) {
        glBindTexture(GL_TEXTURE_2D, image);
        glTexImage2D(GL_TEXTURE_2D, 0, format, 16, 16, 0, data, type, 0L);
        int fb = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fb);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, image, 0);
        glDrawBuffer(GL_NONE);
        glReadBuffer(GL_NONE);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new AssertionError("Incomplete test framebuffer");
        return fb;
    }

    public static void main(String[] args) {
        if (!glfwInit()) throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE, 0);
        long window = glfwCreateWindow(32, 32, "depth", 0, 0);
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        System.out.println(glGetString(GL_RENDERER));
        CloudDepthBlit blit = new CloudDepthBlit();
        CloudPixelUnpack unpack = new CloudPixelUnpack();
        int tex = glGenTextures();
        int dst = target(tex, GL_DEPTH_COMPONENT24, GL_DEPTH_COMPONENT, GL_FLOAT);
        for (int mode : new int[]{GL_DEPTH24_STENCIL8, GL_DEPTH_COMPONENT32F, GL_DEPTH32F_STENCIL8, GL_DEPTH_COMPONENT24}) {
            boolean packed = mode == GL_DEPTH24_STENCIL8 || mode == GL_DEPTH32F_STENCIL8;
            int srcTex = glGenTextures();
            int src = target(srcTex, mode, packed ? GL_DEPTH_STENCIL : GL_DEPTH_COMPONENT, !packed ? GL_FLOAT :
                    mode == GL_DEPTH24_STENCIL8 ? GL_UNSIGNED_INT_24_8 : GL_FLOAT_32_UNSIGNED_INT_24_8_REV);
            for (float value : new float[]{.25f,.75f}) {
                glBindFramebuffer(GL_FRAMEBUFFER, src);
                glClearDepth(value);
                glClear(GL_DEPTH_BUFFER_BIT);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
                glEnable(GL_SCISSOR_TEST);
                glScissor(0,0,1,1);
                blit.copy(src, dst, tex, 16, 16, unpack);
                if (!glIsEnabled(GL_SCISSOR_TEST) || glGetInteger(GL_TEXTURE_BINDING_2D) != srcTex ||
                        glGetInteger(GL_READ_FRAMEBUFFER_BINDING) != 0 || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != src)
                    throw new AssertionError("State leaked");
                glDisable(GL_SCISSOR_TEST);
                glBindFramebuffer(GL_READ_FRAMEBUFFER,dst);
                float[] depth = new float[1];
                glReadPixels(12,12,1,1,GL_DEPTH_COMPONENT, GL_FLOAT, depth);
                int err = glGetError();
                if (Math.abs(depth[0] - value) > .00001f || err != 0)
                    throw new AssertionError("format=" + mode + " read=" + depth[0] + " error=" + err);
            }
        }
        glfwDestroyWindow(window);
        glfwTerminate();
        System.out.println("PASS 4 formats x 2 snapshots");
    }
}
