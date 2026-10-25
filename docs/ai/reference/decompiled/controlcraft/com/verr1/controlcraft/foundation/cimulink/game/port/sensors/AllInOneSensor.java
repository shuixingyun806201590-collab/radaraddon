/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Matrix3d
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.sensors.ITransformable;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AllInOneSensor
extends NamedComponent
implements ITransformable {
    private boolean transformToLocal = false;
    private final SensorBlockEntity sp;

    public AllInOneSensor(SensorBlockEntity sp) {
        super(List.of(), List.of("x", "y", "z", "vx", "vy", "vz", "wx", "wy", "wz", "qx", "qy", "qz", "qw"));
        this.sp = sp;
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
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
    public void onInputChange(Integer ... inputIndexes) {
    }

    @Override
    public void onPositiveEdge() {
        Matrix3d transform = this.transformToLocal ? this.sp.getTw2s() : new Matrix3d();
        Vector3d velocity = transform.transform(this.sp.getSensorVelocity(), new Vector3d());
        Vector3dc position = this.sp.getSensorPosition();
        Vector3d angularVelocity = transform.transform(this.sp.getAngularVelocity(), new Vector3d());
        Quaterniondc q = this.sp.getQuaternion();
        this.updateOutput(List.of(position.x(), position.y(), position.z(), velocity.x(), velocity.y(), velocity.z(), angularVelocity.x(), angularVelocity.y(), angularVelocity.z(), q.x(), q.y(), q.z(), q.w()));
    }
}

