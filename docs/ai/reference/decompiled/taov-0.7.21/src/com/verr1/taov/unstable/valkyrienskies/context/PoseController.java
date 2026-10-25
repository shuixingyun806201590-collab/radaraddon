package com.verr1.taov.unstable.valkyrienskies.context;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class PoseController {
   private final Quaterniond current = new Quaterniond();
   private final Quaterniond previous = new Quaterniond();
   private final Quaterniond target = new Quaterniond();
   private final Quaterniond q_err = new Quaterniond();
   private final Quaterniond q_err_prev = new Quaterniond();
   protected double p = 24.0;
   protected double d = 12.0;
   private double mass = 1.0;
   private double inertia = 1.0;
   private double ts = 0.016666666666666666;

   public void overridePhysics(PhysShipWrapper ship) {
      this.mass = ship.getMass();
      this.inertia = ship.getMomentOfInertia().m00();
      this.previous.set(this.current);
      this.current.set(ship.getTransform().getShipToWorldRotation());
   }

   public void overrideTarget(Quaterniondc q_tar) {
      this.target.set(q_tar);
      this.q_err_prev.set(this.q_err);
      this.q_err.set(new Quaterniond(this.target).mul(new Quaterniond(this.current).conjugate()));
   }

   public Vector3dc calcControlTorque() {
      Quaterniondc q_d = new Quaterniond(this.q_err).conjugate().mul(this.q_err_prev);
      double sign = this.q_err.w() < 0.0 ? -1.0 : 1.0;
      Vector3dc accel_p = new Vector3d(this.q_err.x(), this.q_err.y(), this.q_err.z()).mul(sign * this.p);
      Vector3dc accel_d = new Vector3d(q_d.x(), q_d.y(), q_d.z()).mul(-2.0 / this.ts).mul(this.d);
      return new Vector3d(accel_p).add(accel_d).mul(this.inertia);
   }
}
