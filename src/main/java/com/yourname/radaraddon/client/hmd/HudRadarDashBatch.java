package com.yourname.radaraddon.client.hmd;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

/**
 * Radar-scope dotted guides drawn through the existing shader-safe GUI buffer.
 * Each original fill is still exactly one 1px x 2px rectangle (shortened at the
 * endpoint), in the same order and ARGB colour. Only the repeated immediate
 * GuiGraphics.fill submission/flush is removed; this must remain in GUI space.
 */
final class HudRadarDashBatch {
    private HudRadarDashBatch() {}

    static void vertical(GuiGraphics g, int x, int y0, int y1, int argb) {
        if (y0 >= y1) return;
        VertexConsumer out = GuiShaderSafeMesh.quads(g);
        Matrix4f pose = g.pose().last().pose();
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float green = ((argb >>> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float a = ((argb >>> 24) & 0xFF) / 255f;
        for (int y = y0; y < y1; y += 4) {
            int bottom = Math.min(y1, y + 2);
            rect(out, pose, x, y, x + 1, bottom, r, green, b, a);
        }
    }

    static void horizontal(GuiGraphics g, int x0, int x1, int y, int argb) {
        if (x0 >= x1) return;
        VertexConsumer out = GuiShaderSafeMesh.quads(g);
        Matrix4f pose = g.pose().last().pose();
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float green = ((argb >>> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float a = ((argb >>> 24) & 0xFF) / 255f;
        for (int x = x0; x < x1; x += 4) {
            int right = Math.min(x1, x + 2);
            rect(out, pose, x, y, right, y + 1, r, green, b, a);
        }
    }

    private static void rect(VertexConsumer out, Matrix4f pose,
                             int left, int top, int right, int bottom,
                             float r, float green, float b, float a) {
        // GuiGraphics.fill's bottom-right → top-right → top-left → bottom-left
        // winding, on RenderType.gui() at Z=0. The shared GUI buffer preserves
        // submission order with other GuiShaderSafeMesh shapes (Oculus/BSL).
        GuiShaderSafeMesh.quad(out, pose,
                right, bottom, right, top, left, top, left, bottom,
                r, green, b, a);
    }
}
