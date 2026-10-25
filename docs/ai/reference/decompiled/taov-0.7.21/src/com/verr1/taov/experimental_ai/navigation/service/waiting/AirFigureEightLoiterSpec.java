package com.verr1.taov.experimental_ai.navigation.service.waiting;

public record AirFigureEightLoiterSpec(
   double desiredSpeed,
   double anchorResetDistance,
   double orbitRadius,
   double switchFarDistance,
   double switchNearDistance,
   double radialGain,
   double verticalBlend
) implements AirWaitingManeuverSpec {
   public AirFigureEightLoiterSpec(
      double desiredSpeed,
      double anchorResetDistance,
      double orbitRadius,
      double switchFarDistance,
      double switchNearDistance,
      double radialGain,
      double verticalBlend
   ) {
      desiredSpeed = Math.max(0.0, desiredSpeed);
      anchorResetDistance = Math.max(1.0, anchorResetDistance);
      orbitRadius = Math.max(1.0, orbitRadius);
      switchFarDistance = Math.max(1.0, switchFarDistance);
      switchNearDistance = Math.max(1.0, Math.min(switchNearDistance, switchFarDistance));
      radialGain = Math.max(0.0, radialGain);
      verticalBlend = clamp01(verticalBlend);
      this.desiredSpeed = desiredSpeed;
      this.anchorResetDistance = anchorResetDistance;
      this.orbitRadius = orbitRadius;
      this.switchFarDistance = switchFarDistance;
      this.switchNearDistance = switchNearDistance;
      this.radialGain = radialGain;
      this.verticalBlend = verticalBlend;
   }

   @Override
   public String typeId() {
      return "figure_eight_loiter";
   }

   private static double clamp01(double value) {
      return Math.max(0.0, Math.min(1.0, value));
   }
}
