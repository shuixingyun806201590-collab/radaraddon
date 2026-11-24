package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlot;
import java.util.Optional;
import net.minecraft.core.BlockPos;

public final class NoOpIslandExpansionPlacementService implements IIslandExpansionPlacementService {
   public static final NoOpIslandExpansionPlacementService INSTANCE = new NoOpIslandExpansionPlacementService();

   private NoOpIslandExpansionPlacementService() {
   }

   @Override
   public Optional<BlockPos> findAnchorPosition(IslandState island, PlotSlot slot, BuildingDefinition definition, int level) {
      return Optional.of(island.corePos().m_121955_(slot.anchorOffset()));
   }
}
