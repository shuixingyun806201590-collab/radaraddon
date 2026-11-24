package com.verr1.taov.foundation.ai.pathing.dwa.space;

import com.google.common.collect.Queues;
import com.verr1.taov.foundation.vs.IPhysObject;
import java.util.Queue;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

public class DwaSimulationBody implements IPhysObject {
   private final double mass;
   private final double inertia;
   private final Queue<Vector3d> appliedForces = Queues.newConcurrentLinkedQueue();
   private final Queue<Vector3d> appliedTorques = Queues.newConcurrentLinkedQueue();
   private final PhysTransform transform = new PhysTransform();
   private final Vector3d velocity = new Vector3d();
   private final Vector3d angularVelocity = new Vector3d();

   public static DwaSimulationBody of(IPhysObject vsShip) {
      return new DwaSimulationBody(
         vsShip.getMass(),
         vsShip.getMomentOfInertia().m00(),
         vsShip.getTransform().getShipToWorldRotation(),
         vsShip.getTransform().getPositionInWorld(),
         vsShip.getVelocity(),
         vsShip.getAngularVelocity()
      );
   }

   public DwaSimulationBody(double mass, double inertia, Quaterniondc rotation, Vector3dc position, Vector3dc velocity, Vector3dc angularVelocity) {
      this.mass = Math.max(0.1, mass);
      this.inertia = Math.max(0.1, inertia);
      this.transform.getMutablePosition().set(position);
      this.transform.getMutableQuaternion().set(rotation);
      this.velocity.set(velocity);
      this.angularVelocity.set(angularVelocity);
   }

   @Override
   public double getMass() {
      return this.mass;
   }

   @Override
   public Matrix3dc getMomentOfInertia() {
      return new Matrix3d().identity().scale(this.inertia);
   }

   @Override
   public long getId() {
      return 0L;
   }

   @Override
   public String getSlug() {
      return "dwa_simulation_body";
   }

   @Override
   public void applyInvariantForce(Vector3dc f) {
      this.appliedForces.add(new Vector3d(f));
   }

   @Override
   public void applyRotDependentInvariantForce(Vector3dc f) {
      throw new UnsupportedOperationException("Use Invariant Force, Torque For Simplicity");
   }

   @Override
   public void applyInvariantTorque(Vector3dc t) {
      this.appliedTorques.add(new Vector3d(t));
   }

   @Override
   public void applyInvariantForceToPos(Vector3dc f, Vector3dc p) {
      throw new UnsupportedOperationException("Use Invariant Force, Torque For Simplicity");
   }

   @Override
   public void applyRotDependentForceToPos(Vector3dc f, Vector3dc p) {
      throw new UnsupportedOperationException("Use Invariant Force, Torque For Simplicity");
   }

   @Override
   public ShipTransform getTransform() {
      return this.transform;
   }

   @Override
   public ShipTransform getPrevTickTransform() {
      throw new UnsupportedOperationException();
   }

   @Override
   public AABBdc getWorldAABB() {
      throw new UnsupportedOperationException("Dwa Simulation Body Is Not Meant To Have AABB");
   }

   @Override
   public AABBic getShipAABB() {
      throw new UnsupportedOperationException("Dwa Simulation Body Is Not Meant To Have AABB");
   }

   @Override
   public Vector3dc getVelocity() {
      return this.velocity;
   }

   @Override
   public Vector3dc getOmega() {
      return this.angularVelocity;
   }

   @Override
   public Vector3dc getAngularVelocity() {
      return this.angularVelocity;
   }

   private static Vector3d pollAndAccumulate(Queue<Vector3d> vectorQueue) {
      Vector3d result = new Vector3d();

      while (!vectorQueue.isEmpty()) {
         result.add((Vector3dc)vectorQueue.poll());
      }

      return result;
   }

   private static Vector3d accumulate(Queue<Vector3d> vectorQueue) {
      Vector3d result = new Vector3d();

      for (Vector3d v : vectorQueue) {
         result.add(v);
      }

      return result;
   }

   public void runTickVerlet(double ts) {
      Vector3dc totalForce = pollAndAccumulate(this.appliedForces).add(new Vector3d(0.0, -10.0 * this.mass, 0.0));
      Vector3dc totalTorque = pollAndAccumulate(this.appliedTorques);
      Vector3d position = this.transform.getMutablePosition();
      Quaterniond s2w = this.transform.getMutableQuaternion();
      Vector3d acceleration = new Vector3d(totalForce).div(this.mass);
      Vector3d halfVelocity = new Vector3d(this.velocity).fma(ts * 0.5, acceleration);
      position.fma(ts, halfVelocity);
      this.velocity.fma(ts * 0.5, acceleration);
      this.integrateRotation(ts, totalTorque, s2w);
   }

   private void integrateRotation(double ts, Vector3dc totalTorque, Quaterniond s2w) {
      Vector3dc angularAcceleration = new Vector3d(totalTorque).div(this.inertia);
      double angle = this.angularVelocity.length() * ts;
      if (angle > 1.0E-12) {
         Vector3d axis = new Vector3d(this.angularVelocity).normalize();
         Quaterniond deltaQ = new Quaterniond().rotateAxis(angle, axis);
         s2w.mul(deltaQ).normalize();
      }

      this.angularVelocity.fma(ts, angularAcceleration);
   }

   public void runTickRK4(double ts) {
      Vector3d totalForce = pollAndAccumulate(this.appliedForces).add(0.0, -10.0 * this.mass, 0.0);
      Vector3d totalTorque = pollAndAccumulate(this.appliedTorques);
      int subSteps = 20;
      this.runSubStep(ts / (double)subSteps, totalTorque.mul((double)subSteps), totalForce.mul((double)subSteps));

      for (int i = 0; i < subSteps - 1; i++) {
         this.runSubStep(ts / (double)subSteps, new Vector3d(), new Vector3d());
      }
   }

   private void runSubStep(double ts, Vector3dc totalTorque, Vector3dc totalForce) {
      Vector3d initPos = new Vector3d(this.transform.getMutablePosition());
      Quaterniond initRot = new Quaterniond(this.transform.getMutableQuaternion());
      Vector3d initVel = new Vector3d(this.velocity);
      Vector3d initAngVel = new Vector3d(this.angularVelocity);
      Vector3d[] velResult = this.integrateRK4Vector(ts, initVel, totalForce, true);
      Vector3d[] angVelResult = this.integrateRK4Vector(ts, initAngVel, totalTorque, false);
      this.velocity.set(velResult[0]);
      this.angularVelocity.set(angVelResult[0]);
      this.transform.getMutablePosition().set(initPos).fma(ts, velResult[1]);
      this.integrateRotationExact(ts, initRot, this.angularVelocity);
   }

   private void integrateRotationExact(double ts, Quaterniond initRot, Vector3d angularVelocity) {
      double angle = angularVelocity.length() * ts;
      if (angle > 1.0E-12) {
         Vector3d axis = angularVelocity.normalize();
         double sinHalf = Math.sin(angle * 0.5);
         double cosHalf = Math.cos(angle * 0.5);
         Quaterniond deltaQ = new Quaterniond(axis.x * sinHalf, axis.y * sinHalf, axis.z * sinHalf, cosHalf);
         this.transform.getMutableQuaternion().set(initRot).mul(deltaQ).normalize();
      } else {
         this.transform.getMutableQuaternion().set(initRot);
      }
   }

   private Vector3d[] integrateRK4Vector(double ts, Vector3d init, Vector3dc constantForceOrTorque, boolean isForce) {
      Vector3d constantAcceleration;
      if (isForce) {
         constantAcceleration = new Vector3d(constantForceOrTorque).div(this.mass);
      } else {
         constantAcceleration = new Vector3d(constantForceOrTorque).div(this.inertia);
      }

      Vector3d k1Vel = new Vector3d(init);
      Vector3d k1Acc = new Vector3d(constantAcceleration);
      Vector3d k2Vel = new Vector3d(init).fma(ts * 0.5, k1Acc);
      Vector3d k2Acc = new Vector3d(constantAcceleration);
      Vector3d k3Vel = new Vector3d(init).fma(ts * 0.5, k2Acc);
      Vector3d k3Acc = new Vector3d(constantAcceleration);
      Vector3d k4Vel = new Vector3d(init).fma(ts, k3Acc);
      Vector3d k4Acc = new Vector3d(constantAcceleration);
      Vector3d finalVel = new Vector3d(init).fma(ts / 6.0, k1Acc.add(k2Acc).add(k2Acc).add(k3Acc).add(k3Acc).add(k4Acc));
      Vector3d avgVel = new Vector3d(k1Vel).add(k2Vel).add(k2Vel).add(k3Vel).add(k3Vel).add(k4Vel).div(6.0);
      return new Vector3d[]{finalVel, avgVel};
   }

   private Vector3d accelerationFunction(Vector3d vel) {
      Vector3d totalForce = pollAndAccumulate(this.appliedForces);
      return totalForce.div(this.mass);
   }

   private Vector3d angularAccelerationFunction(Vector3d angVel) {
      Vector3d totalTorque = pollAndAccumulate(this.appliedTorques);
      return totalTorque.div(this.inertia);
   }

   public void runTick(double physicsTps, int substeps) {
      double dt = 1.0 / (physicsTps * (double)substeps);

      for (int i = 0; i < substeps; i++) {
         this.runSubStep(dt);
      }

      this.clearAppliedForces();
   }

   private void runSubStep(double dt) {
      this.applyAddedForces(dt);
      this.integrate(dt);
   }

   private void applyAddedForces(double dt) {
      Vector3d totalForce = accumulate(this.appliedForces);
      Vector3d totalTorque = accumulate(this.appliedTorques);
      totalForce.add(0.0, -10.0 * this.mass, 0.0);
      Vector3d deltaVelocity = new Vector3d(totalForce).mul(dt / this.mass);
      this.velocity.add(deltaVelocity);
      Vector3d deltaOmega = new Vector3d(totalTorque).mul(dt / this.inertia);
      this.angularVelocity.add(deltaOmega);
   }

   private void integrate(double dt) {
      this.transform.getMutablePosition().fma(dt, this.velocity);
      Quaterniond s2w = this.transform.getMutableQuaternion();
      Vector3d w_sc = s2w.conjugate(new Quaterniond()).transform(this.angularVelocity, new Vector3d());
      this.integrateRotationJOML(dt, s2w, w_sc);
   }

   private void integrateRotationJOML(double dt, Quaterniond rotation, Vector3d angularVelocity) {
      rotation.integrate(dt, angularVelocity.x(), angularVelocity.y(), angularVelocity.z(), rotation);
   }

   private void integrateRotation(double dt, Quaterniond rotation, Vector3d angularVelocity) {
      double angle = angularVelocity.length() * dt;
      if (!(angle < 1.0E-12)) {
         Vector3d axis = new Vector3d(angularVelocity).normalize();
         double halfAngle = angle * 0.5;
         double sinHalf = Math.sin(halfAngle);
         double cosHalf = Math.cos(halfAngle);
         Quaterniond deltaRotation = new Quaterniond(axis.x * sinHalf, axis.y * sinHalf, axis.z * sinHalf, cosHalf);
         rotation.mul(deltaRotation).normalize();
      }
   }

   private void clearAppliedForces() {
      this.appliedForces.clear();
      this.appliedTorques.clear();
   }
}
