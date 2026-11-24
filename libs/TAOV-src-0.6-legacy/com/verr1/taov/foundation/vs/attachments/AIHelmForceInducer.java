package com.verr1.taov.foundation.vs.attachments;

import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import com.verr1.taov.blocks.ai_helm.HelmControlProperty;
import com.verr1.taov.foundation.vs.contexts.LogicalHelm;
import com.verr1.taov.util.TaovMinecraftUtils;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class AIHelmForceInducer extends ExpirableForceInducer<LogicalHelm> {
   public static AIHelmForceInducer getOrCreate(ServerShip ship) {
      AIHelmForceInducer obj = (AIHelmForceInducer)ship.getAttachment(AIHelmForceInducer.class);
      if (obj == null) {
         obj = new AIHelmForceInducer();
         ship.saveAttachment(AIHelmForceInducer.class, obj);
      }

      return obj;
   }

   protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookUp, @NotNull LogicalHelm logicalHelm) {
      physShip.setDoFluidDrag(false);
      aiHelmControl(PhysShipWrapper.of(physShip), logicalHelm);
   }

   public static void aiHelmControl(@NotNull PhysShipWrapper ship, @NotNull LogicalHelm context) {
      HelmControlProperty property = context.property();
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
      Vector3dc rot_wc = VSMathUtils.safeNormalize(up_wc.cross(up_sc, new Vector3d()));
      double stab_err = up_sc.angle(up_wc);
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
            0.01667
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
