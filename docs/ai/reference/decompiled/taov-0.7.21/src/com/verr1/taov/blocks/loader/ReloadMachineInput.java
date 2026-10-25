package com.verr1.taov.blocks.loader;

import java.util.List;
import net.minecraft.core.BlockPos;

public record ReloadMachineInput(
   BlockPos origin,
   ReloaderMode sourceMode,
   ReloaderMode destinationMode,
   List<BlockPos> sourcePositions,
   List<BlockPos> destinationPositions,
   int fixedModeInterval,
   int nearestModeInterval,
   int transferCountPerTick
) {
   public ReloadMachineInput(
      BlockPos origin,
      ReloaderMode sourceMode,
      ReloaderMode destinationMode,
      List<BlockPos> sourcePositions,
      List<BlockPos> destinationPositions,
      int fixedModeInterval,
      int nearestModeInterval,
      int transferCountPerTick
   ) {
      origin = origin == null ? BlockPos.f_121853_ : origin.m_7949_();
      sourceMode = sourceMode == null ? ReloaderMode.FIXED : sourceMode;
      destinationMode = destinationMode == null ? ReloaderMode.FIXED : destinationMode;
      sourcePositions = sourcePositions == null ? List.of() : List.copyOf(sourcePositions);
      destinationPositions = destinationPositions == null ? List.of() : List.copyOf(destinationPositions);
      fixedModeInterval = Math.max(0, fixedModeInterval);
      nearestModeInterval = Math.max(0, nearestModeInterval);
      transferCountPerTick = Math.max(1, transferCountPerTick);
      this.origin = origin;
      this.sourceMode = sourceMode;
      this.destinationMode = destinationMode;
      this.sourcePositions = sourcePositions;
      this.destinationPositions = destinationPositions;
      this.fixedModeInterval = fixedModeInterval;
      this.nearestModeInterval = nearestModeInterval;
      this.transferCountPerTick = transferCountPerTick;
   }

   public boolean usesNearestSelection() {
      return this.sourceMode == ReloaderMode.NEAREST || this.destinationMode == ReloaderMode.NEAREST;
   }
}
