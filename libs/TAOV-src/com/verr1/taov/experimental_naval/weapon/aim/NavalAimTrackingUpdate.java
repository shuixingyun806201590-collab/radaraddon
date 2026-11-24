package com.verr1.taov.experimental_naval.weapon.aim;

import org.jetbrains.annotations.NotNull;

public record NavalAimTrackingUpdate(
   NavalAimSolution commandedSolution, NavalAimSolution coarseSolution, NavalAimSolution fineSolution, NavalAimTrackingState nextState
) {
   public NavalAimTrackingUpdate(
      NavalAimSolution commandedSolution, NavalAimSolution coarseSolution, NavalAimSolution fineSolution, NavalAimTrackingState nextState
   ) {
      if (commandedSolution == null) {
         throw new IllegalArgumentException("commandedSolution must not be null");
      } else if (coarseSolution == null) {
         throw new IllegalArgumentException("coarseSolution must not be null");
      } else if (fineSolution == null) {
         throw new IllegalArgumentException("fineSolution must not be null");
      } else if (nextState == null) {
         throw new IllegalArgumentException("nextState must not be null");
      } else {
         this.commandedSolution = commandedSolution;
         this.coarseSolution = coarseSolution;
         this.fineSolution = fineSolution;
         this.nextState = nextState;
      }
   }

   public boolean fireWindowOpen() {
      return this.nextState.phase() == NavalAimTrackingPhase.LOCKED && this.commandedSolution.isUsable();
   }

   @NotNull
   public static NavalAimTrackingUpdate idle(String reason) {
      NavalAimSolution empty = NavalAimSolution.empty(NavalAimSolveTier.NONE, reason);
      return new NavalAimTrackingUpdate(empty, empty, empty, NavalAimTrackingState.idle());
   }
}
