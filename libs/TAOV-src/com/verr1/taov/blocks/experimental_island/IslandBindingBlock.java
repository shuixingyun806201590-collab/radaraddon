package com.verr1.taov.blocks.experimental_island;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public class IslandBindingBlock extends HorizontalDirectionalBlock implements IBE<IslandRegisteredBindingBlockEntity> {
   private final String definitionId;

   public IslandBindingBlock(Properties properties, String definitionId) {
      super(properties);
      this.definitionId = definitionId == null ? "" : definitionId;
   }

   public String definitionId() {
      return this.definitionId;
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      if (!state.m_60713_(newState.m_60734_())) {
         this.withBlockEntityDo(level, pos, IslandBindingBlockEntity::clearExperimentalBinding);
      }

      super.m_6810_(state, level, pos, newState, isMoving);
   }

   public Class<IslandRegisteredBindingBlockEntity> getBlockEntityClass() {
      return IslandRegisteredBindingBlockEntity.class;
   }

   public BlockEntityType<? extends IslandRegisteredBindingBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends IslandRegisteredBindingBlockEntity>)TaovExperimentalIslandBlockEntities.EXPERIMENTAL_ISLAND_BINDING.get();
   }
}
