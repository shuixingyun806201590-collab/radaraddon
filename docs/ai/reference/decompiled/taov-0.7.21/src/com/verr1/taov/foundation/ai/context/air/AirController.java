package com.verr1.taov.foundation.ai.context.air;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.annotations.Asynchronized;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AirController {
   private final IAirParamsContext context;
   private final Vector3d targetDirection = new Vector3d();
   private final Quaterniond lerpQuaternion = new Quaterniond();
   private boolean manual = false;
   private final Vector3d ryp = new Vector3d();

   public AirController(IAirParamsContext context) {
      this.context = context;
   }

   public AirController(AirController other, IAirParamsContext selfContext) {
      this.context = selfContext;
      this.targetDirection.set(other.targetDirection);
      this.lerpQuaternion.set(other.lerpQuaternion);
      this.manual = other.manual;
      this.ryp.set(other.ryp);
   }

   @Asynchronized
   public void overrideTargetDirection(Vector3dc newDirection) {
      this.targetDirection.set(newDirection);
   }

   public Vector3dc currentDirection() {
      return this.targetDirection;
   }

   public void overrideTargetDirectionX(double x) {
      this.targetDirection.x = x;
   }

   public void overrideTargetDirectionY(double y) {
      this.targetDirection.y = y;
   }

   public void overrideTargetDirectionZ(double z) {
      this.targetDirection.z = z;
   }

   @Asynchronized
   public Vector3dc controlVectorRollYawPitch() {
      return this.ryp;
   }

   public Vector3dc targetDirection() {
      return this.targetDirection;
   }

   public void setManualControl(boolean manual) {
      this.manual = manual;
   }

   public boolean isManualControl() {
      return this.manual;
   }

   public void rollManual(double rollOmega) {
      this.ryp.x = rollOmega;
   }

   public void yawManual(double yawOmega) {
      this.ryp.y = yawOmega;
   }

   public void pitchManual(double pitchOmega) {
      this.ryp.z = pitchOmega;
   }

   private static void safeNorm(Vector3d v) {
      if (v.lengthSquared() < 1.0E-8) {
         v.set(0.0, 0.0, 1.0);
      } else {
         v.normalize();
      }
   }

   public static Vector3d coerceZ(Vector3dc view_sc) {
      if (view_sc.z() > 0.0) {
         return new Vector3d(view_sc);
      } else {
         double dist_yz = Math.sqrt(view_sc.y() * view_sc.y() + view_sc.z() * view_sc.z());
         return new Vector3d(view_sc.x(), dist_yz * Math.signum(view_sc.y()), 0.0);
      }
   }

   public static Vector3d computeRYP(Vector3dc nextView_sc, Quaterniondc actualQuaternion, IAirParamsContext context) {
      double p = context.generalGain();
      Vector3dc coercedView = coerceZ(nextView_sc);
      double yaw = context.gainYaw() * p * coercedView.x();
      double pitch = -context.gainPitch() * p * coercedView.y();
      double ag_roll = -context.gainAggressiveRoll() * p * coercedView.x();
      double lv_roll = -context.gainLevelingRoll() * p * actualQuaternion.transform(new Vector3d(1.0, 0.0, 0.0)).y();
      double angle = coercedView.angle(new Vector3d(0.0, 0.0, 1.0));
      double rate = MathUtils.clamp(MathUtils.reverseLerp(0.0, Math.toRadians(context.angleTolerance()), angle), 0.0, 1.0);
      double roll = MathUtils.lerp(rate, lv_roll, ag_roll);
      return new Vector3d(roll, yaw, pitch);
   }

   @Asynchronized
   public void nextView(Quaterniondc actualQuaternion, Vector3dc actualVelocity, Vector3dc actualOmega) {
      if (!this.manual) {
         safeNorm(this.targetDirection);
         Quaterniond q_tar = new Quaterniond().lookAlong(this.targetDirection, new Vector3d(0.0, 1.0, 0.0)).conjugate();
         this.lerpQuaternion.set(q_tar);
         Vector3dc nextView_wc = this.lerpQuaternion.transform(new Vector3d(0.0, 0.0, -1.0));
         Vector3dc nextView_sc = new Quaterniond(actualQuaternion).conjugate().transform(nextView_wc, new Vector3d()).normalize();
         this.ryp.set(computeRYP(nextView_sc, actualQuaternion, this.context));
      }
   }
}
