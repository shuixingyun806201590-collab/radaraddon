package com.verr1.taov.experimental_ai.navigation.planner.model;

public record AirPlannerResult(
   long requestId,
   long worldEpoch,
   boolean success,
   boolean partial,
   String status,
   AirGuidePath guidePath,
   int expandedNodes,
   int generatedNodes,
   long elapsedNanos
) {
   public AirPlannerResult(
      long requestId,
      long worldEpoch,
      boolean success,
      boolean partial,
      String status,
      AirGuidePath guidePath,
      int expandedNodes,
      int generatedNodes,
      long elapsedNanos
   ) {
      status = status == null ? "unknown" : status;
      guidePath = guidePath == null ? AirGuidePath.empty() : guidePath;
      this.requestId = requestId;
      this.worldEpoch = worldEpoch;
      this.success = success;
      this.partial = partial;
      this.status = status;
      this.guidePath = guidePath;
      this.expandedNodes = expandedNodes;
      this.generatedNodes = generatedNodes;
      this.elapsedNanos = elapsedNanos;
   }

   public static AirPlannerResult empty() {
      return new AirPlannerResult(0L, 0L, false, false, "empty", AirGuidePath.empty(), 0, 0, 0L);
   }

   public static AirPlannerResult failed(AirPlannerRequest request, String status, long elapsedNanos) {
      return new AirPlannerResult(request.requestId(), request.worldEpoch(), false, false, status, AirGuidePath.empty(), 0, 0, elapsedNanos);
   }

   public boolean isUsable() {
      return !this.guidePath.isEmpty() && (this.success || this.partial);
   }
}
