/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkRenderer;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class CimulinkSocketRenderer<T extends CimulinkBlockEntity<?>>
extends SafeBlockEntityRenderer<T> {
    public CimulinkSocketRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(T be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        BlockState state = be.m_58900_();
        List<Vec3> sockets = List.copyOf(((CimulinkRenderer)((CimulinkBlockEntity)be).renderer()).socketPositions());
        SuperByteBuffer socketBuffer = CachedBufferer.partialFacing(ControlCraftPartialModels.SOCKET, state);
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
        for (Vec3 socket : sockets) {
            socketBuffer.translate(socket.f_82479_, socket.f_82480_, socket.f_82481_).light(light).renderInto(ms, solid);
        }
    }
}

