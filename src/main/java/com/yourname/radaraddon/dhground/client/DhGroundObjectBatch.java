package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/**
 * Render thread only. Packed pages use the same program, VAO layout, projection and
 * samplers until a layer boundary. Never carry bindings across a legacy VBO or Iris.
 */
final class DhGroundObjectBatch {
    private static final boolean ENABLED = !Boolean.getBoolean("radar.farmesh.opt.noObjectBatch");
    private static ShaderInstance bound;
    private static Uniform origin, mask;
    private static boolean enabled;
    private static int reused;

    private DhGroundObjectBatch() {}

    static void begin(boolean composite, boolean afterPack) {
        enabled = ENABLED && composite && !afterPack;
        reused = 0;
    }

    static int reused() { return reused; }

    static void draw(DhGroundObjectQuadGpu gpu, Matrix4f mv, Matrix4f projection,
                     ShaderInstance shader, boolean afterPack, boolean roof) {
        if (!enabled) {
            gpu.draw(mv, projection, shader, afterPack);
            return;
        }
        if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(mv);
        if (bound == null) {
            bound = shader;
            origin = shader.getUniform("FarOrigin");
            mask = roof ? shader.getUniform("FarPreviewMask") : null;
            DhGroundObjectQuadGpu.samplers(shader);
            if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(projection);
            shader.apply();
        } else {
            // These are the only uniforms that vary between adjacent pages of one layer.
            if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.upload();
            if (origin != null) origin.upload();
            if (mask != null) mask.upload();
            reused++;
        }
        gpu.draw();
    }

    static void flush() {
        ShaderInstance old = bound;
        if (old == null) return;
        bound = null;
        origin = mask = null;
        old.clear();
    }
}
