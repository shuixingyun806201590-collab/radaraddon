package com.verr1.taov.foundation.vs.attachments;

import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import com.verr1.taov.blocks.player_helm.PlayerHelmControlProperty;
import com.verr1.taov.foundation.vs.contexts.LogicalPlayerHelm;
import com.verr1.taov.util.TaovMinecraftUtils;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class PlayerHelmForceInducer extends ExpirableForceInducer<LogicalPlayerHelm> {
   public int floaterNum = 0;

   public static PlayerHelmForceInducer getOrCreate(ServerShip ship) {
      PlayerHelmForceInducer obj = (PlayerHelmForceInducer)ship.getAttachment(PlayerHelmForceInducer.class);
      if (obj == null) {
         obj = new PlayerHelmForceInducer();
         ship.saveAttachment(PlayerHelmForceInducer.class, obj);
      }

      return obj;
   }

   protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookUp, @NotNull LogicalPlayerHelm logicalPlayerHelm) {
      physShip.setDoFluidDrag(false);
      playerHelmControl(PhysShipWrapper.of(physShip), logicalPlayerHelm);
   }

   public static void playerHelmControl(@NotNull PhysShipWrapper ship, @NotNull LogicalPlayerHelm context) {
      PlayerHelmControlProperty property = context.property();
      double mass = ship.getMass();
      double inertia = ship.getMomentOfInertia().m00();
      double drive = context.controlContext().lerpedThrust;
      double pivot = context.controlContext().lerpedPivot;
      Matrix4dc s2w = ship.getTransform().getShipToWorld();
      Matrix4dc w2s = ship.getTransform().getWorldToShip();
      Vector3dc fwd_sc = context.direction();
      Vector3dc fwd_wc = s2w.transformDirection(fwd_sc, new Vector3d());
      Vector3dc omg_wc = ship.getAngularVelocity();
      Vector3dc omg_sc = w2s.transformDirection(omg_wc, new Vector3d());
      Vector3dc vel_wc = ship.getVelocity();
      Vector3dc vel_sc = w2s.transformDirection(vel_wc, new Vector3d());
      double vel_fwd = vel_sc.dot(fwd_sc);
      double pvt_couple = TaovMinecraftUtils.computeCoupled(vel_fwd, pivot, property.fwdCoupleRatio);
      Vector3dc up_sc = new Vector3d(0.0, 1.0, 0.0);
      Vector3dc up_wc = s2w.transformDirection(new Vector3d(0.0, 1.0, 0.0));
      Vector3d target_up_wc = new Vector3d(0.0, 1.0, 0.0);
      Vector3d vel_hz = new Vector3d(vel_wc.x(), 0.0, vel_wc.z());
      if (vel_hz.lengthSquared() > 0.01) {
         vel_hz.normalize();
         Vector3d right_wc = vel_hz.cross(new Vector3d(0.0, 1.0, 0.0), new Vector3d());
         double tilt_mag = vel_fwd * pvt_couple * -0.02;
         target_up_wc.set(new Vector3d(0.0, 1.0, 0.0).sub(right_wc.mul(tilt_mag, new Vector3d())).normalize());
      }

      context.controlContext().updateRoll(0.01667, property.rollPeriod, property.rollAmpLerpRate);
      double rollAngle = context.controlContext().rollAngle * 21.0 / (Math.abs(drive) + 21.0);
      if (Math.abs(rollAngle) > 1.0E-4) {
         Vector3d roll_axis = new Vector3d(fwd_wc.x(), 0.0, fwd_wc.z());
         if (roll_axis.lengthSquared() < 1.0E-6) {
            roll_axis.set(fwd_wc);
         }

         roll_axis.normalize();
         target_up_wc.rotateAxis(rollAngle, roll_axis.x(), roll_axis.y(), roll_axis.z()).normalize();
      }

      Vector3dc rot_wc = VSMathUtils.safeNormalize(up_wc.cross(target_up_wc, new Vector3d()));
      double stab_err = target_up_wc.angle(up_wc);
      Vector3dc rot_damp_wc = omg_wc.mul(property.rotDamp * inertia, new Vector3d());
      Vector3dc rot_pivot_sc = up_sc.mul(property.rotPivotDrive * (pvt_couple - omg_sc.y()) * inertia, new Vector3d());
      Vector3dc rot_stab_wc = rot_wc.mul(property.rotStabDrive * inertia * stab_err, new Vector3d());
      Vector3dc fwd_drive_sc = fwd_sc.mul(property.fwdThrustDrive * (drive - vel_fwd) * mass, new Vector3d());
      Vector3dc fwd_damp_wc = tangent(vel_wc, fwd_wc).mul(property.fwdDamp * mass, new Vector3d());
      Vector3dc controlTorque = new Vector3d().add(rot_damp_wc).add(s2w.transformDirection(rot_pivot_sc, new Vector3d())).add(rot_stab_wc);
      Vector3dc controlForce = new Vector3d().add(s2w.transformDirection(fwd_drive_sc, new Vector3d())).add(fwd_damp_wc);
      context.controlContext()
         .update(
            property.cruiseAccelerationRate,
            context.thrust(),
            property.cruiseMaxAcceleration,
            property.cruiseAngularAccelerationRate,
            context.pivot(),
            property.cruiseMaxAngularAcceleration,
            0.01667,
            context.maxPivot(),
            context.maxThrust()
         );
      ship.applyInvariantForce(MathUtils.nonNan(controlForce));
      ship.applyInvariantTorque(MathUtils.nonNan(controlTorque));
   }

   public static Vector3dc tangent(Vector3dc v0, Vector3dc ref) {
      return v0.sub(ref.mul(v0.dot(ref), new Vector3d()), new Vector3d());
   }

   public static Vector3dc projection(Vector3dc v0, Vector3dc ref) {
      return ref.mul(v0.dot(ref), new Vector3d());
   }
}
