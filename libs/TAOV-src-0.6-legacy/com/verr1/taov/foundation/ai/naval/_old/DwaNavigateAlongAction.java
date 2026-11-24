package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.foundation.ai.pathing.dwa.flat.DwaFlatPredictor;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.util.TaovAIUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.awt.Color;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class DwaNavigateAlongAction extends Action {
   public static Address<Double> LATEST_ACCUMULATED = new Address<>("naval.cruise_along.latest_acc", Double.class);
   AtomicReference<List<Vector3i>> debug = new AtomicReference<>(List.of());
   final INavalCruiseContext context;

   public DwaNavigateAlongAction(INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      IPath path = blackboard.get(RandPathAction.LATEST_PATH);
      if (path == null) {
         return Status.FAILURE;
      } else {
         Vector3dc position = this.context.position();
         Vector3dc velocity = this.context.velocity();
         double distance = path.closestDistanceFromStart(position);
         double speed = velocity.length();
         double acc = distance + Math.max(10.0, speed) * 2.0;
         Vector3dc lookAhead = path.point(acc);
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
                     Vector3dc endLookAheadDir = lookAhead.sub(endPosition, new Vector3d()).setComponent(1, 0.0);
                     double endDist = endPosition.distance(lookAhead);
                     double heading = endHeading.angle(endLookAheadDir) / Math.PI;
                     double score = 10.0 * (1.0 - heading)
                        + 2.0 * Math.min(1.0, (double)minDepth / depthTolerant)
                        + 40.0 * TaovAIUtils.velocityScore(v / idealVel, -0.6)
                        + 10.0 * (Math.abs(endDist / preferred) / Math.abs(v))
                        + 0.0;
                     if (score > maxScore) {
                        found = true;
                        maxScore = score;
                        bestV = v;
                        bestOmega = w;
                        this.debug.set(predicted.points());
                     }
                  }
               }
            }
         }

         unsafeRenderPosition(position.fma(26.0, lookAheadDir.normalize(new Vector3d()), new Vector3d()), "lookAhead", Color.GREEN);
         if (found) {
            TaovMod.LOGGER.debug("acquired new path");
         }

         this.context.setCurrentThrust(found ? bestV : TaovMathUtils.rand(-1.0, 1.0) * idealVel);
         this.context.setCurrentRudder(found ? bestOmega : TaovMathUtils.rand(-1.0, 1.0) * idealOmg);
         this.context.setReverseThrust(false);
         return Status.RUNNING;
      }
   }

   public static void unsafeRenderPosition(Vector3dc lookAhead, Object token, Color color) {
   }

   public static void unsafeRenderPath(IPath path) {
   }
}
