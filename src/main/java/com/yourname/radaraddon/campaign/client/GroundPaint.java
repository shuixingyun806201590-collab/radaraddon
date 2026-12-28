package com.yourname.radaraddon.campaign.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** One-time conversion of authored UVs and normals to the shell pass's lit vertex colours. */
final class GroundPaint implements VertexConsumer {
    final int paint, band;
    final VertexConsumer body, radar;
    VertexConsumer output;
    NativeImage skin;
    float pivotX, pivotZ;
    private float x, y, z, u, v, shade;

    GroundPaint(VertexConsumer body, VertexConsumer radar, int paint, int band) {
        this.body = output = body;
        this.radar = radar;
        this.paint = paint;
        this.band = band;
    }
    void part(String part, float px, float pz) {
        output = body;
        if ("search_radar".equals(part)) {
            output = radar;
            pivotX = px;
            pivotZ = pz;
        }
    }
    public VertexConsumer vertex(double x, double y, double z) {
        this.x=(float)x; this.y=(float)y; this.z=(float)z;
        return this;
    }
    public VertexConsumer color(int r,int g,int b,int a) { return this; }
    public VertexConsumer uv(float u,float v) { this.u=u; this.v=v; return this; }
    public VertexConsumer overlayCoords(int u,int v) { return this; }
    public VertexConsumer uv2(int u,int v) { return this; }
    public VertexConsumer normal(float a,float b,float c) {
        shade = .8f + .18f * b + .08f * a - .05f * c;
        return this;
    }
    public void defaultColor(int r,int g,int b,int a) {}
    public void unsetDefaultColor() {}
    public void endVertex() {
        int pixel = skin.getPixelRGBA(Math.max(0,Math.min(skin.getWidth()-1,(int)(u*skin.getWidth()))),
                Math.max(0,Math.min(skin.getHeight()-1,(int)(v*skin.getHeight()))));
        int pigment = output == radar ? band : paint;
        float tint = output == radar ? .58f : .36f;
        output.vertex(x,y,z).color(channel(pixel,pigment>>>16,tint), channel(pixel>>>8,pigment>>>8,tint),
                channel(pixel>>>16,pigment,tint),255).endVertex();
    }
    private int channel(int raw, int hue, float tint) {
        return Math.min(255,Math.max(0,(int)(((raw&255)*(1-tint)+(hue&255)*tint)*shade)));
    }
}
