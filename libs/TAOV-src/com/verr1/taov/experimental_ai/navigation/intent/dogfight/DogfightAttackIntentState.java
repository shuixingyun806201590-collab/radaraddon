package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record DogfightAttackIntentState(
   AirServiceSlot historySlot,
   AirServiceSlot terrainSlot,
   AirServiceSlot avoidanceSlot,
   AirServiceSlot projectileSlot,
   long startedTick,
   Vector3d lockedAnchorPoint,
   double lockedTrackTime,
   int lockStableTicks,
   int fireLatchTicks,
   double lastClosestDistance,
   Vector3d lastAimDirection
) implements AirIntentState {
   public DogfightAttackIntentState(
      AirServiceSlot historySlot,
      AirServiceSlot terrainSlot,
      AirServiceSlot avoidanceSlot,
      AirServiceSlot projectileSlot,
      long startedTick,
      Vector3d lockedAnchorPoint,
      double lockedTrackTime,
      int lockStableTicks,
      int fireLatchTicks,
      double lastClosestDistance,
      Vector3d lastAimDirection
   ) {
      lockedAnchorPoint = lockedAnchorPoint == null ? new Vector3d() : new Vector3d(lockedAnchorPoint);
      lockedTrackTime = lockedTrackTime < 0.0 ? -1.0 : lockedTrackTime;
      lockStableTicks = Math.max(0, lockStableTicks);
      fireLatchTicks = Math.max(0, fireLatchTicks);
      lastClosestDistance = Math.max(0.0, lastClosestDistance);
      lastAimDirection = lastAimDirection == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(lastAimDirection, new Vector3d(0.0, 0.0, 1.0));
      this.historySlot = historySlot;
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.startedTick = startedTick;
      this.lockedAnchorPoint = lockedAnchorPoint;
      this.lockedTrackTime = lockedTrackTime;
      this.lockStableTicks = lockStableTicks;
      this.fireLatchTicks = fireLatchTicks;
      this.lastClosestDistance = lastClosestDistance;
      this.lastAimDirection = lastAimDirection;
   }

   public boolean hasAnchor() {
      return this.lockedTrackTime >= 0.0;
   }

   public DogfightAttackIntentState withAnchor(Vector3dc anchorPoint, double trackTime, int stableTicks, double closestDistance, Vector3dc aimDirection) {
      return new DogfightAttackIntentState(
         this.historySlot,
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         anchorPoint == null ? new Vector3d() : new Vector3d(anchorPoint),
         trackTime,
         stableTicks,
         this.fireLatchTicks,
         closestDistance,
         aimDirection == null ? this.lastAimDirection : new Vector3d(aimDirection)
      );
   }

   public DogfightAttackIntentState clearAnchor(double closestDistance, Vector3dc aimDirection) {
      return new DogfightAttackIntentState(
         this.historySlot,
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         new Vector3d(),
         -1.0,
         0,
         this.fireLatchTicks,
         closestDistance,
         aimDirection == null ? this.lastAimDirection : new Vector3d(aimDirection)
      );
   }

   public DogfightAttackIntentState withFireLatchTicks(int nextFireLatchTicks) {
      return new DogfightAttackIntentState(
         this.historySlot,
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         this.lockedAnchorPoint,
         this.lockedTrackTime,
         this.lockStableTicks,
         nextFireLatchTicks,
         this.lastClosestDistance,
         this.lastAimDirection
      );
   }

   public DogfightAttackIntentState withObservation(double closestDistance, Vector3dc aimDirection) {
      return new DogfightAttackIntentState(
         this.historySlot,
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         this.lockedAnchorPoint,
         this.lockedTrackTime,
         this.lockStableTicks,
         this.fireLatchTicks,
         closestDistance,
         aimDirection == null ? this.lastAimDirection : new Vector3d(aimDirection)
      );
   }

   @Override
   public String debugSummary() {
      return "anchor="
         + this.hasAnchor()
         + ", lockedTrackTime="
         + this.lockedTrackTime
         + ", lockStableTicks="
         + this.lockStableTicks
         + ", fireLatchTicks="
         + this.fireLatchTicks
         + ", lastClosestDistance="
         + this.lastClosestDistance
         + ", lastAimDirection="
         + this.lastAimDirection;
   }
}
