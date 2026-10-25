/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.ServerShipTransformProvider
 *  org.valkyrienskies.core.api.ships.ServerShipTransformProvider$NextTransformAndVelocityData
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 */
package com.verr1.controlcraft.content.valkyrienskies.transform;

import com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose;
import com.verr1.controlcraft.foundation.vsapi.PhysPose;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ServerShipTransformProvider;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

public class KinematicMotorTransformProvider
implements ServerShipTransformProvider {
    private PhysPose targetPose = ImmutablePhysPose.EMPTY;
    private int live = 10;
    private final int MAX_LIVE = 10;
    private long id = -1L;

    public void set(@NotNull PhysPose pose) {
        this.targetPose = pose;
        this.setAlive();
    }

    public KinematicMotorTransformProvider withID(long id) {
        this.id = id;
        return this;
    }

    public static KinematicMotorTransformProvider replaceOrCreate(ServerShip ship) {
        ship.setEnableKinematicVelocity(true);
        ship.setStatic(true);
        if (ship.getTransformProvider() instanceof KinematicMotorTransformProvider) {
            return (KinematicMotorTransformProvider)ship.getTransformProvider();
        }
        KinematicMotorTransformProvider prov = new KinematicMotorTransformProvider().withID(ship.getId());
        ship.setTransformProvider((ServerShipTransformProvider)prov);
        return prov;
    }

    private void setAlive() {
        this.live = 10;
    }

    private void tickLive() {
        if (this.live > 0) {
            --this.live;
        }
    }

    private boolean isAlive() {
        return this.live > 0;
    }

    @Nullable
    public ServerShipTransformProvider.NextTransformAndVelocityData provideNextTransformAndVelocity(@NotNull ShipTransform prevTickTransform, @NotNull ShipTransform thisTickTransform) {
        this.tickLive();
        if (!this.isAlive()) {
            return null;
        }
        return new ServerShipTransformProvider.NextTransformAndVelocityData((ShipTransform)new ShipTransformImpl(this.targetPose.getPos(), thisTickTransform.getPositionInShip(), this.targetPose.getRot(), thisTickTransform.getShipToWorldScaling()), (Vector3dc)new Vector3d(), (Vector3dc)new Vector3d());
    }
}

