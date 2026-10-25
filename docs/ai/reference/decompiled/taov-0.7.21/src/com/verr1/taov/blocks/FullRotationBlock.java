package com.verr1.taov.blocks;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.saw.SawBlock;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlock;
import java.util.function.BiFunction;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.client.model.generators.ConfiguredModel;
import net.minecraftforge.client.model.generators.ModelFile;
import org.jetbrains.annotations.NotNull;

public class FullRotationBlock extends DirectionalBlock implements IWrenchable {
   public static final BooleanProperty AXIS_ALONG_FIRST_COORDINATE = DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE;
   public static final BooleanProperty FLIPPED = SawBlock.FLIPPED;

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_, AXIS_ALONG_FIRST_COORDINATE, FLIPPED});
   }

   public BlockState m_5573_(@NotNull BlockPlaceContext context) {
      Direction facing = this.getFacingForPlacement(context);
      boolean alongFirst = false;
      return (BlockState)((BlockState)this.m_49966_().m_61124_(f_52588_, facing)).m_61124_(AXIS_ALONG_FIRST_COORDINATE, alongFirst);
   }

   protected Direction getFacingForPlacement(BlockPlaceContext context) {
      Direction facing = context.m_7820_().m_122424_();
      if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
         facing = facing.m_122424_();
      }

      return facing;
   }

   public InteractionResult onWrenched(BlockState state, UseOnContext context) {
      if (context.m_43719_() != state.m_61143_(f_52588_)) {
         return super.onWrenched(state, context);
      } else {
         if ((Boolean)state.m_61143_(FLIPPED)) {
            state = (BlockState)state.m_61122_(AXIS_ALONG_FIRST_COORDINATE);
         }

         state = (BlockState)state.m_61122_(FLIPPED);
         context.m_43725_().m_7731_(context.m_8083_(), state, 3);
         return InteractionResult.PASS;
      }
   }

   public FullRotationBlock(Properties p_49795_) {
      super(p_49795_);
   }

   public static class DataGenerator {
      public static <T extends FullRotationBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> directionalAxisBlock(c, p, modelFunc(c, p));
      }

      private static <T extends FullRotationBlock> BiFunction<BlockState, Boolean, ModelFile> modelFunc(
         DataGenContext<Block, T> c, RegistrateBlockstateProvider p
      ) {
         return (state, vertical) -> {
            boolean flipped = (Boolean)state.m_61143_(SpatialAnchorBlock.FLIPPED);
            String verticalFix = vertical ? "vertical" : "horizontal";
            String flippedFix = flipped ? "_flipped" : "";
            String name = c.getName();
            return p.models().getExistingFile(p.modLoc("block/" + name + "/" + verticalFix + flippedFix));
         };
      }

      public static <T extends FullRotationBlock> void directionalAxisBlock(
         DataGenContext<Block, T> ctx, RegistrateBlockstateProvider prov, BiFunction<BlockState, Boolean, ModelFile> modelFunc
      ) {
         prov.getVariantBuilder((Block)ctx.getEntry()).forAllStates(state -> {
            boolean alongFirst = (Boolean)state.m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
            Direction direction = (Direction)state.m_61143_(DirectionalAxisKineticBlock.FACING);
            boolean vertical = direction.m_122434_().m_122479_() && direction.m_122434_() == Axis.X == alongFirst;
            int xRot = direction == Direction.DOWN ? 270 : (direction == Direction.UP ? 90 : 0);
            int yRot = direction.m_122434_().m_122478_() ? (alongFirst ? 0 : 90) : (int)direction.m_122435_();
            return ConfiguredModel.builder().modelFile(modelFunc.apply(state, vertical)).rotationX(xRot).rotationY(yRot).build();
         });
      }
   }
}
