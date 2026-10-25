package com.verr1.taov.foundation.ai.naval.low_level;

import com.verr1.controlcraft.utils.MathUtils;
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
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalCruiseMonitorAction extends Action {
   private static final double T_MIN_PREDICT = 3.0;
   private static final double T_MAX_PREDICT = 5.0;
   private static final double TS = 0.016666666666666666;
   private static final double STEER_SPEED_RATIO = 1.0;
   private static final int STEER_SEARCH_STEPS = 4;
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
      double max_v = this.params.cruiseMaxVelocity();
      double max_w = this.params.cruiseMaxAngularVelocity();
      int depthTolerant = this.params.depthTolerant();
      double fd = this.params.frontDistance();
      Vector3dc h_xz = this.awareness.currentFrontXZ();
      double angle = h_xz.angle(drive);
      double sign = this.desiredRudderSign(drive);
      double desired_w = Math.min(angle / Math.toRadians(60.0), 1.0) * sign * max_w;
      double escapeFwd = 2.0 * fd;
      int fwdDepth = this.predictMinDepth(max_v, desired_w, fd, escapeFwd);
      if (fwdDepth >= depthTolerant) {
         return this.forwardSuccess(blackboard, angle, fwdDepth);
      } else {
         double base = MathUtils.clamp(desired_w, max_w);
         double spanL = base + max_w;
         double spanR = max_w - base;
         int nL = 4;
         int nR = 4;
         if (spanL < 1.0E-6 * max_w) {
            nL = 0;
            nR = 8;
         } else if (spanR < 1.0E-6 * max_w) {
            nR = 0;
            nL = 8;
         }

         double stepL = nL > 0 ? spanL / (double)nL : 0.0;
         double stepR = nR > 0 ? spanR / (double)nR : 0.0;
         int i = 1;
         int j = 1;

         while (i <= nR || j <= nL) {
            boolean takeRight = j > nL || i <= nR && stepR * (double)i <= stepL * (double)j;
            double s = takeRight ? base + stepR * (double)(i++) : base - stepL * (double)(j++);
            int steerDepth = this.predictMinDepth(1.0 * max_v, s, fd, escapeFwd);
            if (steerDepth >= depthTolerant) {
               double turnRate = s / max_w;
               return this.steerSuccess(blackboard, turnRate, 80.0 - Math.abs(turnRate) * 60.0);
            }
         }

         int revDepth = this.predictMinDepth(-1.0 * max_v, sign * max_w, -fd, fd);
         return revDepth >= depthTolerant ? this.reverseSuccess(blackboard, sign) : this.idleSuccess(blackboard);
      }
   }

   private int predictMinDepth(double v, double w, double fd, double escapeDist) {
      IDwaResult predicted = DwaFlatPredictor.predict(
         this.awareness.currentPosition(),
         this.awareness.currentFrontXZ(),
         fd,
         this.predictTime(v, escapeDist),
         0.016666666666666666,
         v,
         w,
         this.control.actualThrust(),
         this.control.actualRudder(),
         this.params.cruiseAccelerationRate(),
         this.params.cruiseAngularAccelerationRate(),
         this.params.cruiseMaxAcceleration(),
         this.params.cruiseMaxAngularAcceleration(),
         this.params.fwdCoupleRatio(),
         this.params.pathSamples(),
         this.params.sideInflate()
      );
      TaovDebugUtils.safeRenderPath(predicted.points(), Color.RED, this, 1);
      return predicted.min(p -> TaovAIUtils.depth(p, this.awareness.cachedWorld(), this.params.clearanceInflate()));
   }

   private double predictTime(double v, double escapeDist) {
      double av = this.params.cruiseAccelerationRate();
      double avm = this.params.cruiseMaxAcceleration();
      double vl = this.control.actualThrust();
      double dir = Math.signum(v);
      double t = 0.0;
      double x = 0.0;

      for (double dt = 0.1; t < 5.0 && x * dir < escapeDist; t += dt) {
         vl += MathUtils.clamp(av * (v - vl), avm) * dt;
         x += vl * dt;
      }

      return Math.max(t, 3.0);
   }

   private double desiredRudderSign(Vector3dc drive) {
      Quaterniondc w2s = this.awareness.currentQuaternion().conjugate(new Quaterniond());
      Vector3dc drive_xz_sc = INavalAwareness.xzDir(w2s.transform(drive, new Vector3d()));
      Vector3dc head_xz_sc = INavalAwareness.xzDir(w2s.transform(this.awareness.currentFront(), new Vector3d()));
      return -Math.signum(drive_xz_sc.cross(head_xz_sc, new Vector3d()).y());
   }

   private double proximityClamp(Blackboard blackboard, double speed) {
      Vector3dc aim = (Vector3dc)blackboard.get(NavalAddresses.AIM);
      if (aim != null && !(aim.length() < 0.1)) {
         double max_v = this.params.cruiseMaxVelocity();
         double slowRadius = 2.0 * Math.max(30.0, max_v / this.params.cruiseMaxAngularVelocity());
         double ratio = MathUtils.clamp(aim.length() / slowRadius, 0.3, 1.0);
         return Math.min(speed, max_v * ratio);
      } else {
         return speed;
      }
   }

   protected Status forwardSuccess(Blackboard blackboard, double angle, int fwdDepth) {
      TaovMod.LOGGER.debug("monitor: cruise forward");
      blackboard.set(NavalAddresses.REVERSE, false);
      blackboard.remove(NavalAddresses.RUDDER_BIAS);
      double speed = this.params.cruiseMaxVelocity();
      if (this.awareness.inNarrowArea() || fwdDepth < 2 * this.params.depthTolerant()) {
         speed *= 1.0;
      }

      speed = this.proximityClamp(blackboard, speed);
      blackboard.set(NavalAddresses.SPEED, speed);
      blackboard.set(NavalAddresses.COOL_DOWN, angle < Math.toRadians(35.0) ? 60.0 : 20.0);
      return Status.SUCCESS;
   }

   protected Status steerSuccess(Blackboard blackboard, double side, double cooldown) {
      TaovMod.LOGGER.debug("monitor: steering around frontal obstacle, side {}", side);
      blackboard.set(NavalAddresses.REVERSE, false);
      blackboard.set(NavalAddresses.RUDDER_BIAS, side);
      blackboard.set(NavalAddresses.SPEED, this.proximityClamp(blackboard, this.params.cruiseMaxVelocity()));
      blackboard.set(NavalAddresses.COOL_DOWN, cooldown);
      return Status.SUCCESS;
   }

   protected Status reverseSuccess(Blackboard blackboard, double sign) {
      TaovMod.LOGGER.debug("monitor: no forward path, reversing");
      blackboard.set(NavalAddresses.REVERSE, true);
      blackboard.set(NavalAddresses.RUDDER_BIAS, sign);
      blackboard.set(NavalAddresses.SPEED, 1.0 * this.params.cruiseMaxVelocity());
      blackboard.set(NavalAddresses.COOL_DOWN, 100.0);
      return Status.SUCCESS;
   }

   protected Status idleSuccess(Blackboard blackboard) {
      TaovMod.LOGGER.debug("monitor: boxed in, idle");
      blackboard.set(NavalAddresses.RUDDER_BIAS, 0.0);
      blackboard.set(NavalAddresses.REVERSE, true);
      blackboard.set(NavalAddresses.COOL_DOWN, 50.0);
      blackboard.set(NavalAddresses.SPEED, this.params.cruiseMaxVelocity());
      return Status.SUCCESS;
   }
}
