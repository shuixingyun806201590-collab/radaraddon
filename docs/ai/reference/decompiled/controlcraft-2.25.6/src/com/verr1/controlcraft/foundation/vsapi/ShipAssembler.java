package com.verr1.controlcraft.foundation.vsapi;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3i;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.util.datastructures.DenseBlockPosSet;
import org.valkyrienskies.mod.common.assembly.ShipAssemblyKt;

public class ShipAssembler {
   public static ShipAssembler INSTANCE = new ShipAssembler();

   public ServerShip assembleToShip(ServerLevel level, BlockPos block, boolean removeOriginal, double scale, boolean shouldDisableSplitting) {
      if (level.m_8055_(block).m_60795_()) {
         return null;
      } else {
         DenseBlockPosSet blockPosSet = new DenseBlockPosSet();
         blockPosSet.add(new Vector3i(block.m_123341_(), block.m_123342_(), block.m_123343_()));
         return ShipAssemblyKt.createNewShipWithBlocks(block, blockPosSet, level);
      }
   }
}
