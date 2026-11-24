package com.verr1.taov.blocks.schematic_cannon;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class SchematicCannonBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<SchematicCannonBlockEntity> {
   public static final String ID = "schematic_cannon";

   public SchematicCannonBlock(Properties p_54120_) {
      super(p_54120_);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createSchematicCannonScreen(p));
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level worldIn,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   public Class<SchematicCannonBlockEntity> getBlockEntityClass() {
      return SchematicCannonBlockEntity.class;
   }

   public BlockEntityType<? extends SchematicCannonBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SchematicCannonBlockEntity>)TaovMainBlockEntities.SCHEMATIC_CANNON.get();
   }
}
