package com.verr1.taov.experimental_island.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ProjectionWorkflow {
   private static final ProjectionWorkflow STANDARD = new ProjectionWorkflow(
      List.of(
         ProjectionJobStep.SITE_CHECK,
         ProjectionJobStep.GROUND_PREP,
         ProjectionJobStep.REMOVE_OLD_BLOCKS,
         ProjectionJobStep.PLACE_BLOCKS,
         ProjectionJobStep.FINALIZE
      )
   );
   private final List<ProjectionJobStep> steps;

   public ProjectionWorkflow(List<ProjectionJobStep> steps) {
      this.steps = List.copyOf(Objects.requireNonNull(steps));
   }

   public static ProjectionWorkflow standard() {
      return STANDARD;
   }

   public List<ProjectionJobStep> steps() {
      return this.steps;
   }

   public Optional<ProjectionJobStep> stepAt(int index) {
      return index >= 0 && index < this.steps.size() ? Optional.of(this.steps.get(index)) : Optional.empty();
   }
}
