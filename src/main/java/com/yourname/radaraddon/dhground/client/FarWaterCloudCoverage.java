package com.yourname.radaraddon.dhground.client;

import static org.lwjgl.opengl.GL33C.*;

/** Tracks actual W color writes, including depth rejection and fragment discard. Render thread only. */
final class FarWaterCloudCoverage {
    private static int framebuffer, coverage, program, vao, width, height;
    private static boolean stencilEnabled, recording;
    private static int backdrop, color, opaqueDepth, depthStencilAttachment, backdropWidth, backdropHeight;
    private static int savedDraw, savedActive;
    private static final int[] previousTextures = new int[3], previousSamplers = new int[3];
    private static final int[] FRONT = { GL_STENCIL_FUNC, GL_STENCIL_REF, GL_STENCIL_VALUE_MASK,
            GL_STENCIL_FAIL, GL_STENCIL_PASS_DEPTH_FAIL, GL_STENCIL_PASS_DEPTH_PASS, GL_STENCIL_WRITEMASK };
    private static final int[] BACK = { GL_STENCIL_BACK_FUNC, GL_STENCIL_BACK_REF, GL_STENCIL_BACK_VALUE_MASK,
            GL_STENCIL_BACK_FAIL, GL_STENCIL_BACK_PASS_DEPTH_FAIL, GL_STENCIL_BACK_PASS_DEPTH_PASS, GL_STENCIL_BACK_WRITEMASK };
    private static final int[] frontState = new int[FRONT.length], backState = new int[BACK.length];
    private static final int[] ZERO_STENCIL = {0, 0, 0, 0};
    private static final float[] ZERO_COLOR = {0, 0, 0, 0};

    private FarWaterCloudCoverage() {}

    /** Shares the private packed depth/stencil attachment. Vanilla's framebuffer is untouched. */
    static void prepare(int w, int h, int depthStencil) {
        if (framebuffer != 0 && w == width && h == height && depthStencilAttachment == depthStencil) return;
        width = height = 0;
        beginFrame();
        if (program == 0) {
            int vs = DhGroundComposite.shader(GL_VERTEX_SHADER, DhGroundComposite.PRIME_VSH);
            int fs = DhGroundComposite.shader(GL_FRAGMENT_SHADER,
                    "#version 150\nout vec4 mask; void main(){mask=vec4(1.0);}");
            try {
                if (vs == 0 || fs == 0) throw new IllegalStateException("far water mask shader compilation failed");
                program = glCreateProgram();
                glAttachShader(program, vs);
                glAttachShader(program, fs);
                glLinkProgram(program);
                if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
                    String log = glGetProgramInfoLog(program);
                    glDeleteProgram(program);
                    program = 0;
                    throw new IllegalStateException("far water mask program: " + log);
                }
            } finally {
                if (fs != 0) glDeleteShader(fs);
                if (vs != 0) glDeleteShader(vs);
            }
        }
        if (vao == 0) vao = glGenVertexArrays();
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D), draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        try {
            if (framebuffer == 0) framebuffer = glGenFramebuffers();
            if (coverage == 0) coverage = glGenTextures();
            if (unpack != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glBindTexture(GL_TEXTURE_2D, coverage);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, w, h, 0, GL_RED, GL_UNSIGNED_BYTE, 0L);
            requireSize(w, h);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, coverage, 0);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depthStencil, 0);
            int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
            if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("far water mask FBO " + status);
            depthStencilAttachment = depthStencil;
            width = w;
            height = h;
        } finally {
            if (unpack != 0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            glBindTexture(GL_TEXTURE_2D, bound);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
        }
    }

    private static void requireSize(int w, int h) {
        if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != w
                || glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) != h)
            throw new IllegalStateException("Far-water framebuffer texture allocation failed");
    }

    static void beginFrame() { color = opaqueDepth = 0; }

    static void captureBackdrop(int mainFramebuffer, int mainColor, int opaque) {
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, mainFramebuffer);
            if (backdrop == 0) backdrop = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, backdrop);
            if (backdropWidth != width || backdropHeight != height) {
                // Minecraft 1.20.1's non-shaderpack main target is RGBA8.
                glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, width, height, 0);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                requireSize(width, height);
                backdropWidth = width;
                backdropHeight = height;
            } else {
                glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            }
            color = mainColor;
            opaqueDepth = opaque;
        } finally {
            glBindTexture(GL_TEXTURE_2D, texture);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        }
    }

    /** The ordinary W FBO shares the main colour attachment. Prime in the separate
     * mask FBO, which shares only the private depth/stencil, to avoid texture feedback. */
    static boolean bindForeground() {
        if (color == 0) return false;
        savedDraw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        savedActive = glGetInteger(GL_ACTIVE_TEXTURE);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        bindInput(0, backdrop);
        bindInput(1, color);
        bindInput(2, opaqueDepth);
        return true;
    }

    private static void bindInput(int index, int texture) {
        int unit = index + 2;
        glActiveTexture(GL_TEXTURE0 + unit);
        previousTextures[index] = glGetInteger(GL_TEXTURE_BINDING_2D);
        previousSamplers[index] = glGetInteger(GL_SAMPLER_BINDING);
        glBindSampler(unit, 0);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    static void unbindForeground() {
        for (int i = 0; i < previousTextures.length; ++i) {
            int unit = i + 2;
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, previousTextures[i]);
            glBindSampler(unit, previousSamplers[i]);
        }
        glActiveTexture(savedActive);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, savedDraw);
        beginFrame();
    }

    static void begin() {
        stencilEnabled = glIsEnabled(GL_STENCIL_TEST);
        for (int i = 0; i < FRONT.length; ++i) {
            frontState[i] = glGetInteger(FRONT[i]);
            backState[i] = glGetInteger(BACK[i]);
        }
        recording = true;
        glEnable(GL_STENCIL_TEST);
        glStencilMask(0xff);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        if (scissor) glDisable(GL_SCISSOR_TEST);
        try { glClearBufferiv(GL_STENCIL, 0, ZERO_STENCIL); }
        finally { if (scissor) glEnable(GL_SCISSOR_TEST); }
        glStencilFunc(GL_ALWAYS, 1, 0xff);
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
    }

    /** Restrict subsequent haze drawing to the exact pixels whose old cloudy color W replaced. */
    static void restrictToWater() {
        glStencilMask(0);
        glStencilFunc(GL_EQUAL, 1, 0xff);
        glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP);
    }

    /** A normalized texture also works on GL 3.3, which cannot sample the stencil aspect directly. */
    static int finishMask() {
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        try {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glDepthMask(false);
            glColorMaski(0, true, true, true, true);
            glClearBufferfv(GL_COLOR, 0, ZERO_COLOR);
            glUseProgram(program);
            glBindVertexArray(vao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glDisable(GL_STENCIL_TEST);
            return coverage;
        } finally {
            if (scissor) glEnable(GL_SCISSOR_TEST);
            DhGroundComposite.bind(false);
        }
    }

    static void restore() {
        if (!recording) return;
        restoreFace(GL_FRONT, frontState);
        restoreFace(GL_BACK, backState);
        if (stencilEnabled) glEnable(GL_STENCIL_TEST); else glDisable(GL_STENCIL_TEST);
        recording = false;
    }

    private static void restoreFace(int face, int[] state) {
        glStencilFuncSeparate(face, state[0], state[1], state[2]);
        glStencilOpSeparate(face, state[3], state[4], state[5]);
        glStencilMaskSeparate(face, state[6]);
    }

    static void release() {
        beginFrame();
        if (backdrop != 0) glDeleteTextures(backdrop);
        backdrop = backdropWidth = backdropHeight = depthStencilAttachment = 0;
        if (coverage != 0) glDeleteTextures(coverage);
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        if (program != 0) glDeleteProgram(program);
        if (vao != 0) glDeleteVertexArrays(vao);
        coverage = framebuffer = program = vao = width = height = 0;
    }
}
