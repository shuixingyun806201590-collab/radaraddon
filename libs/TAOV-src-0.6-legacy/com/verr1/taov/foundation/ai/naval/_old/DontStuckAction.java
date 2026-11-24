package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.foundation.ai.context.StuckScoreCalculator;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.VariableTimer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class DontStuckAction extends Action {
   public static final Address<Boolean> REVERSE = new Address<>("naval.dont_stuck.reverse", Boolean.class);
   public static final Address<StuckScoreCalculator> STUCK_SCORE = new Address<>("naval.dont_stuck.stuck_score", StuckScoreCalculator.class);
   public static final Address<Vector3dc> FREE_PIVOT = new Address<>("naval.dont_stuck.free_pivot", Vector3dc.class);
   final INavalCruiseContext context;
   final VariableTimer timer = new VariableTimer(0);

   public DontStuckAction(@NotNull INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      StuckScoreCalculator stuckScore = blackboard.computeIfAbsent(STUCK_SCORE, StuckScoreCalculator::new);
      if (!CruiseNextAction.detectFrontalCollision(this.context)) {
         this.context.setReverseThrust(false);
         stuckScore.set(0);
         return Status.SUCCESS;
      } else {
         Vector3dc freePivot = blackboard.computeIfAbsent(FREE_PIVOT, () -> CruiseNextAction.collisionFreePivot(this.context));
         CruiseNextAction.unsafeRenderDirection(freePivot.mul(20.0, new Vector3d()), this.context);
         Vector3dc front = CruiseNextAction.crankY(this.context.forward());
         Vector3dc testEnd0 = freePivot.mul(20.0, new Vector3d());
         Vector3dc testEnd1 = front.mul(20.0, new Vector3d());
         if (front.angle(freePivot) < Math.toRadians(20.0)
            && !this.context.detectFrontalCollision(testEnd0, 3.0)
            && !this.context.detectFrontalCollision(testEnd1, 3.0)) {
            this.context.setReverseThrust(false);
            return Status.SUCCESS;
         } else if (stuckScore.update(this.context.velocity(), 1.0, 45) < 40) {
            return Status.RUNNING;
         } else {
            stuckScore.set(20);
            this.context.toggleReverseThrust();
            return Status.RUNNING;
         }
      }
   }
}
