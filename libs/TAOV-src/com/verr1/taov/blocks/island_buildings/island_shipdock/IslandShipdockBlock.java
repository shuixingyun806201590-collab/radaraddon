package com.verr1.taov.blocks.island_buildings.island_shipdock;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.TaovIslandBuildingBase;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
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

public class IslandShipdockBlock extends HorizontalDirectionalBlock implements IBE<IslandShipdockBlockEntity> {
   public static final String ID = "island_shipdock";

   public IslandShipdockBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult result) {
      return super.m_6227_(state, level, pos, player, hand, result);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      if (level.m_7702_(pos) instanceof TaovIslandBuildingBase ibb) {
         ibb.removeBuilding();
      }

      super.m_6810_(state, level, pos, newState, isMoving);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<IslandShipdockBlockEntity> getBlockEntityClass() {
      return IslandShipdockBlockEntity.class;
   }

   public BlockEntityType<? extends IslandShipdockBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends IslandShipdockBlockEntity>)TaovMainBlockEntities.ISLAND_SHIPDOCK.get();
   }
}
