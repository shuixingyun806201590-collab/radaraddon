package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.awt.Color;
import java.util.Objects;
import java.util.Optional;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalFollowAction extends Action {
   private static final double MIN_SLOT_SPACING = 60.0;
   private static final double BEHIND_OFFSET = 45.0;
   private static final double SIDE_OFFSET = 50.0;
   private static final double PREDICT_TICKS = 12.0;
   private static final double HEADING_EMA = 0.08;
   private static final double HEADING_MIN_SPEED = 1.0;
   private static final double CATCH_UP_GAIN = 0.2;
   private static final double IDLE_SPEED = 0.5;
   private static final double THRUST_LEAD_CAP = 6.0;
   private static final double RUDDER_LEAD_CAP = 8.0;
   private static final double DEF_REACTION_TIME = 2.0;
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;
   private final Vector3d heading = new Vector3d(0.0, 0.0, 1.0);
   private boolean headingValid = false;

   public NavalFollowAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      INonNullAITarget leader = this.awareness.targeter().followTarget();
      if (leader.isRemoved()) {
         return this.hold(blackboard);
      } else {
         Vector3dc ps = this.awareness.currentPosition();
         Vector3dc pt = new Vector3d(leader.position()).setComponent(1, ps.y());
         Vector3dc vt = new Vector3d(leader.velocity()).setComponent(1, 0.0);
         this.updateHeading(vt, ps, pt);
         int slot = Math.max(1, Optional.ofNullable(blackboard.get(NavalAddresses.FOLLOW_SLOT)).orElse(1));
         double spacing = Math.max(60.0, 2.75 * this.params.frontDistance());
         int row = (slot + 1) / 2;
         double side = slot % 2 == 1 ? 1.0 : -1.0;
         Vector3dc left = new Vector3d(this.heading.z(), 0.0, -this.heading.x());
         Vector3dc vLat = new Vector3d(vt).fma(-vt.dot(this.heading), this.heading);
         Vector3dc predict = vLat.mul(0.6000000000000001, new Vector3d());
         Vector3dc pSlot = pt.fma(-((double)row * spacing + 45.0), this.heading, new Vector3d()).fma(side * 50.0, left).add(predict);
         Vector3dc err = pSlot.sub(ps, new Vector3d()).setComponent(1, 0.0);
         Vector3dc errP = this.predictErr(err, vt);
         TaovDebugUtils.safeRenderBox(pSlot, 10.0, Objects.hash(this, 42), Color.CYAN, 1);
         double holdRadius = Math.max(150.0, 3.0 * this.params.cruiseMaxVelocity() / this.params.cruiseMaxAngularVelocity());
         if (errP.length() >= holdRadius) {
            blackboard.set(NavalAddresses.AIM, new Vector3d(errP));
            blackboard.set(NavalAddresses.SPEED, this.params.cruiseMaxVelocity());
            return Status.SUCCESS;
         } else {
            double eLong = errP.dot(this.heading);
            double speed = Math.min(this.params.cruiseMaxVelocity(), Math.max(0.0, vt.length() + 0.2 * eLong));
            if (speed < 0.5) {
               return this.hold(blackboard);
            } else {
               Vector3d aim = this.heading.mul(holdRadius, new Vector3d()).add(errP);
               blackboard.set(NavalAddresses.AIM, aim);
               blackboard.set(NavalAddresses.SPEED, speed);
               return Status.SUCCESS;
            }
         }
      }
   }

   private Vector3dc predictErr(Vector3dc err, Vector3dc vLeader) {
      Vector3dc f = this.awareness.currentFrontXZ();
      Vector3dc l = new Vector3d(f.z(), 0.0, -f.x());
      Vector3dc vs = new Vector3d(this.awareness.currentVelocity()).setComponent(1, 0.0);
      Vector3dc r = vLeader.sub(vs, new Vector3d());
      double eF = err.dot(f);
      double eL = err.dot(l);
      double rF = r.dot(f);
      double rL = r.dot(l);
      double av = this.params.cruiseAccelerationRate();
      double avm = this.params.cruiseMaxAcceleration();
      double tV;
      if (av > 0.001) {
         tV = 1.0 / av;
         if (avm > 0.001) {
            tV += Math.max(0.0, (Math.abs(rF) - avm / av) / avm);
         }

         tV = Math.min(6.0, tV);
      } else {
         tV = 2.0;
      }

      double tR = Math.min(8.0, Math.toRadians(60.0) / Math.max(0.001, this.params.cruiseMaxAngularVelocity()));
      double velFwd = vs.dot(f);
      double wNow = this.awareness.currentAngularVelocity().y();
      double wCmd = TaovMinecraftUtils.computeCoupled(velFwd, this.control.actualRudder(), this.params.fwdCoupleRatio());
      double wEff = 0.5 * (wNow + wCmd);
      Vector3dc aRel = new Vector3d(0.0, wEff, 0.0).cross(vs, new Vector3d()).negate().setComponent(1, 0.0);
      double aL = aRel.dot(l);
      double eFp = eF + rF * tV;
      double eLp = eL + rL * tR + 0.5 * aL * tR * tR;
      return new Vector3d(f).mul(eFp).fma(eLp, new Vector3d(l));
   }

   private void updateHeading(Vector3dc vLeader, Vector3dc ps, Vector3dc pt) {
      if (vLeader.length() > 1.0) {
         Vector3dc dir = MathUtils.safeNormalize(vLeader, this.heading);
         if (!this.headingValid) {
            this.heading.set(dir);
            this.headingValid = true;
         } else {
            this.heading.lerp(dir, 0.08);
            if (this.heading.lengthSquared() > 1.0E-6) {
               this.heading.normalize();
            } else {
               this.heading.set(dir);
            }
         }
      } else if (!this.headingValid) {
         Vector3dc dir = MathUtils.safeNormalize(pt.sub(ps, new Vector3d()).setComponent(1, 0.0), new Vector3d(0.0, 0.0, 1.0));
         this.heading.set(dir);
         this.headingValid = true;
      }
   }

   private Status hold(Blackboard blackboard) {
      blackboard.set(NavalAddresses.AIM, new Vector3d());
      blackboard.set(NavalAddresses.SPEED, 0.0);
      return Status.SUCCESS;
   }
}
