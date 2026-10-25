/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.math.Axis
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.core.Direction
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.render.RenderCmd;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;

public class ComputerBlockEntityRenderer
extends SafeBlockEntityRenderer<ComputerBlockEntity> {
    public ComputerBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(ComputerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        if (be.getScreen() == null) {
            return;
        }
        List<RenderCmd> cmds = be.getScreen().getActiveDisplayList();
        if (cmds == null || cmds.isEmpty()) {
            return;
        }
        ComputerScreen screen = be.getScreen();
        Direction facing = be.getDirection().m_122424_();
        ComputerDisplayMetrics metrics = screen.getDisplayMetrics();
        float offsetX = screen.getOffsetX();
        float offsetY = screen.getOffsetY();
        float offsetZ = screen.getOffsetZ();
        ms.m_85836_();
        ms.m_85837_(0.5, 0.5, 0.5);
        ms.m_85837_(0.0, 1.0, 0.0);
        ms.m_85837_((double)(-facing.m_122429_()) * 0.5, (double)(-facing.m_122430_()) * 0.5, (double)(-facing.m_122431_()) * 0.5);
        if (facing == Direction.NORTH) {
            ms.m_252781_(Axis.f_252436_.m_252977_(180.0f));
        } else if (facing == Direction.SOUTH) {
            ms.m_252781_(Axis.f_252436_.m_252977_(0.0f));
        } else if (facing == Direction.WEST) {
            ms.m_252781_(Axis.f_252436_.m_252977_(-90.0f));
        } else if (facing == Direction.EAST) {
            ms.m_252781_(Axis.f_252436_.m_252977_(90.0f));
        } else if (facing == Direction.UP) {
            ms.m_252781_(Axis.f_252529_.m_252977_(90.0f));
        } else if (facing == Direction.DOWN) {
            ms.m_252781_(Axis.f_252529_.m_252977_(-90.0f));
        }
        ms.m_252880_(offsetX, offsetY, offsetZ);
        ms.m_85837_(0.0, 0.0, 0.501);
        ms.m_252880_(-metrics.surfaceWidth() * 0.5f, metrics.surfaceHeight() * 0.5f, 0.0f);
        ms.m_85841_(metrics.surfaceWidth() / (float)metrics.pixelWidth(), -metrics.surfaceHeight() / (float)metrics.pixelHeight(), 1.0f);
        float layerStep = 5.0E-4f;
        float orderStep = 1.0E-5f;
        int drawOrder = 0;
        for (RenderCmd cmd : cmds) {
            ms.m_85836_();
            float zOffset = (float)cmd.layer() * 5.0E-4f + (float)drawOrder * 1.0E-5f;
            ms.m_252880_(0.0f, 0.0f, zOffset);
            cmd.execute(ms, bufferSource, 0xF000F0, overlay, partialTicks);
            ms.m_85849_();
            ++drawOrder;
        }
        ms.m_85849_();
    }

    public int m_142163_() {
        return 128;
    }
}

