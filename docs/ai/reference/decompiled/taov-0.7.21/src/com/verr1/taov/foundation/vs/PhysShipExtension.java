package com.verr1.taov.foundation.vs;

import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ChunkClaim;
import org.valkyrienskies.core.api.ships.properties.IShipActiveChunksSet;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.PhysInertia;
import org.valkyrienskies.core.impl.game.ships.PhysShipImpl;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;
import org.valkyrienskies.physics_api.PoseVel;

public class PhysShipExtension implements IPhysObject, Ship {
   @Nullable
   public final PhysShipImpl impl;

   public PhysShipExtension(@Nullable PhysShipImpl physShip) {
      this.impl = physShip;
   }

   public static PhysShipExtension of(@Nullable PhysShip impl) {
      return new PhysShipExtension(impl instanceof PhysShipImpl ? (PhysShipImpl)impl : null);
   }

   public Optional<PhysShipImpl> implOptional() {
      return Optional.ofNullable(this.impl);
   }

   @Override
   public double getMass() {
      return Optional.ofNullable(this.impl).map(PhysShipImpl::get_inertia).<Double>map(PhysInertia::getShipMass).orElse(1.0);
   }

   @Override
   public Matrix3dc getMomentOfInertia() {
      return Optional.ofNullable(this.impl).map(PhysShipImpl::get_inertia).<Matrix3dc>map(PhysInertia::getMomentOfInertiaTensor).orElse(new Matrix3d());
   }

   @Override
   public long getId() {
      return Optional.ofNullable(this.impl).<Long>map(PhysShipImpl::getId).orElse(-1L);
   }

   @Override
   public String getSlug() {
      return "wrapper";
   }

   @Override
   public void applyInvariantForce(Vector3dc f) {
      Optional.ofNullable(this.impl).ifPresent(p -> p.applyInvariantForce(f));
   }

   @Override
   public void applyRotDependentInvariantForce(Vector3dc f) {
      Optional.ofNullable(this.impl).ifPresent(p -> p.applyRotDependentForce(f));
   }

   @Override
   public void applyInvariantTorque(Vector3dc t) {
      Optional.ofNullable(this.impl).ifPresent(p -> p.applyInvariantTorque(t));
   }

   @Override
   public void applyInvariantForceToPos(Vector3dc f, Vector3dc p) {
      Optional.ofNullable(this.impl).ifPresent(s -> s.applyInvariantForceToPos(f, p));
   }

   @Override
   public void applyRotDependentForceToPos(Vector3dc f, Vector3dc p) {
      Optional.ofNullable(this.impl).ifPresent(s -> s.applyRotDependentForceToPos(f, p));
   }

   @NotNull
   @Override
   public ShipTransform getTransform() {
      return Optional.ofNullable(this.impl).<ShipTransform>map(PhysShipImpl::getTransform).orElse(ShipTransformImpl.Companion.createEmpty());
   }

   @NotNull
   @Override
   public ShipTransform getPrevTickTransform() {
      return this.getTransform();
   }

   @NotNull
   public ChunkClaim getChunkClaim() {
      throw new UnsupportedOperationException();
   }

   @NotNull
   public String getChunkClaimDimension() {
      throw new UnsupportedOperationException();
   }

   public void setChunkClaimDimension(@NotNull String s) {
      throw new UnsupportedOperationException();
   }

   @NotNull
   @Override
   public AABBdc getWorldAABB() {
      return this.getTransform().createEmptyAABB();
   }

   @Nullable
   @Override
   public AABBic getShipAABB() {
      throw new UnsupportedOperationException();
   }

   private PoseVel getPoseVel() {
      return Optional.ofNullable(this.impl).<PoseVel>map(PhysShipImpl::getPoseVel).orElse(PoseVel.Companion.createPoseVel(new Vector3d(), new Quaterniond()));
   }

   @NotNull
   @Override
   public Vector3dc getVelocity() {
      return this.getPoseVel().getVel();
   }

   @NotNull
   @Override
   public Vector3dc getOmega() {
      return this.getPoseVel().getOmega();
   }

   @Override
   public Vector3dc getAngularVelocity() {
      return this.getPoseVel().getOmega();
   }

   @NotNull
   public IShipActiveChunksSet getActiveChunksSet() {
      throw new UnsupportedOperationException();
   }
}
