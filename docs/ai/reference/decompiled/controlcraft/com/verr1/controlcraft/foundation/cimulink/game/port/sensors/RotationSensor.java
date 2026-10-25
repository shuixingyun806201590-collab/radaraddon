/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniondc
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import org.joml.Quaterniondc;

public class RotationSensor
extends NamedComponent {
    private final SensorBlockEntity sp;

    public RotationSensor(SensorBlockEntity sp) {
        super(List.of(), List.of("qx", "qy", "qz", "qw"));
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
        this.updateOutput(List.of(Double.valueOf(q.x()), Double.valueOf(q.y()), Double.valueOf(q.z()), Double.valueOf(q.w())));
    }
}

