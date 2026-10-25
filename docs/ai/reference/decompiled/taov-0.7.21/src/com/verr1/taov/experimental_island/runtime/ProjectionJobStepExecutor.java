package com.verr1.taov.experimental_island.runtime;

@FunctionalInterface
public interface ProjectionJobStepExecutor {
   ProjectionStepOutcome advance(ProjectionJobExecutionView var1);
}
