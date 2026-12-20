package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.weather.WeatherConfig;
import java.nio.ByteBuffer;
import net.minecraft.world.phys.Vec3;
import static org.lwjgl.opengl.GL33C.*;

/** Small world-aligned light field. One layer per frame; incomplete generations are never sampled. */
final class CloudGroundShadow {
    private static final CloudGroundShadowPlan PLAN = new CloudGroundShadowPlan();
    private static final CloudPixelUnpack UNPACK = new CloudPixelUnpack();
    private static final int[] TEXTURES = new int[2], TARGETS = new int[2];
    private static CloudProgram program;
    private static Vec3 generationCamera;
    static boolean allowed=true;
    private static boolean failed;
    private static int front;
    private static long frameTick;
    private static double framePartial;

    private CloudGroundShadow() {}

    static CloudProgram prepare(Vec3 camera, long tick, double partial, float sea, double sunAngle) {
        if (!enabled() || failed) return null;
        int layer = PLAN.begin(camera.x, camera.y, camera.z, tick, partial, sea, sunAngle);
        if (layer < 0) return null;
        try {
            if (program == null) {
                program = new CloudProgram("ground_shadow.frag");
                createTargets();
            }
            if (layer == 0) generationCamera = new Vec3(PLAN.x(), PLAN.y(), PLAN.z());
            frameTick = tick; framePartial = partial;
            glBindFramebuffer(GL_FRAMEBUFFER, TARGETS[1 - front]);
            glViewport(0, layer * CloudGroundShadowPlan.SIZE, CloudGroundShadowPlan.SIZE, CloudGroundShadowPlan.SIZE);
            program.use();
            program.pair("ShadowOrigin", (float)PLAN.atlasOriginX(), (float)PLAN.atlasOriginZ());
            program.scalar("ShadowExtent", (float)CloudGroundShadowPlan.HALF_EXTENT);
            program.pair("ShadowLayout", CloudGroundShadowPlan.SIZE, CloudGroundShadowPlan.LAYERS);
            program.integer("ShadowLayer", layer);
            program.integer("ShadowSamples", CloudGroundShadowPlan.SAMPLES);
            return program;
        } catch (Exception error) {
            fail(error);
            return null;
        }
    }

    static void drawLayer() {
        if (!enabled() || failed || PLAN.layer() < 0) return;
        try {
            glDrawArrays(GL_TRIANGLES, 0, 3);
            if (PLAN.complete(frameTick, framePartial)) front = 1 - front;
        } catch (RuntimeException error) { fail(error); }
    }

    static Vec3 camera() { return generationCamera; }
    static boolean firstLayer() { return PLAN.layer() == 0; }
    static long tick() { return PLAN.tick(); }
    static double partial() { return PLAN.partial(); }
    static float sea() { return (float)PLAN.sea(); }
    static double sunAngle() { return PLAN.angle(); }

    /** Opt-in frame trace only; no GPU readback and no rendering state changes. */
    static void trace(long[] row, int offset, long tick, double partial) {
        row[offset] = PLAN.ready() && !failed ? 1 : 0;
        row[offset + 1] = PLAN.layer();
        row[offset + 2] = PLAN.tick();
        row[offset + 3] = PLAN.completedTick();
        row[offset + 4] = Math.round(PLAN.fade(tick, partial) * 1000);
        row[offset + 5] = Math.round(PLAN.angle() * 1_000_000);
    }

    static void bind(CloudProgram shader, Vec3 camera, long tick, double partial) {
        boolean available = enabled() && !failed && PLAN.ready();
        shader.integer("GroundShadowReady", available ? 1 : 0);
        shader.pair("GroundShadowLayout", CloudGroundShadowPlan.SIZE, CloudGroundShadowPlan.LAYERS);
        shader.pair("GroundShadowHeights", (float)PLAN.low(), (float)PLAN.high());
        shader.quartet("GroundShadowBounds", available ? (float)PLAN.atlasOffsetX(camera.x) : 0.0f,
                available ? (float)PLAN.atlasOffsetZ(camera.z) : 0.0f, (float)CloudGroundShadowPlan.HALF_EXTENT,
                (float)PLAN.fade(tick, partial));
        bindTexture(shader);
    }

    /** The water repair reuses this frame's uniforms but must restore its own texture binding. */
    static void bindTexture(CloudProgram shader) {
        glActiveTexture(GL_TEXTURE8);
        glBindTexture(GL_TEXTURE_2D, enabled() && !failed && PLAN.ready() ? TEXTURES[front] : 0);
        shader.integer("GroundShadowMap", 8);
    }

    private static boolean enabled() {
        if (allowed && WeatherConfig.cloudGroundShadows()) return true;
        PLAN.invalidate();
        return false;
    }

    static void invalidate() { PLAN.invalidate(); }

    private static void createTargets() {
        try {
            for (int i = 0; i < 2; i++) {
                TARGETS[i] = glGenFramebuffers();
                glBindFramebuffer(GL_FRAMEBUFFER, TARGETS[i]);
                TEXTURES[i] = texture();
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, TEXTURES[i], 0);
                glDrawBuffer(GL_COLOR_ATTACHMENT0);
                if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                    throw new IllegalStateException("Cloud ground shadow framebuffer incomplete");
            }
        } catch (RuntimeException | Error error) {
            releaseTargets();
            throw error;
        }
    }

    private static int texture() {
        int handle = glGenTextures();
        try {
            glActiveTexture(GL_TEXTURE8);
            glBindTexture(GL_TEXTURE_2D, handle);
            UNPACK.begin();
            try {
                glTexImage2D(GL_TEXTURE_2D, 0, GL_R16F, CloudGroundShadowPlan.SIZE,
                        CloudGroundShadowPlan.SIZE * CloudGroundShadowPlan.LAYERS, 0,
                        GL_RED, GL_FLOAT, (ByteBuffer)null);
            } finally { UNPACK.restore(); }
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            return handle;
        } catch (RuntimeException | Error error) {
            glDeleteTextures(handle);
            throw error;
        }
    }

    private static void fail(Exception error) {
        PLAN.invalidate(); failed = true;
        releaseTargets();
        if (program != null) program.close();
        program = null;
        LogUtils.getLogger().error("[Cumulus] ground light field unavailable; clouds remain active", error);
    }

    private static void releaseTargets() {
        for (int i = 0; i < 2; i++) {
            if (TARGETS[i] != 0) glDeleteFramebuffers(TARGETS[i]);
            if (TEXTURES[i] != 0) glDeleteTextures(TEXTURES[i]);
            TARGETS[i] = TEXTURES[i] = 0;
        }
    }

    static void release() {
        PLAN.invalidate(); releaseTargets();
        if (program != null) program.close();
        program = null; generationCamera = null; failed = false; front = 0;
    }
}
