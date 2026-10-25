package com.verr1.taov.experimental_ai.navigation.intent.standoff;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import org.joml.Vector3d;

public record FlatStandOffIntentState(
   AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, Vector3d chosenEscapeDirection, String chosenPattern
) implements AirIntentState {
   public FlatStandOffIntentState(
      AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, Vector3d chosenEscapeDirection, String chosenPattern
   ) {
      chosenEscapeDirection = chosenEscapeDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(chosenEscapeDirection);
      if (chosenEscapeDirection.lengthSquared() < 1.0E-8) {
         chosenEscapeDirection.set(0.0, 0.0, 1.0);
      } else {
         chosenEscapeDirection.normalize();
      }

      chosenPattern = chosenPattern != null && !chosenPattern.isBlank() ? chosenPattern : "away";
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.chosenEscapeDirection = chosenEscapeDirection;
      this.chosenPattern = chosenPattern;
   }
}
