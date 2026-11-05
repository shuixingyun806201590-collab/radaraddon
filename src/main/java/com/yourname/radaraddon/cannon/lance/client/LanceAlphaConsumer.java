package com.yourname.radaraddon.cannon.lance.client;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** 叠层透明度：把写入的 alpha 乘一个系数（热态/emissive 渐变用）。顶层类。 */
final class LanceAlphaConsumer implements VertexConsumer {
    private final VertexConsumer d;
    private final float alpha;

    LanceAlphaConsumer(VertexConsumer delegate, float alpha) {
        this.d = delegate;
        this.alpha = Math.max(0f, Math.min(1f, alpha));
    }

    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        d.vertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        d.color(r, g, b, Math.round(a * alpha));
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        d.uv(u, v);
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        d.overlayCoords(u, v);
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        d.uv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        d.normal(x, y, z);
        return this;
    }

    @Override
    public void endVertex() {
        d.endVertex();
    }

    @Override
    public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v,
                       int overlay, int light, float nx, float ny, float nz) {
        d.vertex(x, y, z, r, g, b, a * alpha, u, v, overlay, light, nx, ny, nz);
    }

    @Override
    public void defaultColor(int r, int g, int b, int a) {
        d.defaultColor(r, g, b, Math.round(a * alpha));
    }

    @Override
    public void unsetDefaultColor() {
        d.unsetDefaultColor();
    }
}
