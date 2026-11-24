package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import org.jetbrains.annotations.Nullable;

public record DogfightTacticalScale(
   double idealSpeed, double nominalTurnRate, double currentTurnRate, double referenceTurnRate, double turnRadius, double quarterTurnTime, double halfTurnTime
) {
   public DogfightTacticalScale(
      double idealSpeed,
      double nominalTurnRate,
      double currentTurnRate,
      double referenceTurnRate,
      double turnRadius,
      double quarterTurnTime,
      double halfTurnTime
   ) {
      idealSpeed = Math.max(1.0, idealSpeed);
      nominalTurnRate = Math.max(0.001, nominalTurnRate);
      currentTurnRate = Math.max(0.001, currentTurnRate);
      referenceTurnRate = Math.max(0.001, referenceTurnRate);
      turnRadius = Math.max(1.0, turnRadius);
      quarterTurnTime = Math.max(0.001, quarterTurnTime);
      halfTurnTime = Math.max(0.001, halfTurnTime);
      this.idealSpeed = idealSpeed;
      this.nominalTurnRate = nominalTurnRate;
      this.currentTurnRate = currentTurnRate;
      this.referenceTurnRate = referenceTurnRate;
      this.turnRadius = turnRadius;
      this.quarterTurnTime = quarterTurnTime;
      this.halfTurnTime = halfTurnTime;
   }

   public static DogfightTacticalScale capture(@Nullable AirSenseFrame sense, @Nullable IAirParamsContext params, DogfightTransitionConfig config) {
      double idealSpeed = params != null
         ? Math.max(1.0, params.idealSpeed())
         : Math.max(1.0, sense == null ? 0.0 : Math.max(sense.idealSpeed(), sense.speed()));
      double nominalTurnRate = params != null
         ? Math.hypot(params.maxPitchOmega(), params.maxYawOmega())
         : Math.max(0.12, sense == null ? 0.12 : sense.angularVelocity().length());
      nominalTurnRate = Math.max(0.12, nominalTurnRate);
      double currentTurnRate = params != null && sense != null && sense.quaternionToWorld() != null
         ? AIAirForceInducer.wm(sense.velocity(), sense.angularVelocity(), sense.quaternionToWorld(), params)
         : nominalTurnRate;
      currentTurnRate = Math.max(0.12, currentTurnRate);
      double blendedTurnRate = VecMath.lerp(config.omegaBlend(), nominalTurnRate, currentTurnRate);
      double referenceTurnRate = Math.max(nominalTurnRate * config.omegaFloorRatio(), blendedTurnRate);
      double turnRadius = idealSpeed / referenceTurnRate;
      return new DogfightTacticalScale(
         idealSpeed, nominalTurnRate, currentTurnRate, referenceTurnRate, turnRadius, (Math.PI / 2) / referenceTurnRate, Math.PI / referenceTurnRate
      );
   }
}
