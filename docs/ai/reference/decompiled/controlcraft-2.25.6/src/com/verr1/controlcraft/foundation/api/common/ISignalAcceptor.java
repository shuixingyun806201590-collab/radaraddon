package com.verr1.controlcraft.foundation.api.common;

import com.verr1.controlcraft.foundation.redstone.IReceiver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public interface ISignalAcceptor {
   default void onNeighborChanged(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      if (!worldIn.f_46443_) {
         Direction direction = Direction.m_122378_(
            fromPos.m_123341_() - pos.m_123341_(), fromPos.m_123342_() - pos.m_123342_(), fromPos.m_123343_() - pos.m_123343_()
         );
         if (direction != null) {
            if (worldIn.m_7702_(pos) instanceof IReceiver device) {
               device.receiver().accept(worldIn.m_277185_(pos.m_121945_(direction), direction), direction);
            }
         }
      }
   }
}
