/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.annotation.JsonAutoDetect
 *  com.fasterxml.jackson.annotation.JsonAutoDetect$Visibility
 *  com.fasterxml.jackson.annotation.JsonIgnore
 *  com.fasterxml.jackson.annotation.JsonIgnoreProperties
 *  kotlin.jvm.functions.Function1
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls;
import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

@JsonAutoDetect(fieldVisibility=JsonAutoDetect.Visibility.ANY, getterVisibility=JsonAutoDetect.Visibility.NONE, isGetterVisibility=JsonAutoDetect.Visibility.NONE, setterVisibility=JsonAutoDetect.Visibility.NONE)
@JsonIgnoreProperties(ignoreUnknown=true)
public class FlapForceInducer
extends ExpirableForceInducer<LogicalFlap> {
    @JsonIgnore
    private final Vector3d currentTickForces = new Vector3d();
    @JsonIgnore
    private final Vector3d currentTickTorque = new Vector3d();
    @JsonIgnore
    private final Vector3d lastTickForces = new Vector3d();
    @JsonIgnore
    private final Vector3d lastTickTorque = new Vector3d();

    public static FlapForceInducer getOrCreate(ServerShip ship) {
        FlapForceInducer obj = (FlapForceInducer)ship.getAttachment(FlapForceInducer.class);
        if (obj == null) {
            obj = new FlapForceInducer();
            ship.saveAttachment(FlapForceInducer.class, (Object)obj);
        }
        return obj;
    }

    public Vector3dc[] lastTickControl() {
        return new Vector3dc[]{new Vector3d((Vector3dc)this.lastTickForces), new Vector3d((Vector3dc)this.lastTickTorque)};
    }

    @Override
    protected void applyControlWithOther(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip) {
        this.currentTickTorque.zero();
        this.currentTickForces.zero();
        super.applyControlWithOther(physShip, lookupPhysShip);
        this.lastTickForces.set((Vector3dc)this.currentTickForces);
        this.lastTickTorque.set((Vector3dc)this.currentTickTorque);
    }

    @Override
    protected void consume(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip, @NotNull LogicalFlap context) {
        Vector3dc[] ft = InducerControls.flapTickControls(context, PhysShipWrapper.of(physShip));
        if (ft == null) {
            return;
        }
        this.currentTickForces.add(ft[0]);
        this.currentTickTorque.add(ft[1]);
    }
}
