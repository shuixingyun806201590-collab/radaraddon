/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  org.joml.Matrix4f
 */
package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderShapeEmitter;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

public record DrawCircleCmd(float cx, float cy, float radius, int segments, int rgba) implements RenderCmd
{
    @Override
    public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
        if (this.radius <= 0.0f) {
            return;
        }
        VertexConsumer vertexConsumer = bufferSource.m_6299_(RenderType.m_285907_());
        Matrix4f matrix4f = ms.m_85850_().m_252922_();
        int clampedSegments = Math.max(8, Math.min(256, this.segments));
        for (int i = 0; i < clampedSegments; ++i) {
            double angle0 = Math.PI * 2 * (double)i / (double)clampedSegments;
            double angle1 = Math.PI * 2 * (double)(i + 1) / (double)clampedSegments;
            float x0 = this.cx + (float)(Math.cos(angle0) * (double)this.radius);
            float y0 = this.cy + (float)(Math.sin(angle0) * (double)this.radius);
            float x1 = this.cx + (float)(Math.cos(angle1) * (double)this.radius);
            float y1 = this.cy + (float)(Math.sin(angle1) * (double)this.radius);
            RenderShapeEmitter.emitTriangle(vertexConsumer, matrix4f, this.cx, this.cy, x0, y0, x1, y1, this.rgba);
        }
    }
}

