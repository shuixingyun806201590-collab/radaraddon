package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record DogfightRepositionIntentState(
   AirServiceSlot terrainSlot,
   AirServiceSlot avoidanceSlot,
   AirServiceSlot projectileSlot,
   long startedTick,
   int turnSign,
   int stalemateTicks,
   boolean flipArmed,
   Vector3d lastAimDirection,
   Vector3d lastEngagementNormal
) implements AirIntentState {
   public DogfightRepositionIntentState(
      AirServiceSlot terrainSlot,
      AirServiceSlot avoidanceSlot,
      AirServiceSlot projectileSlot,
      long startedTick,
      int turnSign,
      int stalemateTicks,
      boolean flipArmed,
      Vector3d lastAimDirection,
      Vector3d lastEngagementNormal
   ) {
      turnSign = sanitizeTurnSign(turnSign);
      stalemateTicks = Math.max(0, stalemateTicks);
      lastAimDirection = lastAimDirection == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(lastAimDirection, new Vector3d(0.0, 0.0, 1.0));
      lastEngagementNormal = sanitizeNormal(lastEngagementNormal);
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.startedTick = startedTick;
      this.turnSign = turnSign;
      this.stalemateTicks = stalemateTicks;
      this.flipArmed = flipArmed;
      this.lastAimDirection = lastAimDirection;
      this.lastEngagementNormal = lastEngagementNormal;
   }

   public DogfightRepositionIntentState withObservation(
      int nextTurnSign, int nextStalemateTicks, boolean nextFlipArmed, Vector3dc nextAimDirection, Vector3dc nextEngagementNormal
   ) {
      return new DogfightRepositionIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         nextTurnSign,
         nextStalemateTicks,
         nextFlipArmed,
         nextAimDirection == null ? this.lastAimDirection : new Vector3d(nextAimDirection),
         nextEngagementNormal == null ? this.lastEngagementNormal : new Vector3d(nextEngagementNormal)
      );
   }

   private static Vector3d sanitizeNormal(Vector3dc value) {
      Vector3d normal = value == null ? new Vector3d() : new Vector3d(value);
      if (normal.lengthSquared() >= 1.0E-8) {
         normal.normalize();
      }

      return normal;
   }

   private static int sanitizeTurnSign(int value) {
      if (value > 0) {
         return 1;
      } else {
         return value < 0 ? -1 : 0;
      }
   }

   @Override
   public String debugSummary() {
      return "turnSign="
         + this.turnSign
         + ", stalemateTicks="
         + this.stalemateTicks
         + ", flipArmed="
         + this.flipArmed
         + ", startedTick="
         + this.startedTick
         + ", lastAimDirection="
         + this.lastAimDirection
         + ", lastEngagementNormal="
         + this.lastEngagementNormal;
   }
}
