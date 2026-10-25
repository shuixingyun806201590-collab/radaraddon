package com.yourname.radaraddon.client.observer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;

/** Accounts native-builder growth before writing the next vertex. */
final class ReplayMeshesConsumer implements VertexConsumer {
    private final VertexConsumer target;
    private final ReplayMeshes owner;
    private final RenderType type;
    ReplayMeshesConsumer(VertexConsumer target, ReplayMeshes owner, RenderType type) {
        this.target=target;this.owner=owner;this.type=type;
    }
    @Override public VertexConsumer vertex(double x,double y,double z) { owner.reserve(type);target.vertex(x,y,z);return this; }
    @Override public VertexConsumer color(int r,int g,int b,int a) { target.color(r,g,b,a);return this; }
    @Override public VertexConsumer uv(float u,float v) { target.uv(u,v);return this; }
    @Override public VertexConsumer overlayCoords(int u,int v) { target.overlayCoords(u,v);return this; }
    @Override public VertexConsumer uv2(int u,int v) { target.uv2(u,v);return this; }
    @Override public VertexConsumer normal(float x,float y,float z) { target.normal(x,y,z);return this; }
    @Override public void endVertex() { target.endVertex(); }
    @Override public void defaultColor(int r,int g,int b,int a) { target.defaultColor(r,g,b,a); }
    @Override public void unsetDefaultColor() { target.unsetDefaultColor(); }
}
