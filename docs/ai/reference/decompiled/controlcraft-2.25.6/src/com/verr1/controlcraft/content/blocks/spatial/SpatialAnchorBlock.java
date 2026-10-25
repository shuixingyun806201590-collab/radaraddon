package com.verr1.controlcraft.content.blocks.spatial;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.tterrag.registrate.providers.DataGenContext;
import com.tterrag.registrate.providers.RegistrateBlockstateProvider;
import com.tterrag.registrate.util.nullness.NonNullBiConsumer;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.generators.ModelFile;

public class SpatialAnchorBlock extends DirectionalAxisKineticBlock implements IBE<SpatialAnchorBlockEntity>, IWrenchable, ISignalAcceptor {
   public static final String ID = "spatial_anchor";
   public static final BooleanProperty FLIPPED = BooleanProperty.m_61465_("flipped");

   public SpatialAnchorBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{FLIPPED});
   }

   @OnlyIn(Dist.CLIENT)
   protected void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createSpatialAnchorScreen(pos));
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      ISignalAcceptor.super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
      return false;
   }

   public InteractionResult onWrenched(BlockState state, UseOnContext context) {
      if (context.m_43719_() != state.m_61143_(FACING)) {
         return super.onWrenched(state, context);
      } else {
         if ((Boolean)state.m_61143_(FLIPPED)) {
            super.onWrenched(state, context);
         }

         this.withBlockEntityDo(context.m_43725_(), context.m_8083_(), SpatialAnchorBlockEntity::flip);
         return InteractionResult.PASS;
      }
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.PASS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public Class<SpatialAnchorBlockEntity> getBlockEntityClass() {
      return SpatialAnchorBlockEntity.class;
   }

   public BlockEntityType<? extends SpatialAnchorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SpatialAnchorBlockEntity>)ControlCraftBlockEntities.SPATIAL_ANCHOR_BLOCKENTITY.get();
   }

   public static class SpatialAnchorDataGenerator {
      public static <T extends DirectionalAxisKineticBlock> NonNullBiConsumer<DataGenContext<Block, T>, RegistrateBlockstateProvider> generate() {
         return (c, p) -> BlockStateGen.directionalAxisBlock(c, p, modelFunc(c, p));
      }

      private static <T extends DirectionalAxisKineticBlock> BiFunction<BlockState, Boolean, ModelFile> modelFunc(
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
   }
}
