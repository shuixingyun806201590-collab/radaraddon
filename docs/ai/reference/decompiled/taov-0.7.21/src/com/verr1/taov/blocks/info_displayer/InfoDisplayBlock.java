package com.verr1.taov.blocks.info_displayer;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

public class InfoDisplayBlock extends HorizontalDirectionalBlock implements IBE<InfoDisplayBlockEntity> {
   public static final String ID = "info_display";

   public InfoDisplayBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   public Class<InfoDisplayBlockEntity> getBlockEntityClass() {
      return InfoDisplayBlockEntity.class;
   }

   public BlockEntityType<? extends InfoDisplayBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends InfoDisplayBlockEntity>)TaovMainBlockEntities.INFO_DISPLAYER.get();
   }

   public void m_6807_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      super.m_6807_(state, level, pos, newState, isMoving);
      if (!level.f_46443_ && level.m_7702_(pos) instanceof InfoDisplayBlockEntity idbe) {
         idbe.scanAndAddAll();
      }
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult result) {
      super.m_6227_(state, level, pos, player, hand, result);
      if (!level.f_46443_ && player.m_21120_(hand).m_41619_() && level.m_7702_(pos) instanceof InfoDisplayBlockEntity idbe) {
         idbe.scanAndAddAll();
         player.m_213846_(Component.m_237113_("reset links"));
      }

      return InteractionResult.CONSUME;
   }
}
