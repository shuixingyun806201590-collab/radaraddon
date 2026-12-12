package com.yourname.radaraddon.dhground.client;

import static org.lwjgl.opengl.GL30.*;

/** The caller owns the bound draw FBO and its private depth attachment. */
final class FarMeshColourTarget {
    static void attach(int colour) {
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colour, 0);
        glDrawBuffer(GL_COLOR_ATTACHMENT0);
    }
}
