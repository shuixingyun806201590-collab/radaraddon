package com.verr1.taov.experimental_island.world;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public record ProjectionBlockPlacement(BlockPos worldPos, BlockState state, @Nullable CompoundTag blockEntityTag, boolean anchorCell) {
   public ProjectionBlockPlacement(BlockPos worldPos, BlockState state, @Nullable CompoundTag blockEntityTag, boolean anchorCell) {
      worldPos = Objects.requireNonNull(worldPos);
      state = Objects.requireNonNull(state);
      blockEntityTag = blockEntityTag == null ? null : blockEntityTag.m_6426_();
      this.worldPos = worldPos;
      this.state = state;
      this.blockEntityTag = blockEntityTag;
      this.anchorCell = anchorCell;
   }
}
