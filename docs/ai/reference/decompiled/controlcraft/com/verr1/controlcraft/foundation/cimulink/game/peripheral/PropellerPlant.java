/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class PropellerPlant
extends Plant {
    private final PropellerControllerBlockEntity plant;

    public PropellerPlant(PropellerControllerBlockEntity plant) {
        super(new Plant.builder().in("target", plant::setTargetSpeed));
        this.plant = plant;
    }

    private PropellerControllerBlockEntity plant() {
        return this.plant;
    }
}

