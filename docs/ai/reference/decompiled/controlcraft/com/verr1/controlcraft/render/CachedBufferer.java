/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.jozufozu.flywheel.core.PartialModel
 *  com.jozufozu.flywheel.util.transform.TransformStack
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.simibubi.create.foundation.render.BakedModelRenderHelper
 *  com.simibubi.create.foundation.render.SuperByteBuffer
 *  com.simibubi.create.foundation.render.SuperByteBufferCache$Compartment
 *  com.simibubi.create.foundation.utility.AngleHelper
 *  net.minecraft.client.resources.model.BakedModel
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  org.apache.commons.lang3.tuple.Pair
 */
package com.verr1.controlcraft.render;

import com.jozufozu.flywheel.core.PartialModel;
import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.render.BakedModelRenderHelper;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.render.SuperByteBufferCache;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.controlcraft.ControlCraftClient;
import java.util.function.Supplier;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.apache.commons.lang3.tuple.Pair;

public class CachedBufferer {
    public static final SuperByteBufferCache.Compartment<BlockState> CC_GENERIC_BLOCK = new SuperByteBufferCache.Compartment();
    public static final SuperByteBufferCache.Compartment<PartialModel> CC_PARTIAL = new SuperByteBufferCache.Compartment();
    public static final SuperByteBufferCache.Compartment<Pair<Direction, PartialModel>> CC_DIRECTIONAL_PARTIAL = new SuperByteBufferCache.Compartment();

    public static SuperByteBuffer block(BlockState toRender) {
        return CachedBufferer.block(CC_GENERIC_BLOCK, toRender);
    }

    public static SuperByteBuffer block(SuperByteBufferCache.Compartment<BlockState> compartment, BlockState toRender) {
        return ControlCraftClient.BUFFER_CACHE.get(compartment, (Object)toRender, () -> BakedModelRenderHelper.standardBlockRender((BlockState)toRender));
    }

    public static SuperByteBuffer partial(PartialModel partial, BlockState referenceState) {
        return ControlCraftClient.BUFFER_CACHE.get(CC_PARTIAL, (Object)partial, () -> BakedModelRenderHelper.standardModelRender((BakedModel)partial.get(), (BlockState)referenceState));
    }

    public static SuperByteBuffer partial(PartialModel partial, BlockState referenceState, Supplier<PoseStack> modelTransform) {
        return ControlCraftClient.BUFFER_CACHE.get(CC_PARTIAL, (Object)partial, () -> BakedModelRenderHelper.standardModelRender((BakedModel)partial.get(), (BlockState)referenceState, (PoseStack)((PoseStack)modelTransform.get())));
    }

    public static SuperByteBuffer partialFacing(PartialModel partial, BlockState referenceState) {
        Direction facing = (Direction)referenceState.m_61143_((Property)BlockStateProperties.f_61372_);
        return CachedBufferer.partialFacing(partial, referenceState, facing);
    }

    public static SuperByteBuffer partialFacing(PartialModel partial, BlockState referenceState, Direction facing) {
        return CachedBufferer.partialDirectional(partial, referenceState, facing, CachedBufferer.rotateToFace(facing));
    }

    public static SuperByteBuffer partialFacingVertical(PartialModel partial, BlockState referenceState, Direction facing) {
        return CachedBufferer.partialDirectional(partial, referenceState, facing, CachedBufferer.rotateToFaceVertical(facing));
    }

    public static SuperByteBuffer partialDirectional(PartialModel partial, BlockState referenceState, Direction dir, Supplier<PoseStack> modelTransform) {
        return ControlCraftClient.BUFFER_CACHE.get(CC_DIRECTIONAL_PARTIAL, (Object)Pair.of((Object)dir, (Object)partial), () -> BakedModelRenderHelper.standardModelRender((BakedModel)partial.get(), (BlockState)referenceState, (PoseStack)((PoseStack)modelTransform.get())));
    }

    public static Supplier<PoseStack> rotateToFace(Direction facing) {
        return () -> {
            PoseStack stack = new PoseStack();
            ((TransformStack)((TransformStack)((TransformStack)TransformStack.cast((PoseStack)stack).centre()).rotateY((double)AngleHelper.horizontalAngle((Direction)facing))).rotateX((double)AngleHelper.verticalAngle((Direction)facing))).unCentre();
            return stack;
        };
    }

    public static Supplier<PoseStack> rotateToFaceVertical(Direction facing) {
        return () -> {
            PoseStack stack = new PoseStack();
            ((TransformStack)((TransformStack)((TransformStack)TransformStack.cast((PoseStack)stack).centre()).rotateY((double)AngleHelper.horizontalAngle((Direction)facing))).rotateX((double)(AngleHelper.verticalAngle((Direction)facing) + 90.0f))).unCentre();
            return stack;
        };
    }
}

