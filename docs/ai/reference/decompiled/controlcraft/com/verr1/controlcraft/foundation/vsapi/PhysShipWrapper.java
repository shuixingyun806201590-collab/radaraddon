/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 *  org.joml.primitives.AABBic
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.ships.properties.ChunkClaim
 *  org.valkyrienskies.core.api.ships.properties.IShipActiveChunksSet
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.impl.game.ships.PhysInertia
 *  org.valkyrienskies.core.impl.game.ships.PhysShipImpl
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 *  org.valkyrienskies.physics_api.PoseVel
 */
package com.verr1.controlcraft.foundation.vsapi;

import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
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

public record PhysShipWrapper(@Nullable PhysShipImpl impl) implements Ship
{
    public static PhysShipWrapper of(@Nullable PhysShip impl) {
        return new PhysShipWrapper(impl instanceof PhysShipImpl ? (PhysShipImpl)impl : null);
    }

    public Optional<PhysShipImpl> implOptional() {
        return Optional.ofNullable(this.impl);
    }

    public double getMass() {
        return Optional.ofNullable(this.impl).map(PhysShipImpl::get_inertia).map(PhysInertia::getShipMass).orElse(1.0);
    }

    public Matrix3dc getMomentOfInertia() {
        return Optional.ofNullable(this.impl).map(PhysShipImpl::get_inertia).map(PhysInertia::getMomentOfInertiaTensor).orElse((Matrix3dc)new Matrix3d());
    }

    public long getId() {
        return Optional.ofNullable(this.impl).map(PhysShipImpl::getId).orElse(-1L);
    }

    public String getSlug() {
        return "wrapper";
    }

    public void applyInvariantForce(Vector3dc f) {
        Optional.ofNullable(this.impl).ifPresent(p -> p.applyInvariantForce(f));
    }

    public void applyRotDependentInvariantForce(Vector3dc f) {
        Optional.ofNullable(this.impl).ifPresent(p -> p.applyRotDependentForce(f));
    }

    public void applyInvariantTorque(Vector3dc t) {
        Optional.ofNullable(this.impl).ifPresent(p -> p.applyInvariantTorque(t));
    }

    public void applyInvariantForceToPos(Vector3dc f, Vector3dc p) {
        Optional.ofNullable(this.impl).ifPresent(s -> s.applyInvariantForceToPos(f, p));
    }

    public void applyRotDependentForceToPos(Vector3dc f, Vector3dc p) {
        Optional.ofNullable(this.impl).ifPresent(s -> s.applyRotDependentForceToPos(f, p));
    }

    @NotNull
    public ShipTransform getTransform() {
        return Optional.ofNullable(this.impl).map(PhysShipImpl::getTransform).orElse(ShipTransformImpl.Companion.createEmpty());
    }

    @NotNull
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
    public AABBdc getWorldAABB() {
        return this.getTransform().createEmptyAABB();
    }

    @Nullable
    public AABBic getShipAABB() {
        throw new UnsupportedOperationException();
    }

    private PoseVel getPoseVel() {
        return Optional.ofNullable(this.impl).map(PhysShipImpl::getPoseVel).orElse(PoseVel.Companion.createPoseVel((Vector3dc)new Vector3d(), (Quaterniondc)new Quaterniond()));
    }

    @NotNull
    public Vector3dc getVelocity() {
        return this.getPoseVel().getVel();
    }

    @NotNull
    public Vector3dc getOmega() {
        return this.getPoseVel().getOmega();
    }

    public Vector3dc getAngularVelocity() {
        return this.getPoseVel().getOmega();
    }

    @NotNull
    public IShipActiveChunksSet getActiveChunksSet() {
        throw new UnsupportedOperationException();
    }
}

