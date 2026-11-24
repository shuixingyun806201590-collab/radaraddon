package com.verr1.taov.experimental_ai.navigation.service.waiting;

public record AirWaitingManeuverSnapshot(
   String maneuverKey,
   String typeId,
   int phaseIndex,
   long phaseStartedTick,
   double anchorX,
   double anchorY,
   double anchorZ,
   boolean clockwise,
   boolean stable,
   String reason
) {
   public AirWaitingManeuverSnapshot(
      String maneuverKey,
      String typeId,
      int phaseIndex,
      long phaseStartedTick,
      double anchorX,
      double anchorY,
      double anchorZ,
      boolean clockwise,
      boolean stable,
      String reason
   ) {
      maneuverKey = maneuverKey == null ? "" : maneuverKey;
      typeId = typeId == null ? "unknown" : typeId;
      phaseIndex = Math.max(0, phaseIndex);
      reason = reason == null ? "unknown" : reason;
      this.maneuverKey = maneuverKey;
      this.typeId = typeId;
      this.phaseIndex = phaseIndex;
      this.phaseStartedTick = phaseStartedTick;
      this.anchorX = anchorX;
      this.anchorY = anchorY;
      this.anchorZ = anchorZ;
      this.clockwise = clockwise;
      this.stable = stable;
      this.reason = reason;
   }

   public static AirWaitingManeuverSnapshot idle(String reason) {
      return new AirWaitingManeuverSnapshot("", "idle", 0, Long.MIN_VALUE, 0.0, 0.0, 0.0, false, false, reason == null ? "idle" : reason);
   }
}
