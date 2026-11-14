package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Feeds a text-layout quad (position, colour, uv, light) to the pack's unlit beacon program, which takes the
 * block layout: tints the colour for the pack's emissive gain, squares alpha and appends the normal.
 */
final class ScreenGlowConsumer implements VertexConsumer {
    private final VertexConsumer out;

    ScreenGlowConsumer(VertexConsumer out) {
        this.out = out;
    }

    @Override public VertexConsumer vertex(double x, double y, double z) { out.vertex(x, y, z); return this; }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        out.color(PackEmissive.tint(red), PackEmissive.tint(green), PackEmissive.tint(blue), PackEmissive.beaconAlpha(alpha));
        return this;
    }

    @Override public VertexConsumer uv(float u, float v) { out.uv(u, v); return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { out.uv2(u, v); return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }

    @Override
    public void endVertex() {
        out.normal(0f, 1f, 0f);
        out.endVertex();
    }

    @Override public void defaultColor(int red, int green, int blue, int alpha) { out.defaultColor(red, green, blue, alpha); }
    @Override public void unsetDefaultColor() { out.unsetDefaultColor(); }
}
