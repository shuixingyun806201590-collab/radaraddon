package com.verr1.controlcraft.render;

import com.jozufozu.flywheel.core.PartialModel;
import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.render.BakedModelRenderHelper;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.render.SuperByteBufferCache.Compartment;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.verr1.controlcraft.ControlCraftClient;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.apache.commons.lang3.tuple.Pair;

public class CachedBufferer {
   public static final Compartment<BlockState> CC_GENERIC_BLOCK = new Compartment();
   public static final Compartment<PartialModel> CC_PARTIAL = new Compartment();
   public static final Compartment<Pair<Direction, PartialModel>> CC_DIRECTIONAL_PARTIAL = new Compartment();

   public static SuperByteBuffer block(BlockState toRender) {
      return block(CC_GENERIC_BLOCK, toRender);
   }

   public static SuperByteBuffer block(Compartment<BlockState> compartment, BlockState toRender) {
      return ControlCraftClient.BUFFER_CACHE.get(compartment, toRender, () -> BakedModelRenderHelper.standardBlockRender(toRender));
   }

   public static SuperByteBuffer partial(PartialModel partial, BlockState referenceState) {
      return ControlCraftClient.BUFFER_CACHE.get(CC_PARTIAL, partial, () -> BakedModelRenderHelper.standardModelRender(partial.get(), referenceState));
   }

   public static SuperByteBuffer partial(PartialModel partial, BlockState referenceState, Supplier<PoseStack> modelTransform) {
      return ControlCraftClient.BUFFER_CACHE
         .get(CC_PARTIAL, partial, () -> BakedModelRenderHelper.standardModelRender(partial.get(), referenceState, modelTransform.get()));
   }

   public static SuperByteBuffer partialFacing(PartialModel partial, BlockState referenceState) {
      Direction facing = (Direction)referenceState.m_61143_(BlockStateProperties.f_61372_);
      return partialFacing(partial, referenceState, facing);
   }

   public static SuperByteBuffer partialFacing(PartialModel partial, BlockState referenceState, Direction facing) {
      return partialDirectional(partial, referenceState, facing, rotateToFace(facing));
   }

   public static SuperByteBuffer partialFacingVertical(PartialModel partial, BlockState referenceState, Direction facing) {
      return partialDirectional(partial, referenceState, facing, rotateToFaceVertical(facing));
   }

   public static SuperByteBuffer partialDirectional(PartialModel partial, BlockState referenceState, Direction dir, Supplier<PoseStack> modelTransform) {
      return ControlCraftClient.BUFFER_CACHE
         .get(
            CC_DIRECTIONAL_PARTIAL,
            Pair.of(dir, partial),
            () -> BakedModelRenderHelper.standardModelRender(partial.get(), referenceState, modelTransform.get())
         );
   }

   public static Supplier<PoseStack> rotateToFace(Direction facing) {
      return () -> {
         PoseStack stack = new PoseStack();
         ((TransformStack)((TransformStack)((TransformStack)TransformStack.cast(stack).centre()).rotateY((double)AngleHelper.horizontalAngle(facing)))
               .rotateX((double)AngleHelper.verticalAngle(facing)))
            .unCentre();
         return stack;
      };
   }

   public static Supplier<PoseStack> rotateToFaceVertical(Direction facing) {
      return () -> {
         PoseStack stack = new PoseStack();
         ((TransformStack)((TransformStack)((TransformStack)TransformStack.cast(stack).centre()).rotateY((double)AngleHelper.horizontalAngle(facing)))
               .rotateX((double)(AngleHelper.verticalAngle(facing) + 90.0F)))
            .unCentre();
         return stack;
      };
   }
}
