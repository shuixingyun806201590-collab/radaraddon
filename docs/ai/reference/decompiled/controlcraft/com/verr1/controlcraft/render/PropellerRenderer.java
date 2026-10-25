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
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlock;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

public class PropellerRenderer
extends SafeBlockEntityRenderer<PropellerBlockEntity> {
    public PropellerRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(PropellerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        float angle = be.angle().getValue(partialTicks);
        BlockState state = be.m_58900_();
        boolean spinal_only = (Boolean)state.m_61143_((Property)PropellerBlock.HAS_BLADES);
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
        SuperByteBuffer propellerBuffer = CachedBufferer.partialFacing(spinal_only ? ControlCraftPartialModels.NORMAL_PROPELLER : ControlCraftPartialModels.NORMAL_PROPELLER_CENTER, state);
        propellerBuffer.rotateCentered((Direction)state.m_61143_((Property)BlockStateProperties.f_61372_), angle).light(light).renderInto(ms, solid);
    }

    public int m_142163_() {
        return 1024;
    }
}

