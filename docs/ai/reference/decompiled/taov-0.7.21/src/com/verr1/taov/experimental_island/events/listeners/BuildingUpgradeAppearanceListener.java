package com.verr1.taov.experimental_island.events.listeners;

import com.verr1.taov.experimental_island.defs.BlueprintReference;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.PlotSlotId;
import com.verr1.taov.experimental_island.domain.ProjectionExecutionMode;
import com.verr1.taov.experimental_island.domain.ProjectionJob;
import com.verr1.taov.experimental_island.domain.ProjectionJobKind;
import com.verr1.taov.experimental_island.events.BuildingUpgradedEvent;
import com.verr1.taov.experimental_island.events.IslandEventListener;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;

public final class BuildingUpgradeAppearanceListener implements IslandEventListener<BuildingUpgradedEvent> {
   @Override
   public Class<BuildingUpgradedEvent> eventType() {
      return BuildingUpgradedEvent.class;
   }

   public void onEvent(BuildingUpgradedEvent event, IslandSimulationFrame frame, IslandSimulationContext context) {
      BuildingInstance building = frame.island().findBuilding(event.buildingId()).orElse(null);
      if (building != null) {
         BuildingDefinition definition = context.definitions().findBuilding(event.definitionId()).orElse(null);
         if (definition != null) {
            BlueprintReference targetBlueprint = definition.blueprintForLevel(event.newLevel()).orElse(null);
            if (targetBlueprint != null && !targetBlueprint.blueprintId().equals(building.blueprintStageId())) {
               building.beginUpgrade();
               frame.island().removeProjectionConstructionJobsForBuilding(event.buildingId());
               frame.island()
                  .queueProjectionJob(
                     ProjectionJob.construction(
                        ProjectionJobKind.APPEARANCE_UPGRADE,
                        event.buildingId(),
                        definition.id(),
                        PlotSlotId.of("upgrade:" + event.buildingId().value()),
                        targetBlueprint.stageIndex(),
                        definition.constructionCosts(),
                        1.0,
                        100 + event.newLevel(),
                        targetBlueprint.blueprintId(),
                        frame.island().runtimeFlags().instantProjectionJobs() ? ProjectionExecutionMode.IMMEDIATE : ProjectionExecutionMode.STAGED
                     )
                  );
            }
         }
      }
   }
}
