package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.defs.ExpansionRule;
import com.verr1.taov.experimental_island.defs.IslandArchetype;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.ConstructionJob;
import com.verr1.taov.experimental_island.domain.ConstructionJobKind;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlot;
import com.verr1.taov.experimental_island.domain.PlotSlotId;
import com.verr1.taov.experimental_island.domain.ProjectionExecutionMode;
import com.verr1.taov.experimental_island.gameplay.StandardIslandContent;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;

public final class ExpansionProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "expansion";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      if (frame.island().runtimeFlags().allowExpansion()) {
         IslandArchetype archetype = context.definitions().findArchetype(frame.island().archetypeId()).orElse(null);
         if (archetype != null) {
            for (Entry<String, ExpansionRule> entry : archetype.expansionGraph().rules().entrySet()) {
               PlotSlot slot = frame.island().findPlotSlot(PlotSlotId.of(entry.getKey())).orElse(null);
               if (slot != null && !slot.isOccupied() && !this.hasPendingConstruction(frame.island(), slot.id())) {
                  ExpansionRule rule = entry.getValue();
                  if (this.isRuleSatisfied(frame.island(), rule, context)) {
                     BuildingDefinition definition = this.pickDefinition(frame.island(), slot, context).orElse(null);
                     if (definition != null
                        && StandardIslandContent.queueConstructionJobForSlot(
                           frame.island(),
                           definition.id(),
                           slot.id(),
                           1,
                           context.definitions(),
                           this.projectionExecutionMode(frame.island()),
                           ConstructionJobKind.EXPANSION
                        )) {
                        frame.island()
                           .findConstructionJobBySlot(slot.id())
                           .ifPresent(
                              job -> context.debugService()
                                    .record(
                                       context.gameTime(),
                                       3,
                                       IslandDebugChannel.SIMULATION,
                                       frame.island().id(),
                                       job.buildingId(),
                                       job.id(),
                                       "expansion.queue",
                                       "queued expansion definition=%s slot=%s tags=%s mode=%s",
                                       definition.id(),
                                       slot.id().value(),
                                       slot.allowedTags(),
                                       job.executionMode().name().toLowerCase()
                                    )
                           );
                        return;
                     }
                  }
               }
            }
         }
      }
   }

   private ProjectionExecutionMode projectionExecutionMode(IslandState island) {
      return island.runtimeFlags().instantProjectionJobs() ? ProjectionExecutionMode.IMMEDIATE : ProjectionExecutionMode.STAGED;
   }

   private boolean hasPendingConstruction(IslandState island, PlotSlotId slotId) {
      for (ConstructionJob job : island.constructionJobs()) {
         if (job.targetSlotId().equals(slotId)) {
            return true;
         }
      }

      return false;
   }

   private boolean isRuleSatisfied(IslandState island, ExpansionRule rule, IslandSimulationContext context) {
      if (island.islandTier() < rule.minimumIslandTier()) {
         return false;
      } else if (island.development() < rule.minimumDevelopment()) {
         return false;
      } else {
         for (String slotId : rule.requiredSlotIds()) {
            PlotSlot slot = island.findPlotSlot(PlotSlotId.of(slotId)).orElse(null);
            if (slot == null || !slot.isOccupied()) {
               return false;
            }
         }

         for (String tag : rule.requiredBuildingTags()) {
            if (!this.hasBuildingWithTag(island, tag, context)) {
               return false;
            }
         }

         return true;
      }
   }

   private boolean hasBuildingWithTag(IslandState island, String tag, IslandSimulationContext context) {
      for (BuildingInstance building : island.buildingValues()) {
         if (building.level() > 0) {
            if (tag == null || tag.isBlank()) {
               return true;
            }

            if (building.definitionId().equals(tag)) {
               return true;
            }

            BuildingDefinition definition = context.definitions().findBuilding(building.definitionId()).orElse(null);
            if (definition != null && definition.tags().contains(tag)) {
               return true;
            }
         }
      }

      return false;
   }

   private Optional<BuildingDefinition> pickDefinition(IslandState island, PlotSlot slot, IslandSimulationContext context) {
      Set<String> tags = slot.allowedTags();
      if (tags.contains("industry")) {
         return context.definitions().findBuilding("taov:factory");
      } else if (tags.contains("city")) {
         return context.definitions().findBuilding("taov:trade_center");
      } else if (tags.contains("airfield")) {
         return context.definitions().findBuilding("taov:airport");
      } else if (tags.contains("waterfront")) {
         long harbors = island.buildingValues().stream().filter(building -> building.definitionId().equals("taov:harbor")).count();
         long shipyards = island.buildingValues().stream().filter(building -> building.definitionId().equals("taov:shipyard")).count();
         return harbors <= shipyards ? context.definitions().findBuilding("taov:harbor") : context.definitions().findBuilding("taov:shipyard");
      } else if (tags.contains("military")) {
         boolean hasArsenal = island.buildingValues().stream().anyMatch(building -> building.definitionId().equals("taov:arsenal"));
         return context.definitions().findBuilding(hasArsenal ? "taov:barrack" : "taov:arsenal");
      } else {
         return context.definitions()
            .buildings()
            .stream()
            .filter(definition -> slot.acceptsAny(definition.tags()) && definition.allowsAnyPlotTag(slot.allowedTags()))
            .findFirst();
      }
   }
}
