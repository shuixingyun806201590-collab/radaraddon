package com.yourname.radaraddon.dhground.client.cloud;

import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL33C.*;

/** Two scene snapshots share one FBO. Match the real attachment, including
 * Forge stencil and float depth. Never sample a texture attached for drawing. */
final class CloudDepthBlit {
    private int source, object, type, format = GL_DEPTH_COMPONENT24;

    void invalidateSource() { source = object = type = 0; }

    void reset() {
        invalidateSource();
        format = GL_DEPTH_COMPONENT24;
    }

    void copy(int src, int dst, int image, int width, int height, CloudPixelUnpack unpack) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        try {
            if (scissor) glDisable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, src);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, dst);
            int id = attachment(GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            int kind = attachment(GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
            if (src != source || id != object || kind != type) {
                int bits = attachment(GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE);
                boolean floating = attachment(GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE) == GL_FLOAT;
                boolean packed = attachment(GL_FRAMEBUFFER_ATTACHMENT_STENCIL_SIZE) > 0;
                int required = packed ? (floating ? GL_DEPTH32F_STENCIL8 : GL_DEPTH24_STENCIL8)
                        : floating ? GL_DEPTH_COMPONENT32F : bits == 32 ? GL_DEPTH_COMPONENT32
                        : bits == 16 ? GL_DEPTH_COMPONENT16 : GL_DEPTH_COMPONENT24;
                if (bits == 0) throw new IllegalStateException("Cloud source has no depth");
                if (format != required) {
                    int old = glGetInteger(GL_TEXTURE_BINDING_2D);
                    glBindTexture(GL_TEXTURE_2D, image);
                    unpack.begin();
                    try {
                        glTexImage2D(GL_TEXTURE_2D, 0, required, width, height, 0,
                                packed ? GL_DEPTH_STENCIL : GL_DEPTH_COMPONENT,
                                !packed ? GL_FLOAT : floating ? GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL_UNSIGNED_INT_24_8,
                                (ByteBuffer)null);
                    } finally {
                        unpack.restore();
                        glBindTexture(GL_TEXTURE_2D, old);
                    }
                    if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                        throw new IllegalStateException("Incomplete cloud depth target");
                    format = required;
                }
                source = src;
                object = id;
                type = kind;
            }
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            if (scissor) glEnable(GL_SCISSOR_TEST);
        }
    }

    private static int attachment(int parameter) {
        return glGetFramebufferAttachmentParameteri(GL_READ_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, parameter);
    }
}
