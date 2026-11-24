package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.blocks.experimental_island.IslandBindingBlock;
import com.verr1.taov.experimental_island.defs.BlueprintReference;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.world.BlueprintCell;
import com.verr1.taov.experimental_island.world.BlueprintLayout;
import com.verr1.taov.experimental_island.world.BuildingInspectionResult;
import com.verr1.taov.experimental_island.world.IIslandBuildingInspectionService;
import com.verr1.taov.experimental_island.world.VanillaStructureBlueprintLoader;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlocks;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class LevelIslandBuildingInspectionService implements IIslandBuildingInspectionService {
   private final ServerLevel level;
   private final VanillaStructureBlueprintLoader blueprintLoader;

   public LevelIslandBuildingInspectionService(ServerLevel level) {
      this.level = level;
      this.blueprintLoader = new VanillaStructureBlueprintLoader(level.m_7654_());
   }

   @Override
   public BuildingInspectionResult inspect(BuildingInstance building, BuildingDefinition definition) {
      Map<BlockPos, BlockState> expected = new LinkedHashMap<>();
      expected.put(building.anchorPos(), this.bindingState(definition.id(), building.rotation()));
      String blueprintId = this.resolveBlueprintId(building, definition);
      if (!blueprintId.isBlank()) {
         Optional<BlueprintLayout> layout = this.blueprintLoader.load(blueprintId);
         if (layout.isPresent()) {
            for (BlueprintCell cell : this.blueprintLoader.rotate(layout.get(), building.rotation()).values()) {
               if (!BlockPos.f_121853_.equals(cell.relativePos())) {
                  expected.put(building.anchorPos().m_121955_(cell.relativePos()), cell.state());
               }
            }
         }
      }

      LinkedHashSet<BlockPos> mismatches = new LinkedHashSet<>();

      for (Entry<BlockPos, BlockState> entry : expected.entrySet()) {
         BlockPos worldPos = entry.getKey();
         if (!this.level.m_46749_(worldPos)) {
            return BuildingInspectionResult.unavailable();
         }

         if (!this.level.m_8055_(worldPos).equals(entry.getValue())) {
            mismatches.add(worldPos);
         }
      }

      int totalExpected = Math.max(1, expected.size());
      double integrity = 1.0 - (double)mismatches.size() / (double)totalExpected;
      return new BuildingInspectionResult(true, integrity, mismatches);
   }

   private String resolveBlueprintId(BuildingInstance building, BuildingDefinition definition) {
      if (building.blueprintStageId() != null && !building.blueprintStageId().isBlank()) {
         return building.blueprintStageId();
      } else {
         BlueprintReference reference = definition.blueprintForLevel(Math.max(1, building.level())).orElse(null);
         return reference == null ? "" : reference.blueprintId();
      }
   }

   private BlockState bindingState(String definitionId, Direction rotation) {
      Block block = this.resolveBlock(definitionId);
      if (block == null) {
         block = (Block)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_CORE.get();
      }

      BlockState state = block.m_49966_();
      if (state.m_61138_(HorizontalDirectionalBlock.f_54117_)) {
         state = (BlockState)state.m_61124_(HorizontalDirectionalBlock.f_54117_, rotation == null ? Direction.SOUTH : rotation);
      }

      return state;
   }

   private Block resolveBlock(String definitionId) {
      return switch (definitionId) {
         case "taov:factory" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_FACTORY_BINDING.get();
         case "taov:arsenal" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_ARSENAL_BINDING.get();
         case "taov:harbor" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_HARBOR_BINDING.get();
         case "taov:shipyard" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_SHIPYARD_BINDING.get();
         case "taov:airport" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_AIRPORT_BINDING.get();
         case "taov:barrack" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_BARRACK_BINDING.get();
         case "taov:trade_center" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_TRADE_CENTER_BINDING.get();
         default -> null;
      };
   }
}
