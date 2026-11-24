package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;

public record FlatPursuitIntentState(
   AirServiceSlot terrainSlot,
   AirServiceSlot avoidanceSlot,
   AirServiceSlot projectileSlot,
   long startedTick,
   FlatPursuitPhase phase,
   long phaseStartedTick,
   long positioningStartedTick,
   double positioningStartAltitude,
   long lastPositioningExitTick,
   double targetSpeedReference,
   double lastClosingError,
   int badGeometryTicks,
   int compressionTicks,
   int cycleAttempts,
   boolean directAttackUntilRelease
) implements AirIntentState {
   public FlatPursuitIntentState(
      AirServiceSlot terrainSlot,
      AirServiceSlot avoidanceSlot,
      AirServiceSlot projectileSlot,
      long startedTick,
      FlatPursuitPhase phase,
      long phaseStartedTick,
      long positioningStartedTick,
      double positioningStartAltitude,
      long lastPositioningExitTick,
      double targetSpeedReference,
      double lastClosingError,
      int badGeometryTicks,
      int compressionTicks,
      int cycleAttempts,
      boolean directAttackUntilRelease
   ) {
      phase = phase == null ? FlatPursuitPhase.FLAT : phase;
      phaseStartedTick = phaseStartedTick <= 0L ? startedTick : phaseStartedTick;
      if (positioningStartedTick < 0L && phase != FlatPursuitPhase.FLAT) {
         positioningStartedTick = phaseStartedTick;
      }

      lastPositioningExitTick = Math.max(-1L, lastPositioningExitTick);
      targetSpeedReference = Math.max(0.0, targetSpeedReference);
      badGeometryTicks = Math.max(0, badGeometryTicks);
      compressionTicks = Math.max(0, compressionTicks);
      cycleAttempts = Math.max(0, cycleAttempts);
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.startedTick = startedTick;
      this.phase = phase;
      this.phaseStartedTick = phaseStartedTick;
      this.positioningStartedTick = positioningStartedTick;
      this.positioningStartAltitude = positioningStartAltitude;
      this.lastPositioningExitTick = lastPositioningExitTick;
      this.targetSpeedReference = targetSpeedReference;
      this.lastClosingError = lastClosingError;
      this.badGeometryTicks = badGeometryTicks;
      this.compressionTicks = compressionTicks;
      this.cycleAttempts = cycleAttempts;
      this.directAttackUntilRelease = directAttackUntilRelease;
   }

   public FlatPursuitIntentState transitionTo(FlatPursuitPhase nextPhase, long gameTick, double currentAltitude) {
      if (nextPhase != null && nextPhase != this.phase) {
         long nextPositioningStartedTick = this.positioningStartedTick;
         double nextPositioningStartAltitude = this.positioningStartAltitude;
         long nextLastPositioningExitTick = this.lastPositioningExitTick;
         int nextCycleAttempts = this.cycleAttempts;
         if (nextPhase == FlatPursuitPhase.FLAT) {
            nextPositioningStartedTick = -1L;
            nextPositioningStartAltitude = currentAltitude;
            nextLastPositioningExitTick = gameTick;
         } else if (this.phase == FlatPursuitPhase.FLAT) {
            nextPositioningStartedTick = gameTick;
            nextPositioningStartAltitude = currentAltitude;
         }

         if (nextPhase == FlatPursuitPhase.CLIMB && this.phase != FlatPursuitPhase.CLIMB) {
            nextCycleAttempts++;
         }

         return new FlatPursuitIntentState(
            this.terrainSlot,
            this.avoidanceSlot,
            this.projectileSlot,
            this.startedTick,
            nextPhase,
            gameTick,
            nextPositioningStartedTick,
            nextPositioningStartAltitude,
            nextLastPositioningExitTick,
            this.targetSpeedReference,
            this.lastClosingError,
            this.badGeometryTicks,
            0,
            nextCycleAttempts,
            this.directAttackUntilRelease
         );
      } else {
         return this;
      }
   }

   public FlatPursuitIntentState withObservation(
      double targetSpeedReference, double lastClosingError, int badGeometryTicks, int compressionTicks, boolean directAttackUntilRelease
   ) {
      return new FlatPursuitIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         this.phase,
         this.phaseStartedTick,
         this.positioningStartedTick,
         this.positioningStartAltitude,
         this.lastPositioningExitTick,
         targetSpeedReference,
         lastClosingError,
         badGeometryTicks,
         compressionTicks,
         this.cycleAttempts,
         directAttackUntilRelease
      );
   }

   public FlatPursuitIntentState resetAttackHistory() {
      return new FlatPursuitIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         this.phase,
         this.phaseStartedTick,
         this.positioningStartedTick,
         this.positioningStartAltitude,
         this.lastPositioningExitTick,
         this.targetSpeedReference,
         0.0,
         0,
         0,
         0,
         false
      );
   }

   public long phaseTicks(long gameTick) {
      return Math.max(0L, gameTick - this.phaseStartedTick);
   }

   public long positioningTicks(long gameTick) {
      return this.positioningStartedTick < 0L ? 0L : Math.max(0L, gameTick - this.positioningStartedTick);
   }

   public double positioningAltitudeGain(double currentAltitude) {
      return currentAltitude - this.positioningStartAltitude;
   }

   public long ticksSincePositioningExit(long gameTick) {
      return this.lastPositioningExitTick < 0L ? Long.MAX_VALUE : Math.max(0L, gameTick - this.lastPositioningExitTick);
   }

   @Override
   public String debugSummary() {
      return "phase="
         + this.phase
         + ", phaseStartedTick="
         + this.phaseStartedTick
         + ", positioningStartedTick="
         + this.positioningStartedTick
         + ", lastPositioningExitTick="
         + this.lastPositioningExitTick
         + ", targetSpeedReference="
         + this.targetSpeedReference
         + ", lastClosingError="
         + this.lastClosingError
         + ", badGeometryTicks="
         + this.badGeometryTicks
         + ", compressionTicks="
         + this.compressionTicks
         + ", cycleAttempts="
         + this.cycleAttempts
         + ", directAttackUntilRelease="
         + this.directAttackUntilRelease;
   }
}
