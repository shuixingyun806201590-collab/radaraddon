package com.yourname.radaraddon.dhground.client;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;

/**
 * MC's blend and colour-mask cache broadcasts to ALL indices, even while
 * drawing to a single attachment. Restore the pack's indexed state last.
 * Once per non-empty pass, never per tile. Bound by GL_MAX_DRAW_BUFFERS.
 * Draw-buffer routing belongs to each FBO and is never changed on the caller.
 */
public final class DhGroundPackChannels {
    private final ByteBuffer mask = BufferUtils.createByteBuffer(4);
    private int[] slots;
    private int api;

    public void save() {
        if (slots == null) {
            slots = new int[7 * GL11.glGetInteger(GL20.GL_MAX_DRAW_BUFFERS)];
            var caps = GL.getCapabilities();
            api = caps.OpenGL40 ? 1 : caps.GL_ARB_draw_buffers_blend ? 2 : 0;
        }
        for (int p = 0, i = 0; p < slots.length; p += 7, i++) {
            GL30.glGetBooleani_v(GL11.GL_COLOR_WRITEMASK, i, mask);
            slots[p] = mask.get(0) | mask.get(1) << 1 | mask.get(2) << 2 | mask.get(3) << 3
                    | (GL30.glIsEnabledi(GL11.GL_BLEND, i) ? 16 : 0);
            if (api == 0 && i > 0) continue;
            slots[p+1] = read(GL14.GL_BLEND_SRC_RGB, i);
            slots[p+2] = read(GL14.GL_BLEND_DST_RGB, i);
            slots[p+3] = read(GL14.GL_BLEND_SRC_ALPHA, i);
            slots[p+4] = read(GL14.GL_BLEND_DST_ALPHA, i);
            slots[p+5] = read(GL20.GL_BLEND_EQUATION_RGB, i);
            slots[p+6] = read(GL20.GL_BLEND_EQUATION_ALPHA, i);
        }
    }

    private int read(int key, int i) {
        return api == 0 ? GL11.glGetInteger(key) : GL30.glGetIntegeri(key, i);
    }

    public void restore() {
        for (int p = 0, i = 0; p < slots.length; p += 7, i++) {
            int bits = slots[p];
            GL30.glColorMaski(i, (bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0);
            if ((bits & 16) != 0) GL30.glEnablei(GL11.GL_BLEND, i);
            else GL30.glDisablei(GL11.GL_BLEND, i);
            if (api == 1) {
                GL40.glBlendFuncSeparatei(i, slots[p+1], slots[p+2], slots[p+3], slots[p+4]);
                GL40.glBlendEquationSeparatei(i, slots[p+5], slots[p+6]);
            } else if (api == 2) {
                ARBDrawBuffersBlend.glBlendFuncSeparateiARB(i, slots[p+1], slots[p+2], slots[p+3], slots[p+4]);
                ARBDrawBuffersBlend.glBlendEquationSeparateiARB(i, slots[p+5], slots[p+6]);
            } else if (i == 0) {
                GL14.glBlendFuncSeparate(slots[1], slots[2], slots[3], slots[4]);
                GL20.glBlendEquationSeparate(slots[5], slots[6]);
            }
        }
    }
}
