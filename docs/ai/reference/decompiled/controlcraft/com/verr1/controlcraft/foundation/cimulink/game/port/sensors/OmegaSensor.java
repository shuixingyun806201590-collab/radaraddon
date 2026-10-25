/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Matrix3d
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.ITransformable;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Vector3d;

public class OmegaSensor
extends NamedComponent
implements ITransformable {
    private boolean transformToLocal = false;
    private final SensorBlockEntity sp;

    public OmegaSensor(SensorBlockEntity sp) {
        super(List.of(), List.of("wx", "wy", "wz"));
        this.sp = sp;
    }

    @Override
    public void setLocal(boolean transformToLocal) {
        this.transformToLocal = transformToLocal;
    }

    @Override
    public boolean local() {
        return this.transformToLocal;
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
    }

    @Override
    public void onInputChange(Integer ... inputIndexes) {
    }

    @Override
    public void onPositiveEdge() {
        Matrix3d transform = this.transformToLocal ? this.sp.getTw2s() : new Matrix3d();
        Vector3d omega = transform.transform(this.sp.getAngularVelocity(), new Vector3d());
        this.updateOutput(List.of(Double.valueOf(omega.x()), Double.valueOf(omega.y()), Double.valueOf(omega.z())));
    }
}

