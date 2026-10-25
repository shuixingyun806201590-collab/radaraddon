package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.ProjectionJob;
import com.verr1.taov.experimental_island.world.ProjectionPlan;
import java.util.Objects;

public record ProjectionJobExecutionView(IslandState island, BuildingInstance building, BuildingDefinition definition, ProjectionJob job, ProjectionPlan plan) {
   public ProjectionJobExecutionView(IslandState island, BuildingInstance building, BuildingDefinition definition, ProjectionJob job, ProjectionPlan plan) {
      island = Objects.requireNonNull(island);
      building = Objects.requireNonNull(building);
      definition = Objects.requireNonNull(definition);
      job = Objects.requireNonNull(job);
      plan = Objects.requireNonNull(plan);
      this.island = island;
      this.building = building;
      this.definition = definition;
      this.job = job;
      this.plan = plan;
   }
}
