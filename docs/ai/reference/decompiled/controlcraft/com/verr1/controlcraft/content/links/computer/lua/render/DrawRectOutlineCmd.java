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

public record DrawRectOutlineCmd(float x, float y, float width, float height, float thickness, int rgba) implements RenderCmd
{
    @Override
    public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
        float t = Math.max(0.0f, this.thickness);
        if (t <= 0.0f || this.width == 0.0f || this.height == 0.0f) {
            return;
        }
        new DrawLineCmd(this.x, this.y, this.x + this.width, this.y, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
        new DrawLineCmd(this.x + this.width, this.y, this.x + this.width, this.y + this.height, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
        new DrawLineCmd(this.x + this.width, this.y + this.height, this.x, this.y + this.height, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
        new DrawLineCmd(this.x, this.y + this.height, this.x, this.y, t, this.rgba).execute(ms, bufferSource, light, overlay, partialTick);
    }
}

