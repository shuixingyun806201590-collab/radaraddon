/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public class EulerSensor
extends NamedComponent {
    private final SensorBlockEntity sp;

    public EulerSensor(SensorBlockEntity sp) {
        super(List.of(), List.of("yaw", "pitch", "roll"));
        this.sp = sp;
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
        Quaterniondc q = this.sp.getQuaternion();
        Vector3d e = q.getEulerAnglesYXZ(new Vector3d());
        this.updateOutput(List.of(Double.valueOf(e.y()), Double.valueOf(e.x()), Double.valueOf(e.z())));
    }
}

