package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.experimental_island.defs.BlueprintReference;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlot;
import com.verr1.taov.experimental_island.world.BlueprintCell;
import com.verr1.taov.experimental_island.world.BlueprintLayout;
import com.verr1.taov.experimental_island.world.BuildingFootprint;
import com.verr1.taov.experimental_island.world.BuildingFootprintCell;
import com.verr1.taov.experimental_island.world.BuildingFootprintIndex;
import com.verr1.taov.experimental_island.world.IIslandExpansionPlacementService;
import com.verr1.taov.experimental_island.world.VanillaStructureBlueprintLoader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class LevelIslandExpansionPlacementService implements IIslandExpansionPlacementService {
   private final ServerLevel level;
   private final BuildingFootprintIndex footprintIndex;
   private final VanillaStructureBlueprintLoader blueprintLoader;

   public LevelIslandExpansionPlacementService(ServerLevel level, BuildingFootprintIndex footprintIndex) {
      this.level = level;
      this.footprintIndex = footprintIndex;
      this.blueprintLoader = new VanillaStructureBlueprintLoader(level.m_7654_());
   }

   @Override
   public Optional<BlockPos> findAnchorPosition(IslandState island, PlotSlot slot, BuildingDefinition definition, int level) {
      BlockPos preferred = island.corePos().m_121955_(slot.anchorOffset());
      LevelIslandExpansionPlacementService.PlacementFootprint footprint = this.placementFootprint(definition, level, slot);
      int searchRadius = this.effectiveSearchRadius(slot, footprint);
      int clearanceRadius = this.effectiveClearanceRadius(slot, footprint);

      for (BlockPos candidate : this.candidates(preferred, searchRadius)) {
         if (this.canPlaceAt(island, candidate, footprint, clearanceRadius)) {
            return Optional.of(candidate);
         }
      }

      return Optional.empty();
   }

   private LevelIslandExpansionPlacementService.PlacementFootprint placementFootprint(BuildingDefinition definition, int level, PlotSlot slot) {
      LinkedHashSet<BlockPos> occupied = new LinkedHashSet<>();
      occupied.add(BlockPos.f_121853_);
      BlueprintReference stage = definition.blueprintForLevel(level).orElse(null);
      if (stage != null && !stage.blueprintId().isBlank()) {
         Optional<BlueprintLayout> layout = this.blueprintLoader.load(stage.blueprintId());
         if (layout.isEmpty()) {
            return LevelIslandExpansionPlacementService.PlacementFootprint.of(occupied);
         } else {
            for (BlueprintCell cell : this.blueprintLoader.rotate(layout.get(), slot.rotation()).values()) {
               occupied.add(cell.relativePos());
            }

            return LevelIslandExpansionPlacementService.PlacementFootprint.of(occupied);
         }
      } else {
         return LevelIslandExpansionPlacementService.PlacementFootprint.of(occupied);
      }
   }

   private int effectiveSearchRadius(PlotSlot slot, LevelIslandExpansionPlacementService.PlacementFootprint footprint) {
      return slot.searchRadius() + footprint.spacingPadding();
   }

   private int effectiveClearanceRadius(PlotSlot slot, LevelIslandExpansionPlacementService.PlacementFootprint footprint) {
      return slot.clearanceRadius() + footprint.spacingPadding();
   }

   private List<BlockPos> candidates(BlockPos preferred, int radius) {
      ArrayList<BlockPos> candidates = new ArrayList<>();
      candidates.add(preferred);

      for (int ring = 1; ring <= radius; ring++) {
         int minX = -ring;
         int maxX = ring;
         int minZ = -ring;
         int maxZ = ring;

         for (int dz = minZ; dz <= maxZ; dz++) {
            candidates.add(preferred.m_7918_(minX, 0, dz));
         }

         for (int dx = minX + 1; dx <= maxX; dx++) {
            candidates.add(preferred.m_7918_(dx, 0, maxZ));
         }

         for (int dz = maxZ - 1; dz >= minZ; dz--) {
            candidates.add(preferred.m_7918_(maxX, 0, dz));
         }

         for (int dx = maxX - 1; dx > minX; dx--) {
            candidates.add(preferred.m_7918_(dx, 0, minZ));
         }
      }

      return candidates;
   }

   private boolean canPlaceAt(IslandState island, BlockPos anchor, LevelIslandExpansionPlacementService.PlacementFootprint footprint, int clearanceRadius) {
      LevelIslandExpansionPlacementService.WorldFootprintBounds candidateBounds = footprint.worldBounds(anchor);

      for (BlockPos relative : footprint.relativeCells()) {
         BlockPos worldPos = anchor.m_121955_(relative);
         if (!this.level.m_46749_(worldPos)) {
            return false;
         }

         BuildingFootprintCell owner = this.footprintIndex.findCell(worldPos).orElse(null);
         if (owner != null) {
            return false;
         }

         BlockState blockState = this.level.m_8055_(worldPos);
         if (!this.isCandidateReplaceable(blockState, anchor.m_123342_(), worldPos.m_123342_())) {
            return false;
         }
      }

      if (clearanceRadius <= 0) {
         return this.isClearOfIslandBuildings(island, candidateBounds);
      } else {
         LevelIslandExpansionPlacementService.WorldFootprintBounds expandedBounds = candidateBounds.expandHorizontal(clearanceRadius);
         return this.isClearOfOtherBuildings(expandedBounds) && this.isClearOfIslandBuildings(island, expandedBounds);
      }
   }

   private boolean isClearOfOtherBuildings(LevelIslandExpansionPlacementService.WorldFootprintBounds expandedBounds) {
      LinkedHashSet<BuildingId> nearbyBuildings = new LinkedHashSet<>();

      for (long chunkLong : this.coveringChunks(expandedBounds)) {
         for (BuildingFootprint footprint : this.footprintIndex.findBuildingsInChunk(chunkLong)) {
            if (nearbyBuildings.add(footprint.buildingId())
               && expandedBounds.intersectsHorizontal(LevelIslandExpansionPlacementService.WorldFootprintBounds.from(footprint.occupiedCells()))) {
               return false;
            }
         }
      }

      return true;
   }

   private boolean isClearOfIslandBuildings(IslandState island, LevelIslandExpansionPlacementService.WorldFootprintBounds expandedBounds) {
      for (BuildingInstance building : island.buildingValues()) {
         LevelIslandExpansionPlacementService.WorldFootprintBounds buildingBounds = this.boundsForBuilding(building);
         if (buildingBounds != null && expandedBounds.intersectsHorizontal(buildingBounds)) {
            return false;
         }
      }

      return true;
   }

   private LevelIslandExpansionPlacementService.WorldFootprintBounds boundsForBuilding(BuildingInstance building) {
      if (building == null) {
         return null;
      } else {
         String blueprintId = building.blueprintStageId();
         if (blueprintId != null && !blueprintId.isBlank()) {
            Optional<BlueprintLayout> layout = this.blueprintLoader.load(blueprintId);
            if (layout.isEmpty()) {
               BlockPos anchor = building.anchorPos();
               return new LevelIslandExpansionPlacementService.WorldFootprintBounds(
                  anchor.m_123341_(), anchor.m_123342_(), anchor.m_123343_(), anchor.m_123341_(), anchor.m_123342_(), anchor.m_123343_()
               );
            } else {
               LinkedHashSet<BlockPos> occupied = new LinkedHashSet<>();

               for (BlueprintCell cell : this.blueprintLoader.rotate(layout.get(), building.rotation()).values()) {
                  occupied.add(building.anchorPos().m_121955_(cell.relativePos()));
               }

               if (occupied.isEmpty()) {
                  occupied.add(building.anchorPos());
               }

               return LevelIslandExpansionPlacementService.WorldFootprintBounds.from(occupied);
            }
         } else {
            BlockPos anchor = building.anchorPos();
            return new LevelIslandExpansionPlacementService.WorldFootprintBounds(
               anchor.m_123341_(), anchor.m_123342_(), anchor.m_123343_(), anchor.m_123341_(), anchor.m_123342_(), anchor.m_123343_()
            );
         }
      }
   }

   private List<Long> coveringChunks(LevelIslandExpansionPlacementService.WorldFootprintBounds bounds) {
      ArrayList<Long> chunks = new ArrayList<>();
      int minChunkX = bounds.minX() >> 4;
      int maxChunkX = bounds.maxX() >> 4;
      int minChunkZ = bounds.minZ() >> 4;
      int maxChunkZ = bounds.maxZ() >> 4;

      for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
         for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            chunks.add(ChunkPos.m_45589_(chunkX, chunkZ));
         }
      }

      return chunks;
   }

   private boolean isCandidateReplaceable(BlockState state, int anchorY, int worldY) {
      if (state.m_60795_() || state.m_247087_() || !state.m_60819_().m_76178_()) {
         return true;
      } else {
         return worldY > anchorY
            ? false
            : state.m_204336_(BlockTags.f_144274_)
               || state.m_204336_(BlockTags.f_13029_)
               || state.m_60713_(Blocks.f_50069_)
               || state.m_60713_(Blocks.f_49994_)
               || state.m_60713_(Blocks.f_50129_)
               || state.m_60713_(Blocks.f_50440_)
               || state.m_60713_(Blocks.f_50195_)
               || state.m_60713_(Blocks.f_50599_)
               || state.m_60713_(Blocks.f_50546_);
      }
   }

   private static record PlacementFootprint(
      Set<BlockPos> relativeCells, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int width, int depth, int spacingPadding
   ) {
      private static LevelIslandExpansionPlacementService.PlacementFootprint of(Set<BlockPos> relativeCells) {
         int minX = Integer.MAX_VALUE;
         int minY = Integer.MAX_VALUE;
         int minZ = Integer.MAX_VALUE;
         int maxX = Integer.MIN_VALUE;
         int maxY = Integer.MIN_VALUE;
         int maxZ = Integer.MIN_VALUE;

         for (BlockPos relative : relativeCells) {
            minX = Math.min(minX, relative.m_123341_());
            minY = Math.min(minY, relative.m_123342_());
            minZ = Math.min(minZ, relative.m_123343_());
            maxX = Math.max(maxX, relative.m_123341_());
            maxY = Math.max(maxY, relative.m_123342_());
            maxZ = Math.max(maxZ, relative.m_123343_());
         }

         int width = maxX - minX + 1;
         int depth = maxZ - minZ + 1;
         int spacingPadding = Math.max(0, Math.max(width, depth) / 2);
         return new LevelIslandExpansionPlacementService.PlacementFootprint(
            Set.copyOf(relativeCells), minX, minY, minZ, maxX, maxY, maxZ, width, depth, spacingPadding
         );
      }

      private LevelIslandExpansionPlacementService.WorldFootprintBounds worldBounds(BlockPos anchor) {
         return new LevelIslandExpansionPlacementService.WorldFootprintBounds(
            anchor.m_123341_() + this.minX,
            anchor.m_123342_() + this.minY,
            anchor.m_123343_() + this.minZ,
            anchor.m_123341_() + this.maxX,
            anchor.m_123342_() + this.maxY,
            anchor.m_123343_() + this.maxZ
         );
      }
   }

   private static record WorldFootprintBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
      private static LevelIslandExpansionPlacementService.WorldFootprintBounds from(Set<BlockPos> occupiedCells) {
         int minX = Integer.MAX_VALUE;
         int minY = Integer.MAX_VALUE;
         int minZ = Integer.MAX_VALUE;
         int maxX = Integer.MIN_VALUE;
         int maxY = Integer.MIN_VALUE;
         int maxZ = Integer.MIN_VALUE;

         for (BlockPos cell : occupiedCells) {
            minX = Math.min(minX, cell.m_123341_());
            minY = Math.min(minY, cell.m_123342_());
            minZ = Math.min(minZ, cell.m_123343_());
            maxX = Math.max(maxX, cell.m_123341_());
            maxY = Math.max(maxY, cell.m_123342_());
            maxZ = Math.max(maxZ, cell.m_123343_());
         }

         return new LevelIslandExpansionPlacementService.WorldFootprintBounds(minX, minY, minZ, maxX, maxY, maxZ);
      }

      private LevelIslandExpansionPlacementService.WorldFootprintBounds expandHorizontal(int radius) {
         return new LevelIslandExpansionPlacementService.WorldFootprintBounds(
            this.minX - radius, this.minY, this.minZ - radius, this.maxX + radius, this.maxY, this.maxZ + radius
         );
      }

      private boolean intersectsHorizontal(LevelIslandExpansionPlacementService.WorldFootprintBounds other) {
         return this.minX <= other.maxX && this.maxX >= other.minX && this.minZ <= other.maxZ && this.maxZ >= other.minZ;
      }
   }
}
