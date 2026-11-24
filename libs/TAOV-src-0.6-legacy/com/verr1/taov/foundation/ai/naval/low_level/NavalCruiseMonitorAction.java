package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.foundation.ai.pathing.dwa.flat.DwaFlatPredictor;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovAIUtils;
import java.awt.Color;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalCruiseMonitorAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalCruiseMonitorAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3dc drive = (Vector3dc)blackboard.computeIfAbsent(NavalAddresses.DRIVE, Vector3d::new);
      boolean reverse = blackboard.computeIfAbsent(NavalAddresses.REVERSE, () -> false);
      Vector3dc dir_xz = INavalAwareness.xzDir(drive);
      Vector3dc h_xz = this.awareness.currentFrontXZ();
      Vector3dc ps = this.awareness.currentPosition();
      double fd = reverse ? -this.params.frontDistance() : this.params.frontDistance();
      double t_predict = 4.0;
      double ts = 0.016666666666666666;
      double v = this.control.targetThrust();
      double w = this.control.targetRudder();
      double vl = this.control.actualThrust();
      double wl = this.control.actualRudder();
      double av = this.params.cruiseAccelerationRate();
      double ap = this.params.cruiseAngularAccelerationRate();
      double avm = this.params.cruiseMaxAcceleration();
      double apm = this.params.cruiseMaxAngularAcceleration();
      double coupled = this.params.fwdCoupleRatio();
      int pathSamples = this.params.pathSamples();
      double sideInflate = this.params.sideInflate();
      int clearanceInflate = this.params.clearanceInflate();
      int depthTolerant = this.params.depthTolerant();
      Vector3dc head = this.awareness.currentFrontXZ();
      double angle = head.angle(drive);
      boolean might_reverse = false;
      IDwaResult predicted = DwaFlatPredictor.predict(ps, h_xz, fd, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled, pathSamples, sideInflate);
      TaovDebugUtils.safeRenderPath(predicted.points(), Color.RED, this, 1);
      int minDepth = predicted.min(p -> TaovAIUtils.depth(p, this.awareness.cachedWorld(), clearanceInflate));
      if (minDepth < depthTolerant) {
         return this.failure(blackboard);
      } else {
         return angle < Math.toRadians(35.0) ? this.finalSuccess(blackboard) : this.success(blackboard);
      }
   }

   protected Status finalSuccess(Blackboard blackboard) {
      TaovMod.LOGGER.debug("monitor: cruise towards");
      blackboard.set(NavalAddresses.REVERSE, false);
      blackboard.set(NavalAddresses.SPEED, this.params.cruiseMaxVelocity());
      return this.success(blackboard);
   }

   protected Status idleSuccess(Blackboard blackboard) {
      TaovMod.LOGGER.debug("monitor: should idle");
      blackboard.set(NavalAddresses.COOL_DOWN, 20.0);
      blackboard.set(NavalAddresses.SPEED, 0.0);
      return Status.SUCCESS;
   }

   protected Status success(Blackboard blackboard) {
      TaovMod.LOGGER.debug("monitor: cruise and pivot fine");
      blackboard.set(NavalAddresses.COOL_DOWN, 10.0);
      return Status.SUCCESS;
   }

   protected Status failure(Blackboard blackboard) {
      TaovMod.LOGGER.debug("monitor: may collide");
      blackboard.set(NavalAddresses.COOL_DOWN, 1.0);
      return Status.FAILURE;
   }
}
