package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AdaptiveFlatLinearWeaponIntentState(
   AirServiceSlot terrainSlot,
   AirServiceSlot avoidanceSlot,
   AirServiceSlot projectileSlot,
   AdaptiveFlatLinearWeaponIntentState.Phase phase,
   boolean requestLatched,
   long phaseStartedTick,
   int sideSign,
   Vector3d lastTargetTrackDirection,
   long lastTrackSampleTick,
   double turnLeak
) implements AirIntentState {
   private static final Vector3d DEFAULT_TRACK = new Vector3d(0.0, 0.0, 1.0);

   public AdaptiveFlatLinearWeaponIntentState(
      AirServiceSlot terrainSlot,
      AirServiceSlot avoidanceSlot,
      AirServiceSlot projectileSlot,
      AdaptiveFlatLinearWeaponIntentState.Phase phase,
      boolean requestLatched,
      long phaseStartedTick,
      int sideSign,
      Vector3d lastTargetTrackDirection,
      long lastTrackSampleTick,
      double turnLeak
   ) {
      phase = phase == null ? AdaptiveFlatLinearWeaponIntentState.Phase.BEAM_ALIGN : phase;
      sideSign = Integer.compare(sideSign, 0);
      lastTargetTrackDirection = VecMath.horizontalizeOrDefault(lastTargetTrackDirection, DEFAULT_TRACK);
      lastTrackSampleTick = Math.max(-1L, lastTrackSampleTick);
      turnLeak = Math.max(0.0, turnLeak);
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.phase = phase;
      this.requestLatched = requestLatched;
      this.phaseStartedTick = phaseStartedTick;
      this.sideSign = sideSign;
      this.lastTargetTrackDirection = lastTargetTrackDirection;
      this.lastTrackSampleTick = lastTrackSampleTick;
      this.turnLeak = turnLeak;
   }

   public long phaseTicks(long gameTick) {
      return Math.max(0L, gameTick - this.phaseStartedTick);
   }

   public AdaptiveFlatLinearWeaponIntentState withBeamObservation(int sideSign, Vector3dc targetTrackDirection, long sampleTick, double turnLeak) {
      return new AdaptiveFlatLinearWeaponIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.phase,
         this.requestLatched,
         this.phaseStartedTick,
         sideSign,
         new Vector3d(targetTrackDirection),
         sampleTick,
         turnLeak
      );
   }

   public AdaptiveFlatLinearWeaponIntentState withRequestLatch(boolean requestLatched) {
      return new AdaptiveFlatLinearWeaponIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.phase,
         requestLatched,
         this.phaseStartedTick,
         this.sideSign,
         this.lastTargetTrackDirection,
         this.lastTrackSampleTick,
         this.turnLeak
      );
   }

   public AdaptiveFlatLinearWeaponIntentState transitionTo(AdaptiveFlatLinearWeaponIntentState.Phase nextPhase, long gameTick) {
      if (nextPhase == null) {
         nextPhase = this.phase;
      }

      if (nextPhase == this.phase) {
         return this;
      } else {
         return nextPhase == AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK
            ? new AdaptiveFlatLinearWeaponIntentState(
               this.terrainSlot, this.avoidanceSlot, this.projectileSlot, nextPhase, this.requestLatched, gameTick, 0, DEFAULT_TRACK, -1L, 0.0
            )
            : new AdaptiveFlatLinearWeaponIntentState(
               this.terrainSlot,
               this.avoidanceSlot,
               this.projectileSlot,
               nextPhase,
               this.requestLatched,
               gameTick,
               this.sideSign,
               this.lastTargetTrackDirection,
               this.lastTrackSampleTick,
               this.turnLeak
            );
      }
   }

   @Override
   public String debugSummary() {
      return "phase="
         + this.phase
         + ", phaseStartedTick="
         + this.phaseStartedTick
         + ", sideSign="
         + this.sideSign
         + ", lastTrackSampleTick="
         + this.lastTrackSampleTick
         + ", turnLeak="
         + this.turnLeak
         + ", requestLatched="
         + this.requestLatched;
   }

   public static enum Phase {
      BEAM_ALIGN,
      DIRECT_ATTACK;
   }
}
