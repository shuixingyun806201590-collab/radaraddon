/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.impl.game.ships.PhysShipImpl
 */
package com.verr1.controlcraft.foundation.data;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.CCUtils;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.impl.game.ships.PhysShipImpl;

public record ShipPhysics(Vector3dc velocity, Vector3dc omega, Vector3dc position, Vector3dc positionInShip, Quaterniondc quaternion, Matrix3dc inertiaTensor, Matrix3dc rotationMatrix, Matrix4dc s2wTransform, Matrix4dc w2sTransform, double mass, double scale, Long ID) {
    public static ShipPhysics EMPTY = new ShipPhysics((Vector3dc)new Vector3d(), (Vector3dc)new Vector3d(), (Vector3dc)new Vector3d(), (Vector3dc)new Vector3d(), (Quaterniondc)new Quaterniond(), (Matrix3dc)new Matrix3d(), (Matrix3dc)new Matrix3d(), (Matrix4dc)new Matrix4d(), (Matrix4dc)new Matrix4d(), 0.0, 1.0, -1L);

    public static ShipPhysics of(@Nullable PhysShip ship_) {
        if (ship_ == null) {
            return EMPTY;
        }
        PhysShipWrapper ship = new PhysShipWrapper((PhysShipImpl)ship_);
        return new ShipPhysics((Vector3dc)new Vector3d(ship.getVelocity()), (Vector3dc)new Vector3d(ship.getAngularVelocity()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInWorld()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInShip()), (Quaterniondc)new Quaterniond(ship.getTransform().getShipToWorldRotation()), (Matrix3dc)new Matrix3d(ship.getMomentOfInertia()), (Matrix3dc)new Matrix3d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getWorldToShip()), ship.getMass(), ship.getTransform().getShipToWorldScaling().get(0), ship.getId());
    }

    public static ShipPhysics of(@Nullable ServerShip ship) {
        if (ship == null) {
            return EMPTY;
        }
        return new ShipPhysics((Vector3dc)new Vector3d(ship.getVelocity()), (Vector3dc)new Vector3d(ship.getOmega()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInWorld()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInShip()), (Quaterniondc)new Quaterniond(ship.getTransform().getShipToWorldRotation()), (Matrix3dc)new Matrix3d(ship.getInertiaData().getMomentOfInertiaTensor()), (Matrix3dc)new Matrix3d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getWorldToShip()), ship.getInertiaData().getMass(), ship.getTransform().getShipToWorldScaling().get(0), ship.getId());
    }

    public static ShipPhysics of(@Nullable Ship ship) {
        if (ship == null) {
            return EMPTY;
        }
        return new ShipPhysics((Vector3dc)new Vector3d(ship.getVelocity()), (Vector3dc)new Vector3d(ship.getOmega()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInWorld()), (Vector3dc)new Vector3d(ship.getTransform().getPositionInShip()), (Quaterniondc)new Quaterniond(ship.getTransform().getShipToWorldRotation()), (Matrix3dc)new Matrix3d(), (Matrix3dc)new Matrix3d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getShipToWorld()), (Matrix4dc)new Matrix4d(ship.getTransform().getWorldToShip()), 1.0, ship.getTransform().getShipToWorldScaling().get(0), ship.getId());
    }

    public Map<String, Object> toLua() {
        return Map.of("velocity", CCUtils.dumpVec3(this.velocity()), "omega", CCUtils.dumpVec3(this.omega()), "position", CCUtils.dumpVec3(this.position()), "positionInShip", CCUtils.dumpVec3(this.positionInShip()), "quaternion", CCUtils.dumpVec4(this.quaternion()), "up", CCUtils.dumpVec3((Vector3dc)this.quaternion().transform(new Vector3d(0.0, 1.0, 0.0))), "mass", this.mass(), "inertia", this.inertiaTensor().m00(), "id", this.ID());
    }
}

