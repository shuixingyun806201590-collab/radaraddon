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

public record DrawLineCmd(float x0, float y0, float x1, float y1, float thickness, int rgba) implements RenderCmd
{
    private static final float EPSILON = 1.0E-6f;

    @Override
    public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
        float dx = this.x1 - this.x0;
        float dy = this.y1 - this.y0;
        float length = (float)Math.sqrt(dx * dx + dy * dy);
        float half = Math.max(this.thickness, 0.0f) * 0.5f;
        VertexConsumer vertexConsumer = bufferSource.m_6299_(RenderType.m_285907_());
        Matrix4f matrix4f = ms.m_85850_().m_252922_();
        if (length < 1.0E-6f) {
            if (half <= 0.0f) {
                return;
            }
            RenderShapeEmitter.emitAxisAlignedQuad(vertexConsumer, matrix4f, this.x0 - half, this.y0 - half, this.x0 + half, this.y0 + half, this.rgba);
            return;
        }
        float nx = -dy / length * half;
        float ny = dx / length * half;
        RenderShapeEmitter.emitQuad(vertexConsumer, matrix4f, this.x0 - nx, this.y0 - ny, this.x0 + nx, this.y0 + ny, this.x1 + nx, this.y1 + ny, this.x1 - nx, this.y1 - ny, this.rgba);
    }
}

