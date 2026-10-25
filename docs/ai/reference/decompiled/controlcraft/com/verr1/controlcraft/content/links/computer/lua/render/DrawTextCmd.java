/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.Font$DisplayMode
 *  net.minecraft.client.renderer.MultiBufferSource
 */
package com.verr1.controlcraft.content.links.computer.lua.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;

public record DrawTextCmd(String text, float x, float y, float scale, int rgba) implements RenderCmd
{
    @Override
    public void execute(PoseStack ms, MultiBufferSource bufferSource, int light, int overlay, float partialTick) {
        Font font = Minecraft.m_91087_().f_91062_;
        ms.m_85836_();
        ms.m_252880_(this.x, this.y, 0.001f);
        ms.m_85841_(this.scale, this.scale, 1.0f);
        font.m_271703_(this.text, 0.0f, 0.0f, this.rgba, false, ms.m_85850_().m_252922_(), bufferSource, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
        ms.m_85849_();
    }
}

