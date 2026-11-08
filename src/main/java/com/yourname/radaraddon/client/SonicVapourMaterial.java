package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** The shader's attribute locations must agree with the mesh even when Oculus replaces the vanilla getter. */
final class SonicVapourMaterial {
    private SonicVapourMaterial() {}

    static VertexFormat format(boolean pack) {
        return pack ? DefaultVertexFormat.NEW_ENTITY : DefaultVertexFormat.POSITION_TEX_COLOR;
    }

    static ShaderInstance shader(boolean pack) {
        // Oculus TEXTURED_COLOR clips alpha below 0.1. Its solid entity *program* has no
        // alpha test; the mesh still uses translucent blending and never writes depth.
        return pack ? GameRenderer.getRendertypeEntitySolidShader() : GameRenderer.getPositionTexColorShader();
    }

    static void vertex(BufferBuilder buf, Matrix4f mat, Matrix3f normalMat, boolean pack, int light,
                       float x, float y, float z, float u, float v, float alpha, float nx, float ny, float nz) {
        buf.vertex(mat, x, y, z);
        if (pack) {
            buf.color(0.97f, 0.98f, 1f, alpha).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(normalMat, nx, ny, nz);
        } else {
            buf.uv(u, v).color(0.97f, 0.98f, 1f, alpha);
        }
        buf.endVertex();
    }
}
