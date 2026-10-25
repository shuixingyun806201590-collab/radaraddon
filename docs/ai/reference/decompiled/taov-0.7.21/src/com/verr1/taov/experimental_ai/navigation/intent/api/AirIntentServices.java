package com.verr1.taov.experimental_ai.navigation.intent.api;

import com.verr1.taov.experimental_ai.navigation.intent.registry.AirIntentLookup;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryService;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQueryService;
import com.verr1.taov.experimental_ai.navigation.service.planner.AirAsyncPlannerService;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatService;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingService;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirPathTrackingService;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetTrackHistoryService;
import com.verr1.taov.experimental_ai.navigation.service.waiting.AirWaitingManeuverService;
import java.util.Optional;

public interface AirIntentServices extends AirIntentLookup {
   default Optional<AirTerrainSamplingService> terrainSampling() {
      return this.get(AirTerrainSamplingService.class);
   }

   default Optional<AirAsyncPlannerService> planner() {
      return this.get(AirAsyncPlannerService.class);
   }

   default Optional<AirWaitingManeuverService> waitingManeuvers() {
      return this.get(AirWaitingManeuverService.class);
   }

   default Optional<AirPathTrackingService> pathTracking() {
      return this.get(AirPathTrackingService.class);
   }

   default Optional<AirTargetTrackHistoryService> targetTrackHistory() {
      return this.get(AirTargetTrackHistoryService.class);
   }

   default Optional<AirAvoidanceQueryService> avoidance() {
      return this.get(AirAvoidanceQueryService.class);
   }

   default Optional<AirProjectileThreatService> projectileThreats() {
      return this.get(AirProjectileThreatService.class);
   }

   default Optional<AirPassabilityQueryService> passability() {
      return this.get(AirPassabilityQueryService.class);
   }

   default String debugSummary() {
      return this.getClass().getSimpleName();
   }
}
