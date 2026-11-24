package com.verr1.taov.experimental_ai.navigation.intent.defense;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;

public record DefensiveBreakIntentState(
   AirServiceSlot terrainSlot,
   AirServiceSlot avoidanceSlot,
   AirServiceSlot projectileSlot,
   long startedTick,
   int sideSign,
   double baseAltitude,
   double wavePhaseSeed,
   int clearTicks,
   boolean braking
) implements AirIntentState {
   public DefensiveBreakIntentState(
      AirServiceSlot terrainSlot,
      AirServiceSlot avoidanceSlot,
      AirServiceSlot projectileSlot,
      long startedTick,
      int sideSign,
      double baseAltitude,
      double wavePhaseSeed,
      int clearTicks,
      boolean braking
   ) {
      sideSign = sideSign < 0 ? -1 : 1;
      clearTicks = Math.max(0, clearTicks);
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.startedTick = startedTick;
      this.sideSign = sideSign;
      this.baseAltitude = baseAltitude;
      this.wavePhaseSeed = wavePhaseSeed;
      this.clearTicks = clearTicks;
      this.braking = braking;
   }

   public DefensiveBreakIntentState withObservation(int nextSideSign, int nextClearTicks, boolean nextBraking) {
      return new DefensiveBreakIntentState(
         this.terrainSlot,
         this.avoidanceSlot,
         this.projectileSlot,
         this.startedTick,
         nextSideSign,
         this.baseAltitude,
         this.wavePhaseSeed,
         nextClearTicks,
         nextBraking
      );
   }

   public long elapsedTicks(long gameTick) {
      return Math.max(0L, gameTick - this.startedTick);
   }

   @Override
   public String debugSummary() {
      return "sideSign=" + this.sideSign + ", baseAltitude=" + this.baseAltitude + ", clearTicks=" + this.clearTicks + ", braking=" + this.braking;
   }
}
