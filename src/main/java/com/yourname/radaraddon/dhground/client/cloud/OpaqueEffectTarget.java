package com.yourname.radaraddon.dhground.client.cloud;

import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL33C.*;

/** One private depth attachment. Share the resolved scene colour, never the scene depth. */
public final class OpaqueEffectTarget {
    private final CloudDepthBlit blit = new CloudDepthBlit();
    private final CloudPixelUnpack unpack = new CloudPixelUnpack();
    private int framebuffer, depth, source, color, width, height;
    private int previous = -1;

    public void capture(int mainFbo, int colorTexture, int w, int h) {
        if (previous != -1) throw new IllegalStateException("Nested effect capture");
        source = 0;
        if (mainFbo <= 0 || colorTexture <= 0 || w <= 0 || h <= 0) return;
        if (framebuffer == 0 || color != colorTexture || width != w || height != h) {
            release();
            int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
            try {
                depth = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, depth);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                unpack.begin();
                try {
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0,
                            GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, (ByteBuffer)null);
                } finally {
                    unpack.restore();
                }
                framebuffer = glGenFramebuffers();
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTexture, 0);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
                if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                    throw new IllegalStateException("Incomplete opaque effect target");
                color = colorTexture;
                width = w;
                height = h;
            } finally {
                glBindTexture(GL_TEXTURE_2D, texture);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            }
        } else {
            // A recreated target may reuse the exact same names and dimensions.
            int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
                glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTexture, 0);
            } finally {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            }
            blit.invalidateSource();
        }
        blit.copy(mainFbo, framebuffer, depth, w, h, unpack);
        source = mainFbo;
    }

    public boolean begin(int mainFbo, int colorTexture, int w, int h) {
        if (previous != -1 || source == 0 || source != mainFbo || color != colorTexture
                || w != width || h != height) return false;
        previous = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        return true;
    }

    public void end() {
        if (previous == -1) return;
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previous);
        previous = -1;
    }

    public void release() {
        end();
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (depth != 0) glDeleteTextures(depth);
        framebuffer = depth = source = color = width = height = 0;
        blit.reset();
    }
}
