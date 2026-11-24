package com.verr1.taov.experimental_island.world;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public record GroundPreparationPlacement(BlockPos worldPos, BlockState state) {
   public GroundPreparationPlacement(BlockPos worldPos, BlockState state) {
      worldPos = Objects.requireNonNull(worldPos);
      state = Objects.requireNonNull(state);
      this.worldPos = worldPos;
      this.state = state;
   }
}
