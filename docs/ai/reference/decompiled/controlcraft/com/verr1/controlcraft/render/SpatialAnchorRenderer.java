/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  com.simibubi.create.foundation.utility.AnimationTickHolder
 *  net.minecraft.client.renderer.MultiBufferSource
 *  net.minecraft.client.renderer.RenderType
 *  net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider$Context
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

public class SpatialAnchorRenderer
extends SafeBlockEntityRenderer<SpatialAnchorBlockEntity> {
    public SpatialAnchorRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(SpatialAnchorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        boolean isRunning = be.isRunning();
        boolean isStatic = be.isStatic();
        BlockState state = be.m_58900_();
        VertexConsumer translucent = bufferSource.m_6299_(RenderType.m_110466_());
        SuperByteBuffer buffer = CachedBufferer.partialFacing(ControlCraftPartialModels.SPATIAL_CORE, state);
        float speed = isStatic ? 10.0f : 120.0f;
        float on = isRunning ? 1.0f : 0.0f;
        float time = AnimationTickHolder.getRenderTime((LevelAccessor)be.m_58904_());
        float angle = time * speed * on * 3.0f / 10.0f % 360.0f / 180.0f * (float)Math.PI;
        buffer.rotateCentered((Direction)state.m_61143_((Property)BlockStateProperties.f_61372_), angle).light(light).renderInto(ms, translucent);
    }

    public int m_142163_() {
        return 1024;
    }
}

