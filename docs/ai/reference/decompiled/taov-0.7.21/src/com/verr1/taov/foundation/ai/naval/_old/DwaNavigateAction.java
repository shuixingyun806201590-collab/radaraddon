package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.util.TaovAIUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTimer;
import java.awt.Color;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;
import org.joml.Vector3ic;

public class DwaNavigateAction extends Action {
   final INavalCruiseContext context;
   final VariableTimer timer = new VariableTimer(10);

   public DwaNavigateAction(INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      IPath path = blackboard.get(RandPathAction.LATEST_PATH);
      if (path == null) {
         return Status.FAILURE;
      } else if (!this.timer.tick()) {
         return Status.RUNNING;
      } else {
         this.timer.setNextCooldown(40);
         Vector3dc position = this.context.position();
         Vector3dc velocity = this.context.velocity();
         double speed = velocity.length();
         double closest = path.closestTo(position).distance(position);
         if (closest > this.context.cruiseCommonRadius()) {
            return Status.FAILURE;
         } else {
            Vector3dc lookAhead = TaovAIUtils.lookAhead(path, position, velocity, 30.0, path.length());
            Vector3dc lookAheadDir = lookAhead.sub(position, new Vector3d()).setComponent(1, 0.0);
            Vector3dc front = CruiseNextAction.crankY(this.context.forward());
            double idealVel = this.context.cruiseMaxVelocity();
            double idealOmg = idealVel / this.context.cruiseMinRadius();
            AtomicReference<List<Vector3i>> cached = new AtomicReference<>();
            boolean found = false;
            double bestV = 0.0;
            double bestOmega = 0.0;
            double maxScore = Double.MIN_VALUE;
            double depthTolerant = 4.0;
            double t_predict = 8.0;
            double startDist = lookAheadDir.length();
            double fwdCoupledRatio = this.context.fwdCoupledRatio();

            for (float v : TaovAIUtils.sample(-idealVel, idealVel, 12)) {
               for (float w : TaovAIUtils.sample(-idealOmg, idealOmg, 12)) {
                  double ts = 1.2 / idealVel;
                  float sign = Math.signum(v);
                  double fwdCoupled = Math.min((double)Math.abs(v) / fwdCoupledRatio, 1.0);
                  List<Vector3i> predictedPath = List.of();
                  if (!predictedPath.isEmpty()) {
                     int minDepth = predictedPath.stream()
                        .map(p -> TaovAIUtils.depth(p, this.context.cachedWorld(), (int)this.context.clearanceInflate()))
                        .min(Comparator.naturalOrder())
                        .orElse(-100);
                     if (!((double)minDepth < this.context.depthTolerant())) {
                        Vector3dc endPosition = new Vector3d((Vector3ic)predictedPath.get(predictedPath.size() - 1));
                        Vector3dc endHeading = front.rotateY((double)w * t_predict, new Vector3d());
                        Vector3dc endLookAhead = TaovAIUtils.lookAhead(path, endPosition, new Vector3d(endHeading).mul((double)v), 30.0, path.length());
                        Vector3dc endLookAheadDir = endLookAhead.sub(endPosition, new Vector3d()).setComponent(1, 0.0);
                        double endDist = endPosition.distance(lookAhead);
                        double heading = endHeading.angle(endLookAheadDir) / Math.PI;
                        double score = this.context.heuristicHeading() * (1.0 - heading)
                           + this.context.heuristicDepth() * Math.min(1.0, (double)minDepth / depthTolerant)
                           + this.context.heuristicVelocity() * TaovAIUtils.velocityScore((double)v / idealVel, 0.5)
                           + this.context.heuristicDist() * ((endDist - startDist) / (double)Math.abs(v));
                        if (score > maxScore) {
                           found = true;
                           maxScore = score;
                           bestV = (double)v;
                           bestOmega = (double)w;
                           cached.set(predictedPath);
                        }
                     }
                  }
               }
            }

            TaovDebugUtils.safeRenderBox(lookAhead, "lookAhead", Color.GREEN, 10);
            TaovDebugUtils.safeRenderPath(cached.get(), Color.RED, "debug_dwa_path", 10);
            this.context.setCurrentThrust(found ? bestV : TaovMathUtils.rand(-1.0, 1.0) * idealVel);
            this.context.setCurrentRudder(found ? bestOmega : TaovMathUtils.rand(-1.0, 1.0) * idealOmg);
            this.context.setReverseThrust(false);
            return Math.abs(path.length() - path.closestDistanceFromStart(position)) < 12.0 ? Status.SUCCESS : Status.RUNNING;
         }
      }
   }
}
