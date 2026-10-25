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
 *  org.joml.Vector3f
 *  org.joml.Vector3fc
 */
package com.verr1.controlcraft.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftPartialModels;
import com.verr1.controlcraft.render.CachedBufferer;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.joml.Vector3fc;

public class DynamicSliderRenderer
extends SafeBlockEntityRenderer<DynamicSliderBlockEntity> {
    public DynamicSliderRenderer(BlockEntityRendererProvider.Context context) {
    }

    protected void renderSafe(DynamicSliderBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource bufferSource, int light, int overlay) {
        float distance = (float)VSMathUtils.clamp(be.getAnimatedTargetDistance(partialTicks), 32.0);
        BlockState state = be.m_58900_();
        VertexConsumer solid = bufferSource.m_6299_(RenderType.m_110451_());
        SuperByteBuffer buffer_top = CachedBufferer.partialFacing(ControlCraftPartialModels.SLIDER_TOP, state);
        SuperByteBuffer buffer_pil = CachedBufferer.partial(ControlCraftPartialModels.SLIDER_PILLAR, state);
        Vector3f scale = new Vector3f(1.0f, 1.0f, 1.0f + distance);
        ((SuperByteBuffer)((SuperByteBuffer)((SuperByteBuffer)buffer_pil.centre()).rotateToFace(be.getDirection().m_122424_())).unCentre()).scale(1.0f, 1.0f, 1.0f + distance).light(light).renderInto(ms, solid);
        ((SuperByteBuffer)buffer_top.translate(new Vector3f((Vector3fc)be.frontLocal().get(new Vector3f()).mul(distance)))).light(light).renderInto(ms, solid);
    }

    public int m_142163_() {
        return 1024;
    }
}

