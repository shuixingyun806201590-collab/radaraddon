package com.yourname.radaraddon.dhground.client.cloud;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL40C.*;

/** Hidden GL context, no Forge startup. Compare foreign bindings before and after each cloud pass. */
public final class CloudStateCheck {
    private static final CloudGlState STATE = new CloudGlState();
    private static final int DEPTH = 1 | 2 | 64, VOLUME = 16 | 32, CLOUD = DEPTH | 4 | 8 | 128 | 256 | 512;
    private static int cases;

    private static void check(boolean ok, String key) {
        if (!ok) throw new AssertionError(key);
    }

    private static List<Integer> snapshot() {
        List<Integer> values = new ArrayList<>();
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        values.add(active);
        for (int i = 0; i < 14; ++i) {
            glActiveTexture(GL_TEXTURE0 + i);
            values.add(glGetInteger(GL_TEXTURE_BINDING_2D));
            values.add(glGetInteger(GL_TEXTURE_BINDING_3D));
            values.add(glGetInteger(GL_SAMPLER_BINDING));
        }
        glActiveTexture(active);
        for (int key : new int[]{GL_READ_FRAMEBUFFER_BINDING, GL_DRAW_FRAMEBUFFER_BINDING, GL_VERTEX_ARRAY_BINDING,
                GL_CURRENT_PROGRAM, GL_SCISSOR_TEST, GL_DEPTH_TEST, GL_DEPTH_WRITEMASK, GL_CULL_FACE,
                GL_STENCIL_TEST, GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH}) values.add(glGetInteger(key));
        int[] data = new int[4];
        glGetIntegerv(GL_VIEWPORT, data);
        for (int v : data) values.add(v);
        for (int i = 0; i < 3; i++) {
            glGetIntegeri_v(GL_COLOR_WRITEMASK, i, data);
            for (int v : data) values.add(v);
            values.add(glIsEnabledi(GL_BLEND, i) ? 1 : 0);
            for (int key : new int[]{GL_BLEND_SRC_RGB, GL_BLEND_DST_RGB, GL_BLEND_SRC_ALPHA,
                    GL_BLEND_DST_ALPHA, GL_BLEND_EQUATION_RGB, GL_BLEND_EQUATION_ALPHA})
                values.add(GL.getCapabilities().OpenGL40 ? glGetIntegeri(key, i) : glGetInteger(key));
        }
        check(glGetError() == GL_NO_ERROR, "GL error");
        return values;
    }

    private static void run(String name, int two, int three, int outputs, boolean history, boolean composite) {
        List<Integer> before = snapshot();
        if (outputs < 0) STATE.saveTextures(two, three, false);
        else STATE.save(two, three, outputs, composite);
        try {
            if (history) { STATE.saveHistory(); two |= VOLUME; }
            for (int i = 0; i < 10; ++i) {
                glActiveTexture(GL_TEXTURE0 + i);
                boolean sampled = outputs >= 0 && ((two | three) & 1 << i) != 0;
                check(glGetInteger(GL_SAMPLER_BINDING) == (sampled ? 0 : before.get(3 * i + 3)), name + " sampler " + i);
                if ((two & 1 << i) != 0) glBindTexture(GL_TEXTURE_2D, 0);
                if ((three & 1 << i) != 0) glBindTexture(GL_TEXTURE_3D, 0);
            }
            if (outputs > 0) {
                for (int i = 0; i < outputs; i++) check(!glIsEnabledi(GL_BLEND, i), name + " MRT");
                glBindFramebuffer(GL_FRAMEBUFFER, 0);
                glViewport(0, 0, 16, 16);
                glDisable(GL_SCISSOR_TEST); glDisable(GL_DEPTH_TEST); glDepthMask(false);
                glDisable(GL_CULL_FACE); glBindVertexArray(0);
                if (composite) CloudGlState.composite();
            }
            if (history) throw new IllegalStateException("injected");
        } catch (IllegalStateException ex) {
            if (!"injected".equals(ex.getMessage())) throw ex;
        } finally {
            if (outputs < 0) STATE.restoreTextures(); else STATE.restore();
        }
        check(before.equals(snapshot()), name + " state leaked");
        cases++;
    }

    private static void resize() throws ReflectiveOperationException {
        System.setProperty("radar.clouds.fixedGrid", "true");
        var resize = CumulusRenderer.class.getDeclaredMethod("resize", int.class, int.class);
        var release = CumulusRenderer.class.getDeclaredMethod("releaseTargets");
        resize.setAccessible(true);
        release.setAccessible(true);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 31);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 8);
        for (int size : new int[]{32, 47}) {
            List<Integer> before = snapshot();
            STATE.save(CLOUD, VOLUME, 2, true);
            try { resize.invoke(null, size, size); }
            finally { STATE.restore(); }
            check(before.equals(snapshot()), "resize " + size);
            cases++;
        }
        release.invoke(null);
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        check(glfwInit(), "GLFW");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        long window = glfwCreateWindow(16, 16, "cloud state", 0, 0);
        check(window != 0, "context");
        try {
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            glBindVertexArray(glGenVertexArrays());
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, glGenFramebuffers());
            glBindFramebuffer(GL_READ_FRAMEBUFFER, glGenFramebuffers());
            glViewport(2, 3, 7, 9);
            glEnable(GL_DEPTH_TEST); glEnable(GL_CULL_FACE); glEnable(GL_SCISSOR_TEST); glEnable(GL_STENCIL_TEST);
            glColorMaski(0, false, true, false, true);
            glColorMaski(1, true, false, true, false);
            glEnablei(GL_BLEND, 1); glEnablei(GL_BLEND, 2);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ZERO, GL_ONE, GL_ZERO);
            glBlendEquationSeparate(GL_FUNC_SUBTRACT, GL_FUNC_REVERSE_SUBTRACT);
            if (GL.getCapabilities().OpenGL40) glBlendFunci(1, GL_ONE, GL_ONE);
            for (int i = 0; i < 14; ++i) {
                glActiveTexture(GL_TEXTURE0 + i);
                glBindTexture(GL_TEXTURE_2D, glGenTextures());
                glBindTexture(GL_TEXTURE_3D, glGenTextures());
            }
            for (boolean foreign : new boolean[]{false, true}) {
                if (foreign) for (int i = 0; i < 14; i++) glBindSampler(i, glGenSamplers());
                resize();
                run("noise", 0, 4 | 32, -1, false, false);
                run("refresh", CLOUD, VOLUME, 2, false, true);
                run("resolve failure", CLOUD, VOLUME, 2, true, true);
                run("water", CLOUD, VOLUME, 1, false, true);
                run("prefix", DEPTH | 256 | 512, VOLUME, 0, false, false);
                run("lightning", DEPTH | 8, 0, 1, false, true);
                run("ship rain", DEPTH | 8 | 128 | 256 | 512, VOLUME, 1, false, true);
                run("film", 1, 0, 1, false, false);
            }
            System.out.println("PASS " + cases + " cloud GL state scopes on " + glGetString(GL_RENDERER));
        } finally { glfwDestroyWindow(window); glfwTerminate(); }
    }
}
