package com.verr1.taov.experimental_naval.weapon.aim;

import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class TwoStageStandardBallisticAimSolver {
   private final StandardBallisticCoarseAimSolver coarseSolver = new StandardBallisticCoarseAimSolver();
   private final StandardBallisticLMAimSolver fineSolver = new StandardBallisticLMAimSolver();

   @NotNull
   public NavalAimTrackingUpdate solve(@NotNull NavalAimQuery query, NavalAimTrackingState previousState, @NotNull NavalTwoStageAimConfig config) {
      NavalAimTrackingState state = previousState == null ? NavalAimTrackingState.idle() : previousState;
      if (!query.isValid()) {
         return NavalAimTrackingUpdate.idle("invalid_query");
      } else {
         NavalAimSolution coarse = this.coarseSolver.solve(query, config.coarse());
         NavalAimSolution fine = NavalAimSolution.empty(NavalAimSolveTier.FINE, "fine_not_attempted");
         NavalAimSolution commanded = coarse;
         int lockTicks = 0;
         int failureTicks = coarse.isUsable() ? 0 : state.failureTicks() + 1;
         String reason = coarse.reason();
         if (!coarse.isUsable()) {
            NavalAimTrackingPhase phase = failureTicks >= config.maxFailureTicks() ? NavalAimTrackingPhase.FAILED : NavalAimTrackingPhase.COARSE_TRACK;
            NavalAimTrackingState nextState = new NavalAimTrackingState(
               phase, state.lastSolvedDirectionWorld(), state.lastTimeToImpact(), 0, failureTicks, reason
            );
            return new NavalAimTrackingUpdate(coarse, coarse, fine, nextState);
         } else {
            double coarseAimError = query.angleToCurrentAim(coarse.aimDirectionWorld());
            NavalAimTrackingPhase phase;
            if (coarseAimError <= config.enterFineAngleRad()) {
               Vector3d initialGuess = coarse.aimDirectionWorld().lengthSquared() >= 1.0E-8
                  ? new Vector3d(coarse.aimDirectionWorld())
                  : state.preferredInitialGuess(query);
               fine = this.fineSolver.solve(query, initialGuess, config.fine());
               if (fine.isUsable()) {
                  commanded = fine;
                  double fineAimError = query.angleToCurrentAim(fine.aimDirectionWorld());
                  boolean lockedNow = fineAimError <= config.fireGateAngleRad() && fine.spatialResidual() <= config.maxFineSpatialResidual();
                  lockTicks = lockedNow ? state.lockTicks() + 1 : 0;
                  phase = lockTicks >= config.lockConfirmTicks() ? NavalAimTrackingPhase.LOCKED : NavalAimTrackingPhase.FINE_TRACK;
                  reason = lockedNow ? "fine_locked_window" : "fine_tracking";
               } else {
                  phase = NavalAimTrackingPhase.COARSE_TRACK;
                  reason = "fine_failed:" + fine.reason();
               }
            } else {
               phase = NavalAimTrackingPhase.COARSE_TRACK;
               reason = "coarse_aligning";
            }

            NavalAimSolution solved = commanded.isUsable() ? commanded : coarse;
            NavalAimTrackingState nextState = new NavalAimTrackingState(
               phase,
               solved.isUsable() ? solved.aimDirectionWorld() : state.lastSolvedDirectionWorld(),
               solved.isUsable() ? solved.timeToImpact() : state.lastTimeToImpact(),
               lockTicks,
               0,
               reason
            );
            return new NavalAimTrackingUpdate(commanded, coarse, fine, nextState);
         }
      }
   }
}
