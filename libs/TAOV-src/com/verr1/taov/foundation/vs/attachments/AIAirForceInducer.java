package com.verr1.taov.foundation.vs.attachments;

import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.annotations.Asynchronized;
import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.AirCrashEffect;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.IPhysObject;
import com.verr1.taov.foundation.vs.PhysShipExtension;
import com.verr1.taov.foundation.vs.contexts.LogicalAir;
import com.verr1.taov.util.TaovMathUtils;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class AIAirForceInducer extends ExpirableForceInducer<LogicalAir> {
   public static AIAirForceInducer getOrCreate(ServerShip ship) {
      AIAirForceInducer obj = (AIAirForceInducer)ship.getAttachment(AIAirForceInducer.class);
      if (obj == null) {
         obj = new AIAirForceInducer();
         ship.saveAttachment(AIAirForceInducer.class, obj);
      }

      return obj;
   }

   protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookUp, @NotNull LogicalAir logicalAir) {
      if (logicalAir.shouldCrash()) {
         aiAirCrash(PhysShipExtension.of(physShip), logicalAir);
      } else {
         aiAirControlLinear(PhysShipExtension.of(physShip), logicalAir);
      }
   }

   public static void aiAirCrash(@NotNull IPhysObject ship, @NotNull LogicalAir context) {
      AirCrashEffect effect = context.crash();
      double mass = ship.getMass();
      double inertia = ship.getMomentOfInertia().m00();
      Vector3dc v_wc = ship.getVelocity();
      Vector3dc w_wc = ship.getAngularVelocity();
      Quaterniondc s2w = ship.getTransform().getShipToWorldRotation();
      Quaterniondc w2s = s2w.conjugate(new Quaterniond());
      Vector3dc v_sc = w2s.transform(v_wc, new Vector3d());
      Vector3dc wt_sc = effect.crashTargetAngularVelocity().mul(v_wc.length() / 60.0, new Vector3d());
      Vector3dc wt_wc = s2w.transform(wt_sc, new Vector3d());
      Vector3dc trq_wc = new Vector3d(wt_wc).sub(w_wc).mul(2.0).mul(inertia);
      Vector3dc drag_wc = v_wc.mul(-0.1 * mass, new Vector3d());
      ship.applyInvariantForce(MathUtils.nonNan(drag_wc));
      ship.applyInvariantTorque(MathUtils.nonNan(trq_wc));
   }

   public static void aiAirControlLinear(@NotNull IPhysObject ship, @NotNull LogicalAir context) {
      AirController controller = context.context();
      IAirParamsContext params = context.params();
      double mass = ship.getMass();
      double inertia = ship.getMomentOfInertia().m00();
      double basic = params.basicFwdDrag();
      Vector3dc v_wc = ship.getVelocity();
      Vector3dc w_wc = ship.getAngularVelocity();
      Quaterniondc s2w = ship.getTransform().getShipToWorldRotation();
      Quaterniondc w2s = s2w.conjugate(new Quaterniond());
      Vector3dc v_sc = w2s.transform(v_wc, new Vector3d());
      Vector3d w_sc = w2s.transform(w_wc, new Vector3d());
      double vtz_sc = params.speed();
      double maxDeltaVel = params.maxDeltaVelocity();
      double gainVel = params.gainVelocity();
      double vz_sc = v_sc.z();
      controller.nextView(s2w, v_wc, w_wc);
      double maxPitch = wm(v_wc, w_wc, s2w, params);
      double w2vDrag = wf(v_wc, w_wc, s2w, params);
      double grav_ratio = MathUtils.clamp(Math.abs(vz_sc / params.idealSpeed()), 1.0);
      double anti_grav = MathUtils.lerp(grav_ratio, 2.0, 10.0);
      Vector3dc grav_wc = new Vector3d(0.0, mass * anti_grav, 0.0);
      Vector3dc ryp = TaovMathUtils.clampTo(
         controller.controlVectorRollYawPitch(),
         new Vector3d(params.maxTwistOmega() * maxPitch / params.maxPitchOmega(), params.maxYawOmega() * maxPitch / params.maxPitchOmega(), maxPitch)
      );
      Vector3dc wdragZ_sc = new Vector3d(0.0, 0.0, MathUtils.clamp(0.0 - vz_sc, maxDeltaVel) * mass).mul(w2vDrag);
      Vector3dc driveZ_sc = new Vector3d(0.0, 0.0, MathUtils.clamp(vtz_sc - vz_sc, maxDeltaVel) * mass).mul(gainVel);
      Vector3dc turn_sc = w_sc.cross(v_sc, new Vector3d()).mul(mass).setComponent(2, 0.0);
      Vector3dc dragXY_sc = v_sc.mul(-1.0 * basic * mass * v_sc.length(), new Vector3d()).setComponent(2, 0.0);
      Vector3dc tw_sc = new Vector3d(ryp.z(), ryp.y(), ryp.x());
      Vector3dc trq_wc = s2w.transform(tw_sc, new Vector3d()).sub(w_wc, new Vector3d()).mul(30.0 * inertia);
      Vector3dc finalForce = s2w.transform(new Vector3d(driveZ_sc).add(wdragZ_sc).add(dragXY_sc).add(turn_sc)).add(grav_wc);
      if (finalForce.length() / mass > 1000.0) {
         TaovMod.LOGGER.warn("AI Air Force Inducer applying excessive force: " + finalForce.length() + " N on mass " + mass + " kg");
      } else if (trq_wc.length() / inertia > 1000.0) {
         TaovMod.LOGGER.warn("AI Air Force Inducer applying excessive torque: " + finalForce.length() + " N on mass " + mass + " kg");
      } else {
         ship.applyInvariantForce(MathUtils.nonNan(finalForce));
         ship.applyInvariantTorque(MathUtils.nonNan(trq_wc));
      }
   }

   public static double mInducedDrag(double vr, double vth, double extraDrag, double baseDrive) {
      assert01(vr);
      assert01(vth);
      double rate1 = (vr - vth) / (1.0 - vth);
      return vr < vth ? MathUtils.lerp(vr, 0.0, baseDrive) : MathUtils.lerp(rate1, baseDrive, baseDrive + extraDrag);
   }

   public static double wInducedDrag(double w, double wm, double wth1, double rI1) {
      double wth0 = wth1 * 2.0 / 3.0;
      double rI0 = rI1 / 3.0;
      assertBetween(w, 0.0, wm);
      assertBetween(wth0, 0.0, wm);
      assertBetween(wth1, 0.0, wm);
      return w < wth1 ? spline(w, 0.0, 0.0, wth0, rI0, wth1, rI1) : rI1;
   }

   public static double wm(double v, double vm, double vth, double wm0) {
      double r = Math.abs(MathUtils.safeDiv(MathUtils.clamp(v, vm), vm));
      assert01(r);
      assert01(vth);
      return r < vth ? Math.pow(r / vth, 2.0) * wm0 : wm0;
   }

   public static double spline(double x, double x0, double y0, double x1, double y1, double x2, double y2) {
      assertBetween(x, x0, x2);
      double h0 = x1 - x0;
      double h1 = x2 - x1;
      double delta0 = (y1 - y0) / h0;
      double delta1 = (y2 - y1) / h1;
      double m0 = 0.0;
      double m2 = 0.0;
      double m1 = 3.0 * (delta1 - delta0) / (h0 + h1);
      if (x >= x0 && x < x1) {
         double alpha0 = (m1 - m0) / (6.0 * h0);
         double beta0 = m0 / 2.0;
         double gamma0 = delta0 - h0 * (2.0 * m0 + m1) / 6.0;
         double dx = x - x0;
         return y0 + gamma0 * dx + beta0 * dx * dx + alpha0 * dx * dx * dx;
      } else if (x >= x1 && x <= x2) {
         double alpha1 = (m2 - m1) / (6.0 * h1);
         double beta1 = m1 / 2.0;
         double gamma1 = delta1 - h1 * (2.0 * m1 + m2) / 6.0;
         double dx = x - x1;
         return y1 + gamma1 * dx + beta1 * dx * dx + alpha1 * dx * dx * dx;
      } else {
         throw new IllegalStateException("unreachable code being reached, why?");
      }
   }

   public static void assertBetween(double v, double min, double max) {
      if (v < min || v > max) {
         throw new IllegalArgumentException("Value " + v + " out of range [" + min + ", " + max + "]");
      }
   }

   public static void assert01(double v) {
      assertBetween(v, 0.0, 1.0);
   }

   @Asynchronized
   public static double wm(Vector3dc actualVelocity, Vector3dc actualOmega, Quaterniondc s2w, IAirParamsContext context) {
      Quaterniondc w2s = s2w.conjugate(new Quaterniond());
      double vm = context.idealSpeed();
      double vz = MathUtils.clamp(w2s.transform(actualVelocity, new Vector3d()).z(), 0.0, vm);
      double wm0 = Math.hypot(context.maxPitchOmega(), context.maxYawOmega());
      return wm(vz, vm, 0.75, wm0);
   }

   @Asynchronized
   public static double wf(Vector3dc actualVelocity, Vector3dc actualOmega, Quaterniondc s2w, IAirParamsContext context) {
      Quaterniondc w2s = s2w.conjugate(new Quaterniond());
      Vector3dc wxy = w2s.transform(actualOmega, new Vector3d()).setComponent(2, 0.0);
      double vz = MathUtils.clamp(w2s.transform(actualVelocity, new Vector3d()).z(), 0.0, context.idealSpeed());
      double vr = Math.abs(MathUtils.safeDiv(vz, context.idealSpeed()));
      double vth = 0.5;
      double wm = wm(actualVelocity, actualOmega, s2w, context);
      double w = MathUtils.clamp(wxy.length(), 0.0, wm);
      double wth = wm * 0.8;
      double rI = mInducedDrag(vr, vth, context.w2vExtraDrag(), context.gainVelocity());
      return wInducedDrag(w, wm, wth, rI);
   }
}
