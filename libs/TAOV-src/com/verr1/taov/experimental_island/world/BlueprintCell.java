package com.verr1.taov.experimental_island.world;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public record BlueprintCell(BlockPos relativePos, BlockState state, @Nullable CompoundTag blockEntityTag) {
   public BlueprintCell(BlockPos relativePos, BlockState state, @Nullable CompoundTag blockEntityTag) {
      relativePos = Objects.requireNonNull(relativePos);
      state = Objects.requireNonNull(state);
      blockEntityTag = blockEntityTag == null ? null : blockEntityTag.m_6426_();
      this.relativePos = relativePos;
      this.state = state;
      this.blockEntityTag = blockEntityTag;
   }
}
