package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.client.perf.ClientVisualBudget;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30.*;

public final class ClientStallCheck {
    public static void main(String[] args) {
        int[] deferred = {0, 0, 0};
        for (int tier=0; tier<=2; tier++) for (int id=0; id<64; id++) {
            int skipped = 0;
            for (int tick=0; tick<16; tick++) {
                assert !ClientVisualBudget.defer(tier, id, tick, 576, 0);
                assert !ClientVisualBudget.defer(tier, id, tick, 4096, .001);
                if (ClientVisualBudget.defer(tier, id, tick, 4096, 0)) skipped++;
            }
            assert skipped == (tier==0 ? 0 : tier==1 ? 8 : 12);
            deferred[tier] += skipped;
        }
        if (!glfwInit()) throw new AssertionError();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(16, 16, "upload check", 0, 0);
        if (window == 0) throw new AssertionError();
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBufferData(GL_ARRAY_BUFFER, 16L, GL_STATIC_DRAW);
            assert FarObjectUploadErrors.drain() == GL_INVALID_OPERATION;
            int buffer = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, 16L, GL_STATIC_DRAW);
            assert glGetError() == GL_NO_ERROR;
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            assert FarObjectUploadErrors.drain() == GL_NO_ERROR;
            glBufferData(GL_ARRAY_BUFFER, 16L, GL_STATIC_DRAW);
            assert glGetError() == GL_INVALID_OPERATION;
            glDeleteBuffers(buffer);
            System.out.println("PASS GL pre-existing vs local 1282, deferred "+java.util.Arrays.toString(deferred));
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
