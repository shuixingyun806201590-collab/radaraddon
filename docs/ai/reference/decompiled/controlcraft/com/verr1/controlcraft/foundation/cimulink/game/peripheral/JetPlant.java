/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class JetPlant
extends Plant {
    private final JetBlockEntity plant;

    public JetPlant(JetBlockEntity plant) {
        super(new Plant.builder().in("thrust", t -> plant.thrust.write((Double)t)).in("horizontal", t -> plant.horizontalAngle.write((Double)t)).in("vertical", t -> plant.verticalAngle.write((Double)t)));
        this.plant = plant;
    }

    private JetBlockEntity plant() {
        return this.plant;
    }
}

