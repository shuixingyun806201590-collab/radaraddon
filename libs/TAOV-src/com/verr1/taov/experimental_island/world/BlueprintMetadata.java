package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.HorizontalBounds;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class BlueprintMetadata {
   private final String blueprintId;
   private final Set<BlockPos> occupiedCells;
   private final Set<BlockPos> occupiedColumns;
   private final Set<BlockPos> foundationCells;
   private final HorizontalBounds horizontalBounds;
   private final int minY;
   private final int maxY;

   public BlueprintMetadata(
      String blueprintId,
      Collection<BlockPos> occupiedCells,
      Collection<BlockPos> occupiedColumns,
      Collection<BlockPos> foundationCells,
      HorizontalBounds horizontalBounds,
      int minY,
      int maxY
   ) {
      this.blueprintId = blueprintId == null ? "" : blueprintId;
      this.occupiedCells = new LinkedHashSet<>((Collection<? extends BlockPos>)(occupiedCells == null ? Set.of() : occupiedCells));
      this.occupiedColumns = new LinkedHashSet<>((Collection<? extends BlockPos>)(occupiedColumns == null ? Set.of() : occupiedColumns));
      this.foundationCells = new LinkedHashSet<>((Collection<? extends BlockPos>)(foundationCells == null ? Set.of() : foundationCells));
      this.horizontalBounds = horizontalBounds == null ? HorizontalBounds.from(this.occupiedCells) : horizontalBounds;
      this.minY = minY;
      this.maxY = maxY;
   }

   public static BlueprintMetadata fromLayout(BlueprintLayout layout) {
      LinkedHashSet<BlockPos> occupiedCells = new LinkedHashSet<>();
      LinkedHashSet<BlockPos> occupiedColumns = new LinkedHashSet<>();
      LinkedHashMap<Long, BlockPos> foundationCells = new LinkedHashMap<>();
      int minY = Integer.MAX_VALUE;
      int maxY = Integer.MIN_VALUE;

      for (BlueprintCell cell : layout.cells().values()) {
         occupiedCells.add(cell.relativePos());
         occupiedColumns.add(new BlockPos(cell.relativePos().m_123341_(), 0, cell.relativePos().m_123343_()));
         long columnKey = new BlockPos(cell.relativePos().m_123341_(), 0, cell.relativePos().m_123343_()).m_121878_();
         BlockPos currentFoundation = foundationCells.get(columnKey);
         if (currentFoundation == null || cell.relativePos().m_123342_() < currentFoundation.m_123342_()) {
            foundationCells.put(Long.valueOf(columnKey), cell.relativePos());
         }

         minY = Math.min(minY, cell.relativePos().m_123342_());
         maxY = Math.max(maxY, cell.relativePos().m_123342_());
      }

      if (occupiedCells.isEmpty()) {
         occupiedCells.add(BlockPos.f_121853_);
         occupiedColumns.add(BlockPos.f_121853_);
         foundationCells.put(Long.valueOf(BlockPos.f_121853_.m_121878_()), BlockPos.f_121853_);
         minY = 0;
         maxY = 0;
      }

      return new BlueprintMetadata(
         layout.blueprintId(), occupiedCells, occupiedColumns, foundationCells.values(), HorizontalBounds.from(occupiedCells), minY, maxY
      );
   }

   public String blueprintId() {
      return this.blueprintId;
   }

   public Set<BlockPos> occupiedCells() {
      return Collections.unmodifiableSet(this.occupiedCells);
   }

   public Set<BlockPos> occupiedColumns() {
      return Collections.unmodifiableSet(this.occupiedColumns);
   }

   public Set<BlockPos> foundationCells() {
      return Collections.unmodifiableSet(this.foundationCells);
   }

   public HorizontalBounds horizontalBounds() {
      return this.horizontalBounds;
   }

   public int minY() {
      return this.minY;
   }

   public int maxY() {
      return this.maxY;
   }

   public int width() {
      return this.horizontalBounds.width();
   }

   public int depth() {
      return this.horizontalBounds.depth();
   }

   public int height() {
      return this.maxY - this.minY + 1;
   }
}
