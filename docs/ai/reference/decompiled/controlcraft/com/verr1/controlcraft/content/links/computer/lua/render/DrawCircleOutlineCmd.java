/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  net.minecraft.client.renderer.MultiBufferSource
 */
package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.content.links.computer.lua.render.DrawLineCmd;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import net.minecraft.client.renderer.MultiBufferSource;

public record DrawCircleOutlineCmd(float cx, float cy, float radius, float thickness, int segments, int rgba) implements RenderCmd
{
    @Override
    public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
        if (this.radius <= 0.0f || this.thickness <= 0.0f) {
            return;
        }
        int clampedSegments = Math.max(8, Math.min(256, this.segments));
        for (int i = 0; i < clampedSegments; ++i) {
            double angle0 = Math.PI * 2 * (double)i / (double)clampedSegments;
            double angle1 = Math.PI * 2 * (double)(i + 1) / (double)clampedSegments;
            float x0 = this.cx + (float)(Math.cos(angle0) * (double)this.radius);
            float y0 = this.cy + (float)(Math.sin(angle0) * (double)this.radius);
            float x1 = this.cx + (float)(Math.cos(angle1) * (double)this.radius);
            float y1 = this.cy + (float)(Math.sin(angle1) * (double)this.radius);
            new DrawLineCmd(x0, y0, x1, y1, this.thickness, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
        }
    }
}

