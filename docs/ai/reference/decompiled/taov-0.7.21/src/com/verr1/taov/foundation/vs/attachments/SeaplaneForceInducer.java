package com.verr1.taov.foundation.vs.attachments;

import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.seaplane_block.SeaplaneProperty;
import com.verr1.taov.foundation.vs.contexts.LogicalSeaplane;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class SeaplaneForceInducer extends ExpirableForceInducer<LogicalSeaplane> {
   public static SeaplaneForceInducer getOrCreate(ServerShip ship) {
      SeaplaneForceInducer obj = (SeaplaneForceInducer)ship.getAttachment(SeaplaneForceInducer.class);
      if (obj == null) {
         obj = new SeaplaneForceInducer();
         ship.saveAttachment(SeaplaneForceInducer.class, obj);
      }

      return obj;
   }

   protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookUp, @NotNull LogicalSeaplane logicalSeaplane) {
      physShip.setDoFluidDrag(logicalSeaplane.doFluidDrag());
      physShip.setBuoyantFactor(logicalSeaplane.property().buoyantFactor);
      seaplaneDamping(PhysShipWrapper.of(physShip), logicalSeaplane);
   }

   public static void seaplaneDamping(@NotNull PhysShipWrapper ship, @NotNull LogicalSeaplane context) {
      SeaplaneProperty property = context.property();
      double mass = ship.getMass();
      double inertia = ship.getMomentOfInertia().m00();
      Vector3dc omg_wc = ship.getAngularVelocity();
      Vector3dc vel_wc = ship.getVelocity();
      Vector3dc rot_damp_wc = omg_wc.mul(property.rotDamp * inertia, new Vector3d());
      Vector3dc fwd_damp_wc = vel_wc.mul(property.fwdDamp * mass, new Vector3d());
      Vector3dc controlTorque = new Vector3d().add(rot_damp_wc);
      Vector3dc controlForce = new Vector3d().add(fwd_damp_wc);
      ship.applyInvariantForce(MathUtils.nonNan(controlForce));
      ship.applyInvariantTorque(MathUtils.nonNan(controlTorque));
   }
}
