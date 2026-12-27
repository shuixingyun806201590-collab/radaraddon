package com.yourname.radaraddon.client.perf;

import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL45.*;

/** Real sync objects, deterministic completion before the next page. */
public final class QuadPageCheck {
    public static void main(String[] args) {
        if (!glfwInit()) throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE, 0);
        long window = glfwCreateWindow(32, 32, "page", 0, 0);
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        ByteBuffer data = ByteBuffer.allocateDirect(4032);
        ByteBuffer mapped = ByteBuffer.allocateDirect(4*4096);
        QuadStreamRange range = new QuadStreamRange(0, 4096);
        for (int i=0; i<12; i++) {
            int base = range.append(mapped, data, 16, null, 4, data.remaining());
            if (base != (i%4)*256 || range.fenceCount != i/2) throw new AssertionError("page=" + i);
            glFinish();
        }
        range.deleteFences();
        if (glGetError() != GL_NO_ERROR) throw new AssertionError("double delete");
        glfwDestroyWindow(window);
        glfwTerminate();
        UploadBackoff.resetContext();
        if (UploadBackoff.preferMapped(128)) throw new AssertionError();
        UploadBackoff.observe(4096, false, 3_000_000L, System.nanoTime());
        if (!UploadBackoff.preferMapped(128)) throw new AssertionError();
        UploadBackoff.mappedResult(128,false,0,System.nanoTime());
        if (UploadBackoff.preferMapped(128)) throw new AssertionError();
        System.out.println("PASS 12 pages 5 fences, tiny upload recovery");
    }
}
