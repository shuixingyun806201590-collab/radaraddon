package com.verr1.taov.blocks.experimental_island.core;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
import org.jetbrains.annotations.Nullable;

public class IslandCoreBlock extends HorizontalDirectionalBlock implements IBE<IslandCoreBlockEntity> {
   public static final String ID = "island_core";

   public IslandCoreBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else {
         this.withBlockEntityDo(level, pos, blockEntity -> {
            if (player.m_6144_()) {
               blockEntity.forceSimulationStep(player);
            } else {
               blockEntity.sendIslandSummary(player);
            }
         });
         return InteractionResult.SUCCESS;
      }
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      if (!state.m_60713_(newState.m_60734_()) && !level.m_5776_()) {
         IslandLevelRuntime.get((ServerLevel)level).deleteIslandAt(pos);
      }

      super.m_6810_(state, level, pos, newState, isMoving);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<IslandCoreBlockEntity> getBlockEntityClass() {
      return IslandCoreBlockEntity.class;
   }

   public BlockEntityType<? extends IslandCoreBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends IslandCoreBlockEntity>)TaovExperimentalIslandBlockEntities.EXPERIMENTAL_ISLAND_CORE.get();
   }
}
