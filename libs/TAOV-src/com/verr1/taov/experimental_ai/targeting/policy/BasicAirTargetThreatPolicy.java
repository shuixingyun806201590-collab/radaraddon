package com.verr1.taov.experimental_ai.targeting.policy;

import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.foundation.threat_eval.ShipThreatService;
import com.verr1.taov.foundation.threat_eval.ShipThreatSnapshot;
import com.verr1.taov.unstable.AIServer;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

@AIConfigScope("targeting.threat")
public final class BasicAirTargetThreatPolicy implements AirTargetThreatPolicy {
   @AIParam(
      key = "offensiveWeight",
      description = "Threat multiplier for offensive ship blocks.",
      min = 0.0
   )
   private double offensiveWeight = 1.0;
   @AIParam(
      key = "resourceWeight",
      description = "Threat multiplier for resource ship blocks.",
      min = 0.0
   )
   private double resourceWeight = 0.0;
   @AIParam(
      key = "weaknessWeight",
      description = "Threat multiplier for weak ship infrastructure.",
      min = 0.0
   )
   private double weaknessWeight = 0.0;
   @AIParam(
      key = "minIntrinsicThreat",
      description = "Minimum intrinsic ship threat required before distance and motion modifiers apply.",
      min = 0.0
   )
   private double minIntrinsicThreat = 0.01;
   @AIParam(
      key = "proximityRange",
      description = "Range over which nearby threats receive urgency bonus.",
      min = 1.0
   )
   private double proximityRange = 500.0;
   @AIParam(
      key = "proximityWeight",
      description = "Bonus applied as a threatening ship gets closer.",
      min = 0.0
   )
   private double proximityWeight = 4.0;
   @AIParam(
      key = "closingSpeedWeight",
      description = "Bonus per block/tick of relative closing speed.",
      min = 0.0
   )
   private double closingSpeedWeight = 0.05;
   @AIParam(
      key = "stickinessBonus",
      description = "Bonus applied to keep the currently selected threat."
   )
   private double stickinessBonus = 2.0;

   @Override
   public double scoreThreat(
      AirTargetCandidate candidate, AirTargetCandidate currentThreat, AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception
   ) {
      ServerShip ship = this.resolveShip(candidate);
      if (ship == null) {
         return Double.NEGATIVE_INFINITY;
      } else {
         ShipThreatSnapshot snapshot = ShipThreatService.getLatestOrSchedule(ship);
         double intrinsicThreat = Math.log1p(snapshot.offensiveScore()) * Math.max(0.0, this.offensiveWeight)
            + Math.log1p(snapshot.resourceScore()) * Math.max(0.0, this.resourceWeight)
            + Math.log1p(snapshot.weaknessScore()) * Math.max(0.0, this.weaknessWeight);
         if (intrinsicThreat < this.minIntrinsicThreat) {
            return Double.NEGATIVE_INFINITY;
         } else {
            Vector3d relative = candidate.target().position().sub(sense.position(), new Vector3d());
            double distance = relative.length();
            double proximity = Math.max(0.0, 1.0 - distance / Math.max(1.0, this.proximityRange));
            Vector3d relativeDir = relative.lengthSquared() < 1.0E-8 ? new Vector3d(sense.front()) : relative.normalize(new Vector3d());
            Vector3d relativeVelocity = candidate.target().velocity().sub(sense.velocity(), new Vector3d());
            double closingSpeed = Math.max(0.0, -relativeVelocity.dot(relativeDir));
            double score = intrinsicThreat + this.proximityWeight * proximity;
            score += this.closingSpeedWeight * closingSpeed;
            if (currentThreat != null && currentThreat.key().equals(candidate.key())) {
               score += this.stickinessBonus;
            }

            return score;
         }
      }
   }

   private ServerShip resolveShip(AirTargetCandidate candidate) {
      if (candidate != null && "server_ship".equals(candidate.sourceId())) {
         long shipId = this.resolveShipId(candidate);
         return shipId > 0L && AIServer.MANAGER != null ? AIServer.MANAGER.getShipOf(shipId).orElse(null) : null;
      } else {
         return null;
      }
   }

   private long resolveShipId(AirTargetCandidate candidate) {
      if (candidate.target() instanceof AITarget aiTarget) {
         return aiTarget.latestSelectedShip();
      } else {
         String key = candidate.key();
         if (key != null && key.startsWith("ship:")) {
            try {
               return Long.parseLong(key.substring("ship:".length()));
            } catch (NumberFormatException var4) {
               return -1L;
            }
         } else {
            return -1L;
         }
      }
   }
}
