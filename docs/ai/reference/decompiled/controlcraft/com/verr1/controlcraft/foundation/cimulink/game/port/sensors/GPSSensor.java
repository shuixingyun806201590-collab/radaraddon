/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import org.joml.Vector3dc;

public class GPSSensor
extends NamedComponent {
    private final SensorBlockEntity sp;

    public GPSSensor(SensorBlockEntity sp) {
        super(List.of(), List.of("x", "y", "z"));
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
        Vector3dc position = this.sp.getSensorPosition();
        this.updateOutput(List.of(Double.valueOf(position.x()), Double.valueOf(position.y()), Double.valueOf(position.z())));
    }
}

