package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlot;
import java.util.Optional;
import net.minecraft.core.BlockPos;

public interface IIslandExpansionPlacementService {
   Optional<BlockPos> findAnchorPosition(IslandState var1, PlotSlot var2, BuildingDefinition var3, int var4);
}
