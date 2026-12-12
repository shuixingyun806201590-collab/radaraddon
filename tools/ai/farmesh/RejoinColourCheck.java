package com.yourname.radaraddon.dhground.client;

import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30.*;

/** Standalone hidden-context regression. Force a recycled texture name across two worlds. */
public final class RejoinColourCheck {
    private static void texture(int id) {
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
    }
    private static void paint(int target, float green) {
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new AssertionError("incomplete");
        glClearColor(0, green, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
    }
    private static int green(int target) {
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        var pixel = org.lwjgl.BufferUtils.createByteBuffer(4);
        glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
        return pixel.get(1) & 255;
    }
    public static void main(String[] args) {
        if (!glfwInit()) throw new AssertionError("GLFW unavailable");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(16, 16, "FarMesh check", 0, 0);
        if (window == 0) throw new AssertionError("No context");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            int id = glGenTextures(), mesh = glGenFramebuffers(), main = glGenFramebuffers();
            texture(id);
            glBindFramebuffer(GL_FRAMEBUFFER, mesh);
            FarMeshColourTarget.attach(id);
            paint(mesh, 1);
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glDeleteTextures(id);
            texture(id);
            glBindFramebuffer(GL_FRAMEBUFFER, main);
            FarMeshColourTarget.attach(id);
            paint(main, 0);
            paint(mesh, 1);
            int before = green(main);
            glBindFramebuffer(GL_FRAMEBUFFER, mesh);
            FarMeshColourTarget.attach(id);
            paint(mesh, 1);
            int after = green(main);
            System.out.println(glGetString(GL_RENDERER)+" main green before="+before+" after="+after);
            if (before != 0 || after != 255) throw new AssertionError("unexpected colour result");
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
