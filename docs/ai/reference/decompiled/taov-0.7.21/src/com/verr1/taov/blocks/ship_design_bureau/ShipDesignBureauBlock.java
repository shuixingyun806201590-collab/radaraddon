package com.verr1.taov.blocks.ship_design_bureau;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ShipDesignBureauBlock extends HorizontalDirectionalBlock implements IBE<ShipDesignBureauBlockEntity> {
   public static final String ID = "ship_design_bureau";

   public ShipDesignBureauBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level level,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand hand,
      @NotNull BlockHitResult hit
   ) {
      return !level.f_46443_ && player instanceof ServerPlayer sp ? this.onBlockEntityUse(level, pos, be -> {
         be.openScreen(sp);
         return InteractionResult.SUCCESS;
      }) : InteractionResult.SUCCESS;
   }

   public Class<ShipDesignBureauBlockEntity> getBlockEntityClass() {
      return ShipDesignBureauBlockEntity.class;
   }

   public BlockEntityType<? extends ShipDesignBureauBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ShipDesignBureauBlockEntity>)TaovMainBlockEntities.SHIP_DESIGN_BUREAU.get();
   }
}
