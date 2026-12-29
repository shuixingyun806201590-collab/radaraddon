package com.yourname.radaraddon.dhground.client.cloud;

import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL33C.*;

/** Exact restoration keeps Minecraft's cached GL state valid. Render thread only. */
final class CloudGlState {
    // Reused native storage avoids the JNI heap-array copy on every capture/composite.
    private final IntBuffer viewport = BufferUtils.createIntBuffer(4);
    private final IntBuffer[] colorMasks = {BufferUtils.createIntBuffer(4), BufferUtils.createIntBuffer(4)};
    private final int[] textures2 = new int[10], textures3 = new int[10], samplers = new int[10];
    private int read, draw, program, vao, active, srcRgb, dstRgb, srcAlpha, dstAlpha, equationRgb, equationAlpha;
    private boolean depth, blend, cull, scissor, depthWrite, stencil;

    void save() {
        read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        program = glGetInteger(GL_CURRENT_PROGRAM);
        vao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        active = glGetInteger(GL_ACTIVE_TEXTURE);
        glGetIntegerv(GL_VIEWPORT, viewport);
        depth = glIsEnabled(GL_DEPTH_TEST);
        blend = glIsEnabled(GL_BLEND);
        cull = glIsEnabled(GL_CULL_FACE);
        scissor = glIsEnabled(GL_SCISSOR_TEST);
        stencil = glIsEnabled(GL_STENCIL_TEST);
        if (stencil) glDisable(GL_STENCIL_TEST);
        // The cloud color and history metadata are separate draw buffers. Other
        // attachments can have their own masks even when our FBO does not use them.
        for (int i = 0; i < colorMasks.length; i++) {
            IntBuffer mask = colorMasks[i];
            glGetIntegeri_v(GL_COLOR_WRITEMASK, i, mask);
            if (!allChannels(mask)) glColorMaski(i, true, true, true, true);
        }
        depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        srcRgb = glGetInteger(GL_BLEND_SRC_RGB); dstRgb = glGetInteger(GL_BLEND_DST_RGB);
        srcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA); dstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
        equationRgb = glGetInteger(GL_BLEND_EQUATION_RGB); equationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        for (int i = 0; i < textures2.length; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            samplers[i] = glGetInteger(GL_SAMPLER_BINDING);
            glBindSampler(i, 0);
            textures2[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
            textures3[i] = glGetInteger(GL_TEXTURE_BINDING_3D);
        }
    }
    void restore() {
        for (int i = 0; i < textures2.length; i++) {
            glActiveTexture(GL_TEXTURE0 + i);
            glBindSampler(i, samplers[i]);
            glBindTexture(GL_TEXTURE_2D, textures2[i]); glBindTexture(GL_TEXTURE_3D, textures3[i]);
        }
        glActiveTexture(active);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
        glUseProgram(program); glBindVertexArray(vao);
        glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        glBlendEquationSeparate(equationRgb, equationAlpha);
        set(GL_DEPTH_TEST, depth); set(GL_BLEND, blend); set(GL_CULL_FACE, cull); set(GL_SCISSOR_TEST, scissor);
        if (stencil) glEnable(GL_STENCIL_TEST);
        for (int i = 0; i < colorMasks.length; i++) {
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
