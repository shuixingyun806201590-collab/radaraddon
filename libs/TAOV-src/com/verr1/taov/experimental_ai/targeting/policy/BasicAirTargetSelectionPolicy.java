package com.verr1.taov.experimental_ai.targeting.policy;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import org.joml.Vector3d;

@AIConfigScope("targeting.policy")
public final class BasicAirTargetSelectionPolicy implements AirTargetSelectionPolicy {
   @AIParam(
      key = "distanceWeight",
      description = "Penalty applied per block of target distance.",
      min = 0.0
   )
   private double distanceWeight = 0.015;
   @AIParam(
      key = "forwardWeight",
      description = "Bonus for targets that are already near the current nose direction.",
      min = 0.0
   )
   private double forwardWeight = 6.0;
   @AIParam(
      key = "groundBonus",
      description = "Bonus applied to ground targets."
   )
   private double groundBonus = 6.0;
   @AIParam(
      key = "seaBonus",
      description = "Bonus applied to sea targets."
   )
   private double seaBonus = 2.5;
   @AIParam(
      key = "slowBonus",
      description = "Bonus applied to slow targets."
   )
   private double slowBonus = 4.0;
   @AIParam(
      key = "bigBonus",
      description = "Bonus applied to large targets."
   )
   private double bigBonus = 2.0;
   @AIParam(
      key = "stickinessBonus",
      description = "Bonus applied to keep the currently selected target."
   )
   private double stickinessBonus = 5.0;
   @AIParam(
      key = "cooldownLeadWeight",
      description = "Penalty for targets whose distance mismatches the bomb cooldown travel distance.",
      min = 0.0
   )
   private double cooldownLeadWeight = 0.025;

   @Override
   public double score(
      AirTargetCandidate candidate, AirTargetCandidate currentSelection, AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception
   ) {
      Vector3d relative = candidate.target().position().sub(sense.position(), new Vector3d());
      double distance = relative.length();
      Vector3d forward = new Vector3d(sense.front());
      if (forward.lengthSquared() < 1.0E-8) {
         forward.set(0.0, 0.0, 1.0);
      } else {
         forward.normalize();
      }

      Vector3d relativeDir = relative.lengthSquared() < 1.0E-8 ? new Vector3d(forward) : relative.normalize(new Vector3d());
      double forwardDot = Math.max(-1.0, Math.min(1.0, forward.dot(relativeDir)));
      double score = candidate.priorityBias();
      score -= this.distanceWeight * distance;
      score += this.forwardWeight * Math.max(0.0, forwardDot);
      if (candidate.profile().ground()) {
         score += this.groundBonus;
      }

      if (candidate.profile().sea()) {
         score += this.seaBonus;
      }

      if (candidate.profile().slow()) {
         score += this.slowBonus;
      }

      if (candidate.profile().big()) {
         score += this.bigBonus;
      }

      if (currentSelection != null && currentSelection.key().equals(candidate.key())) {
         score += this.stickinessBonus;
      }

      AirWeaponView weapon = entity == null ? null : entity.selectBombWeapon();
      if (weapon != null) {
         double referenceSpeed = Math.max(1.0, Math.max(sense.speed(), sense.idealSpeed()));
         double desiredDistance = Math.max(0.0, (double)weapon.readiness().cooldownTicks()) * 0.05 * referenceSpeed;
         score -= this.cooldownLeadWeight * Math.abs(distance - desiredDistance);
      }

      return score;
   }
}
