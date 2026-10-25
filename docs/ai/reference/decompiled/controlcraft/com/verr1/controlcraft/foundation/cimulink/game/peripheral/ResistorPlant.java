/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MainThreadPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class ResistorPlant
extends MainThreadPlant<KineticResistorBlockEntity> {
    public ResistorPlant(KineticResistorBlockEntity kbe) {
        super(new Plant.builder().in("ratio", t -> ResistorPlant.schedule(kbe, t, KineticResistorBlockEntity::setRatio)), kbe);
    }
}

