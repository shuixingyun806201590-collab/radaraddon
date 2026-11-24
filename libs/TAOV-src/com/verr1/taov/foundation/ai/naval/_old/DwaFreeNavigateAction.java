package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.foundation.ai.pathing.dwa.flat.DwaFlatPredictor;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovAIUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTimer;
import java.awt.Color;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class DwaFreeNavigateAction extends Action {
   final INavalCruiseContext context;
   final VariableTimer timer = new VariableTimer(10);
   AtomicReference<List<Vector3i>> debug = new AtomicReference<>(List.of());
   private int stackCount = 0;
   private double omegaY = 0.0;

   public DwaFreeNavigateAction(INavalCruiseContext context) {
      this.context = context;
   }

   protected Status performEvade(Blackboard blackboard, INonNullAITarget target) {
      Vector3dc position = this.context.position();
      Vector3dc velocity = this.context.velocity();
      double speed = velocity.length();
      Vector3dc lookAhead = target.position();
      Vector3dc lookAheadDir = lookAhead.sub(position, new Vector3d()).setComponent(1, 0.0);
      Vector3dc front = CruiseNextAction.crankY(this.context.forward());
      double idealVel = this.context.cruiseMaxVelocity();
      double idealOmg = idealVel / this.context.cruiseMinRadius();
      boolean found = false;
      double bestV = 0.0;
      double bestOmega = 0.0;
      double maxScore = -Double.MAX_VALUE;
      double depthTolerant = this.context.depthTolerant();
      double t_predict = this.context.navigatePredictTime() / 20.0;
      double coupled = this.context.fwdCoupledRatio();
      double preferred = this.context.preferredRadius();
      double vl = this.context.actualThrust();
      double wl = this.context.actualRudder();
      double avm = this.context.cruiseMaxAcceleration();
      double apm = this.context.cruiseMaxAngularAcceleration();
      double av = this.context.cruiseAccelerationRate();
      double ap = this.context.cruiseAngularAccelerationRate();
      double fd = this.context.frontDistance();
      double clearanceInflate = this.context.clearanceInflate();
      double wvSamples = this.context.dwaVWSamples();
      double pathSamples = this.context.dwaPredictPathSamples();
      double sideInflate = this.context.dwaSideInflate();

      for (double v : TaovAIUtils.sampleWithin(0.0, idealVel, (int)wvSamples)) {
         for (double w : TaovAIUtils.sampleWithin(0.0, idealOmg, (int)wvSamples)) {
            double ts = 0.01667;
            double sign = Math.signum(v);
            IDwaResult predicted = DwaFlatPredictor.predict(
               position, front, fd, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled, (int)pathSamples, sideInflate
            );
            if (!predicted.isEmpty()) {
               int minDepth = predicted.min(p -> TaovAIUtils.depth(p, this.context.cachedWorld(), (int)clearanceInflate));
               if (!((double)minDepth < this.context.depthTolerant())) {
                  Vector3dc endPosition = predicted.endPosition();
                  Vector3dc endHeading = predicted.endDirection();
                  Vector3dc endLookAhead = target.position().fma(t_predict, target.velocity(), new Vector3d());
                  Vector3dc endLookAheadDir = endLookAhead.sub(endPosition, new Vector3d()).setComponent(1, 0.0);
                  double expandDistance = CollideContext2d.collideDistance(
                     this.context.cachedWorld(),
                     endPosition,
                     endHeading.mul(sign, new Vector3d()),
                     preferred * 3.0,
                     (int)this.context.clearanceInflate(),
                     (int)this.context.depthTolerant()
                  );
                  double endDist = endPosition.distance(endLookAhead);
                  double heading = endHeading.angle(endLookAheadDir) / Math.PI;
                  double term1 = 10.0 * (1.0 - heading);
                  double term2 = 2.0 * Math.min(1.0, (double)minDepth / depthTolerant);
                  double term3 = 30.0 * TaovAIUtils.velocityScore(v / idealVel, -0.6);
                  double term4 = 15.0 * Math.abs(endDist / preferred);
                  double term5 = 6.0 * (expandDistance / preferred);
                  double score = 10.0 * (1.0 - heading)
                     + 2.0 * Math.min(1.0, (double)minDepth / depthTolerant)
                     + 30.0 * TaovAIUtils.velocityScore(v / idealVel, -0.6)
                     + 15.0 * Math.abs(endDist / preferred)
                     + 6.0 * (expandDistance / preferred)
                     + 0.0 * TaovMathUtils.rand(0.0, 40.0)
                     + 0.0;
                  if (score > maxScore) {
                     found = true;
                     maxScore = score;
                     bestV = v;
                     bestOmega = w;
                     this.debug.set(predicted.points());
                     TaovMod.LOGGER.info("[EVADE]bestV: " + v + ", bestOmega: " + w);
                     TaovMod.LOGGER.info("term1: " + term1 + ", term2: " + term2 + ", term3: " + term3 + ", term4: " + term4 + ", term5: " + term5);
                  }
               }
            }
         }
      }

      TaovDebugUtils.safeRenderBox(position.fma(26.0, lookAheadDir.normalize(new Vector3d()), new Vector3d()), "lookAhead", Color.GREEN, 10);
      if (found) {
         TaovMod.LOGGER.debug("acquired new path");
      }

      this.context.setCurrentThrust(found ? bestV : TaovMathUtils.rand(-1.0, 1.0) * idealVel);
      this.context.setCurrentRudder(found ? bestOmega : TaovMathUtils.rand(-1.0, 1.0) * idealOmg);
      this.context.setReverseThrust(false);
      return Status.RUNNING;
   }

   protected Status performCruise(Blackboard blackboard, INonNullAITarget target) {
      Vector3dc position = this.context.position();
      Vector3dc velocity = this.context.velocity();
      double velAbs = velocity.length();
      Vector3dc lookAhead = target.position();
      Vector3dc front = CruiseNextAction.crankY(this.context.forward());
      Vector3dc left = CruiseNextAction.crankY(this.context.left());
      double idealVel = this.context.cruiseMaxVelocity();
      double idealOmg = idealVel / this.context.cruiseMinRadius();
      boolean found = false;
      double bestV = 0.0;
      double bestOmega = 0.0;
      double maxScore = -Double.MAX_VALUE;
      double depthTolerant = this.context.depthTolerant();
      double t_predict = this.context.navigatePredictTime() / 20.0;
      double coupled = this.context.fwdCoupledRatio();
      double preferred = this.context.preferredRadius();
      double vl = this.context.actualThrust();
      double wl = this.context.actualRudder();
      double avm = this.context.cruiseMaxAcceleration();
      double apm = this.context.cruiseMaxAngularAcceleration();
      double av = this.context.cruiseAccelerationRate();
      double ap = this.context.cruiseAngularAccelerationRate();
      double fd = this.context.frontDistance();
      double clearanceInflate = this.context.clearanceInflate();
      double wvSamples = this.context.dwaVWSamples();
      double pathSamples = this.context.dwaPredictPathSamples();
      double sideInflate = this.context.dwaSideInflate();

      for (double v : TaovAIUtils.sampleWithin(0.0, idealVel, (int)wvSamples)) {
         for (double w : TaovAIUtils.sampleWithin(0.0, idealOmg, (int)wvSamples)) {
            double ts = 0.01667;
            double sign = Math.signum(v);
            Vector3dc head = position.fma(sign * 8.0, front, new Vector3d());
            IDwaResult predicted = DwaFlatPredictor.predict(
               position, front, sign * fd, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled, (int)pathSamples, sideInflate
            );
            if (!predicted.isEmpty()) {
               int minDepth = predicted.min(p -> TaovAIUtils.depth(p, this.context.cachedWorld(), (int)clearanceInflate));
               if (!((double)minDepth < depthTolerant)) {
                  Vector3dc endPosition = predicted.endPosition();
                  Vector3dc endHeading = predicted.endDirection();
                  Vector3dc endLookAhead = target.position().fma(t_predict, target.velocity(), new Vector3d());
                  Vector3dc endLookAheadDir = endLookAhead.sub(endPosition, new Vector3d()).setComponent(1, 0.0).normalize();
                  double endDist = endPosition.distance(endLookAhead);
                  double heading = endHeading.angleSigned(endLookAheadDir, new Vector3d(0.0, 1.0, 0.0)) / Math.PI;
                  double term1 = 27.0 * (1.0 - Math.abs(0.5 - heading));
                  double term2 = 10.0 * Math.min(1.0, (double)minDepth / depthTolerant);
                  double term3 = 6.0 * TaovAIUtils.velocityScore(v / idealVel, 20.0);
                  double term4 = -1.0 * Math.abs(endDist - preferred);
                  double score = 27.0 * (1.0 - Math.abs(0.5 - Math.abs(heading)))
                     + 10.0 * Math.min(1.0, (double)minDepth / depthTolerant)
                     + 6.0 * TaovAIUtils.velocityScore(v / idealVel, 20.0)
                     + -1.0 * Math.abs(endDist - preferred)
                     + 0.2 * Math.abs(w);
                  if (score > maxScore) {
                     found = true;
                     maxScore = score;
                     bestV = v;
                     bestOmega = w;
                     this.debug.set(predicted.points());
                     TaovMod.LOGGER.info("[CRUISE]bestV: " + v + ", bestOmega: " + w);
                     TaovMod.LOGGER.info("[CRUISE]endHeading: " + endHeading);
                     TaovMod.LOGGER.info("[CRUISE]endLookAhead: " + endLookAheadDir);
                     TaovMod.LOGGER.info("[CRUISE]heading: " + heading);
                     TaovMod.LOGGER.info("term1: " + term1 + ", term2: " + term2 + ", term3: " + term3 + ", term4: " + term4);
                  }
               }
            }
         }
      }

      TaovDebugUtils.safeRenderBox(lookAhead, "lookAhead", Color.GREEN, 10);
      this.context.setCurrentThrust(found ? bestV : TaovMathUtils.rand(-1.0, 1.0) * idealVel);
      this.context.setCurrentRudder(found ? bestOmega : TaovMathUtils.rand(-1.0, 1.0) * idealOmg);
      this.context.setReverseThrust(false);
      return Status.RUNNING;
   }

   protected Status performFallBack(Blackboard blackboard, INonNullAITarget target, double omegaY) {
      this.context.setCurrentThrust(-this.context.cruiseMaxVelocity());
      this.context.setCurrentRudder(-Math.signum(omegaY) * this.context.cruiseMaxVelocity() / this.context.cruiseMinRadius());
      this.context.setReverseThrust(true);
      return Status.RUNNING;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      INonNullAITarget target = blackboard.get(AcquireFreeTargetAction.TARGET);
      TaovDebugUtils.safeRenderPath(this.debug.get(), Color.RED, "debug_path", 10);
      if (target == null) {
         return Status.FAILURE;
      } else if (!this.timer.tick()) {
         return Status.RUNNING;
      } else {
         this.timer.setNextCooldown((int)this.context.pivotCooldown());
         boolean shouldEvade = blackboard.computeIfAbsent(AcquireFreeTargetAction.SHOULD_EVADE, () -> false);
         if (shouldEvade) {
            TaovMod.LOGGER.debug("evading");
            return this.performEvade(blackboard, target);
         } else {
            return this.performCruise(blackboard, target);
         }
      }
   }

   private static int sign(double input) {
      return input > 0.0 ? 1 : -1;
   }
}
