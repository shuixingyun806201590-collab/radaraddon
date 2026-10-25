package com.verr1.taov.experimental_island.world;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class BuildingInspectionResult {
   private final boolean complete;
   private final double integrity;
   private final Set<BlockPos> mismatchedCells;

   public BuildingInspectionResult(boolean complete, double integrity, Set<BlockPos> mismatchedCells) {
      this.complete = complete;
      this.integrity = Math.max(0.0, Math.min(1.0, integrity));
      LinkedHashSet<BlockPos> copied = new LinkedHashSet<>();
      if (mismatchedCells != null) {
         for (BlockPos pos : mismatchedCells) {
            copied.add(Objects.requireNonNull(pos));
         }
      }

      this.mismatchedCells = copied;
   }

   public static BuildingInspectionResult unavailable() {
      return new BuildingInspectionResult(false, 1.0, Set.of());
   }

   public boolean complete() {
      return this.complete;
   }

   public double integrity() {
      return this.integrity;
   }

   public Set<BlockPos> mismatchedCells() {
      return Collections.unmodifiableSet(this.mismatchedCells);
   }

   public boolean healthy() {
      return this.complete && this.mismatchedCells.isEmpty();
   }
}
