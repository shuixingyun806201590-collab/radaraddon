package com.verr1.taov.experimental_island.sim.processors;

import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingLifecycleState;
import com.verr1.taov.experimental_island.domain.ProjectionExecutionMode;
import com.verr1.taov.experimental_island.domain.ProjectionJob;
import com.verr1.taov.experimental_island.sim.IslandProcessor;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationFrame;
import com.verr1.taov.experimental_island.sim.handlers.IslandBuildingHandler;
import com.verr1.taov.experimental_island.world.BuildingInspectionResult;
import java.awt.Color;

public final class RepairProcessor implements IslandProcessor {
   @Override
   public String id() {
      return "repair";
   }

   @Override
   public void process(IslandSimulationFrame frame, IslandSimulationContext context) {
      if (frame.island().runtimeFlags().allowRepair()) {
         for (BuildingId buildingId : context.dirtyBuildingTracker().drain(frame.island().id())) {
            BuildingInstance building = frame.island().findBuilding(buildingId).orElse(null);
            if (building == null) {
               context.debugService()
                  .record(
                     context.gameTime(),
                     1,
                     IslandDebugChannel.REPAIR,
                     frame.island().id(),
                     buildingId,
                     null,
                     "repair.inspect",
                     "dirty building no longer exists"
                  );
            } else if (building.state() != BuildingLifecycleState.PLANNED
               && building.state() != BuildingLifecycleState.UNDER_CONSTRUCTION
               && building.state() != BuildingLifecycleState.UNDER_REPAIR) {
               BuildingDefinition definition = context.definitions().findBuilding(building.definitionId()).orElse(null);
               if (definition == null) {
                  context.debugService()
                     .record(
                        context.gameTime(),
                        1,
                        IslandDebugChannel.REPAIR,
                        frame.island().id(),
                        building.id(),
                        null,
                        "repair.inspect",
                        "missing definition %s",
                        building.definitionId()
                     );
               } else {
                  BuildingInspectionResult inspection = context.buildingInspectionService().inspect(building, definition);
                  if (!inspection.complete()) {
                     context.debugService()
                        .record(
                           context.gameTime(),
                           1,
                           IslandDebugChannel.REPAIR,
                           frame.island().id(),
                           building.id(),
                           null,
                           "repair.inspect",
                           "inspection incomplete, re-queue dirty building"
                        );
                     context.dirtyBuildingTracker().markDirty(frame.island().id(), building.id());
                  } else {
                     building.setInspectedIntegrity(inspection.integrity());
                     if (inspection.healthy()) {
                        context.debugService()
                           .record(
                              context.gameTime(),
                              1,
                              IslandDebugChannel.REPAIR,
                              frame.island().id(),
                              building.id(),
                              null,
                              "repair.inspect",
                              "building healthy integrity=%.3f",
                              inspection.integrity()
                           );
                     } else {
                        context.debugService()
                           .record(
                              context.gameTime(),
                              2,
                              IslandDebugChannel.REPAIR,
                              frame.island().id(),
                              building.id(),
                              null,
                              "repair.inspect",
                              "damage detected integrity=%.3f mismatched=%d",
                              inspection.integrity(),
                              inspection.mismatchedCells().size()
                           );
                        context.debugService()
                           .point(
                              2,
                              IslandDebugChannel.REPAIR,
                              frame.island().id(),
                              "building:" + building.id().value() + ":damage-anchor",
                              building.anchorPos(),
                              Color.ORANGE,
                              5
                           );
                        context.debugService()
                           .cells(
                              1,
                              IslandDebugChannel.REPAIR,
                              frame.island().id(),
                              "building:" + building.id().value() + ":damage",
                              inspection.mismatchedCells(),
                              Color.ORANGE,
                              4,
                              96
                           );
                        IslandBuildingHandler handler = context.handlers().get(definition.handlerId());
                        this.queueDefaultRepair(frame, building, definition, inspection, handler, context);
                     }
                  }
               }
            } else {
               context.debugService()
                  .record(
                     context.gameTime(),
                     1,
                     IslandDebugChannel.REPAIR,
                     frame.island().id(),
                     building.id(),
                     null,
                     "repair.inspect",
                     "skip inspection while state=%s, keep dirty for later",
                     building.state().name().toLowerCase()
                  );
               context.dirtyBuildingTracker().markDirty(frame.island().id(), building.id());
            }
         }
      }
   }

   private void queueDefaultRepair(
      IslandSimulationFrame frame,
      BuildingInstance building,
      BuildingDefinition definition,
      BuildingInspectionResult inspection,
      IslandBuildingHandler handler,
      IslandSimulationContext context
   ) {
      ProjectionJob existing = frame.island().findRepairJob(building.id()).orElse(null);
      if (existing != null) {
         existing.addTargetCells(inspection.mismatchedCells());
         if (!existing.isPrepared()) {
            existing.advancePreparation(1.0);
         }

         building.beginRepair();
         context.debugService()
            .record(
               context.gameTime(),
               2,
               IslandDebugChannel.REPAIR,
               frame.island().id(),
               building.id(),
               existing.id(),
               "repair.queue",
               "updated repair job targets=%d priority=%d",
               existing.targetCells().size(),
               existing.priority()
            );
      } else {
         ProjectionJob repairJob = ProjectionJob.repair(
            building.id(),
            definition.id(),
            inspection.mismatchedCells(),
            definition.repairCosts(),
            1.0,
            Math.max(1, handler.repairPriority(frame, building, context)),
            frame.island().runtimeFlags().instantProjectionJobs() ? ProjectionExecutionMode.IMMEDIATE : ProjectionExecutionMode.STAGED
         );
         building.beginRepair();
         frame.island().queueProjectionJob(repairJob);
         context.debugService()
            .record(
               context.gameTime(),
               3,
               IslandDebugChannel.REPAIR,
               frame.island().id(),
               building.id(),
               repairJob.id(),
               "repair.queue",
               "queued repair job targets=%d priority=%d mode=%s",
               inspection.mismatchedCells().size(),
               repairJob.priority(),
               repairJob.executionMode().name().toLowerCase()
            );
      }
   }
}
