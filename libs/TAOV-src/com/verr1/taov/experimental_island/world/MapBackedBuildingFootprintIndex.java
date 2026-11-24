package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public final class MapBackedBuildingFootprintIndex implements BuildingFootprintIndex {
   private final Map<BuildingId, BuildingFootprint> byBuilding = new LinkedHashMap<>();
   private final Map<Long, Set<BuildingId>> byChunk = new LinkedHashMap<>();
   private final Map<BuildingId, Set<Long>> chunksByBuilding = new LinkedHashMap<>();

   @Override
   public Optional<BuildingFootprint> findFootprint(BuildingId buildingId) {
      return Optional.ofNullable(this.byBuilding.get(buildingId));
   }

   @Override
   public Optional<BuildingFootprintCell> findCell(BlockPos worldPos) {
      for (BuildingFootprint footprint : this.findBuildingsInChunk(this.chunkLong(worldPos))) {
         if (footprint.occupiedCells().contains(worldPos)) {
            return Optional.of(
               new BuildingFootprintCell(footprint.islandId(), footprint.buildingId(), footprint.blueprintId(), footprint.anchorPos().equals(worldPos))
            );
         }
      }

      return Optional.empty();
   }

   @Override
   public Collection<BuildingFootprint> findBuildingsInChunk(long chunkLong) {
      Set<BuildingId> buildingIds = this.byChunk.get(chunkLong);
      if (buildingIds != null && !buildingIds.isEmpty()) {
         ArrayList<BuildingFootprint> footprints = new ArrayList<>(buildingIds.size());

         for (BuildingId buildingId : buildingIds) {
            BuildingFootprint footprint = this.byBuilding.get(buildingId);
            if (footprint != null) {
               footprints.add(footprint);
            }
         }

         return Collections.unmodifiableList(footprints);
      } else {
         return List.of();
      }
   }

   @Override
   public void recordFootprint(BuildingFootprint footprint) {
      this.removeBuilding(footprint.buildingId());
      this.byBuilding.put(footprint.buildingId(), footprint);
      LinkedHashSet<Long> chunkCoverage = new LinkedHashSet<>();

      for (BlockPos cell : footprint.occupiedCells()) {
         long chunkLong = this.chunkLong(cell);
         chunkCoverage.add(Long.valueOf(chunkLong));
         this.byChunk.computeIfAbsent(chunkLong, ignored -> new LinkedHashSet<>()).add(footprint.buildingId());
      }

      this.chunksByBuilding.put(footprint.buildingId(), chunkCoverage);
   }

   @Override
   public void removeBuilding(BuildingId buildingId) {
      this.byBuilding.remove(buildingId);
      Set<Long> removedChunks = this.chunksByBuilding.remove(buildingId);
      if (removedChunks != null) {
         for (Long chunkLong : removedChunks) {
            Set<BuildingId> buildingIds = this.byChunk.get(chunkLong);
            if (buildingIds != null) {
               buildingIds.remove(buildingId);
               if (buildingIds.isEmpty()) {
                  this.byChunk.remove(chunkLong);
               }
            }
         }
      }
   }

   @Override
   public void clear() {
      this.byBuilding.clear();
      this.byChunk.clear();
      this.chunksByBuilding.clear();
   }

   private long chunkLong(BlockPos pos) {
      return ChunkPos.m_45589_(pos.m_123341_() >> 4, pos.m_123343_() >> 4);
   }
}
