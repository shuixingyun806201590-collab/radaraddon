package com.verr1.taov.blocks.command_radio;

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

public class CommandRadioBlock extends HorizontalDirectionalBlock implements IBE<CommandRadioBlockEntity> {
   public static final String ID = "command_radio";

   public CommandRadioBlock(Properties properties) {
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
      if (!level.f_46443_ && this.getBlockEntity(level, pos) instanceof CommandRadioBlockEntity radio && player instanceof ServerPlayer sp) {
         radio.openScreen(sp, pos);
         return InteractionResult.SUCCESS;
      } else {
         return super.m_6227_(state, level, pos, player, hand, hit);
      }
   }

   public Class<CommandRadioBlockEntity> getBlockEntityClass() {
      return CommandRadioBlockEntity.class;
   }

   public BlockEntityType<? extends CommandRadioBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends CommandRadioBlockEntity>)TaovMainBlockEntities.COMMAND_RADIO.get();
   }
}
