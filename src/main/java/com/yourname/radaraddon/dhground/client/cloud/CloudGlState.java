package com.yourname.radaraddon.dhground.client.cloud;

import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40C;
import static org.lwjgl.opengl.GL33C.*;

/** Exact restoration keeps Minecraft's cached GL state valid. Render thread only. */
final class CloudGlState {
    // Reused native storage avoids the JNI heap-array copy on every capture/composite.
    private final IntBuffer viewport = BufferUtils.createIntBuffer(4);
    private final IntBuffer[] colorMasks = {BufferUtils.createIntBuffer(4), BufferUtils.createIntBuffer(4)};
    private final int[] textures2 = new int[10], textures3 = new int[10], samplers = new int[10];
    private int units2, units3, outputs;
    private int read, draw, program, vao, active, srcRgb, dstRgb, srcAlpha, dstAlpha, equationRgb, equationAlpha;
    private boolean depth, cull, scissor, depthWrite, stencil, blended;
    private final boolean[] blend = new boolean[2];

    // A unit can serve different targets in consecutive passes. Raw GL is
    // authoritative here: a shader pack can bypass Minecraft's binding cache.
    void saveTextures(int mask2, int mask3, boolean sampling) {
        active = glGetInteger(GL_ACTIVE_TEXTURE);
        units2 = mask2;
        units3 = mask3;
        for (int bits = mask2 | mask3; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            glActiveTexture(GL_TEXTURE0 + i);
            samplers[i] = sampling ? glGetInteger(GL_SAMPLER_BINDING) : 0;
            if (samplers[i] != 0) glBindSampler(i, 0);
            if ((mask2 & 1 << i) != 0) textures2[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            if ((mask3 & 1 << i) != 0) textures3[i] = glGetInteger(GL_TEXTURE_BINDING_3D);
        }
    }

    // Only temporal resolve reuses the two already saved volume samplers for 2D history.
    void saveHistory() {
        for (int i = 4; i <= 5; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            textures2[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            units2 |= 1 << i;
        }
    }

    void restoreTextures() {
        for (int bits = units2 | units3; bits != 0; bits &= bits - 1) {
            int i = Integer.numberOfTrailingZeros(bits);
            glActiveTexture(GL_TEXTURE0 + i);
            if (samplers[i] != 0) glBindSampler(i, samplers[i]);
            if ((units2 & 1 << i) != 0) glBindTexture(GL_TEXTURE_2D, textures2[i]);
            if ((units3 & 1 << i) != 0) glBindTexture(GL_TEXTURE_3D, textures3[i]);
        }
        glActiveTexture(active);
    }

    void save(int mask2, int mask3, int colorOutputs, boolean composite) {
        saveTextures(mask2, mask3, true);
        program = glGetInteger(GL_CURRENT_PROGRAM);
        outputs = colorOutputs;
        if (outputs == 0) return; // compute-only prefix
        read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        glGetIntegerv(GL_VIEWPORT, viewport);
        depth = glIsEnabled(GL_DEPTH_TEST);
        blended = composite;
        cull = glIsEnabled(GL_CULL_FACE);
        scissor = glIsEnabled(GL_SCISSOR_TEST);
        stencil = glIsEnabled(GL_STENCIL_TEST);
        if (stencil) glDisable(GL_STENCIL_TEST);
        // The cloud color and history metadata are separate draw buffers. Other
        // attachments can have their own masks even when our FBO does not use them.
        for (int i = 0; i < outputs; i++) {
            blend[i] = glIsEnabledi(GL_BLEND, i);
            if (blend[i]) glDisablei(GL_BLEND, i);
            IntBuffer mask = colorMasks[i];
            glGetIntegeri_v(GL_COLOR_WRITEMASK, i, mask);
            if (!allChannels(mask)) glColorMaski(i, true, true, true, true);
        }
        depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        if (!blended) return;
        srcRgb = glGetInteger(GL_BLEND_SRC_RGB); dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA); dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB); equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    }

    static void composite() {
        glEnablei(GL_BLEND, 0);
        blend(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE, GL_FUNC_ADD, GL_FUNC_ADD);
    }

    private static void blend(int src, int dst, int srcA, int dstA, int rgb, int alpha) {
        var caps = GL.getCapabilities();
        if (caps.OpenGL40) {
            GL40C.glBlendFuncSeparatei(0, src, dst, srcA, dstA);
            GL40C.glBlendEquationSeparatei(0, rgb, alpha);
        } else if (caps.GL_ARB_draw_buffers_blend) {
            ARBDrawBuffersBlend.glBlendFuncSeparateiARB(0, src, dst, srcA, dstA);
            ARBDrawBuffersBlend.glBlendEquationSeparateiARB(0, rgb, alpha);
        } else {
            glBlendFuncSeparate(src, dst, srcA, dstA);
            glBlendEquationSeparate(rgb, alpha);
        }
    }
    void restore() {
        restoreTextures();
        glUseProgram(program);
        if (outputs == 0) return;
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
        glBindVertexArray(vao);
        if (blended) blend(srcRgb, dstRgb, srcAlpha, dstAlpha, equationRgb, equationAlpha);
        set(GL_DEPTH_TEST, depth); set(GL_CULL_FACE, cull); set(GL_SCISSOR_TEST, scissor);
        if (stencil) glEnable(GL_STENCIL_TEST);
        for (int i = 0; i < outputs; i++) {
            if (blend[i]) glEnablei(GL_BLEND, i); else glDisablei(GL_BLEND, i);
            IntBuffer mask = colorMasks[i];
            if (!allChannels(mask)) glColorMaski(i, mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
        }
        glDepthMask(depthWrite);
    }
    private static boolean allChannels(IntBuffer mask) {
        return mask.get(0) != 0 && mask.get(1) != 0 && mask.get(2) != 0 && mask.get(3) != 0;
    }
    private static void set(int capability, boolean enabled) {
        if (enabled) glEnable(capability); else glDisable(capability);
    }
}
