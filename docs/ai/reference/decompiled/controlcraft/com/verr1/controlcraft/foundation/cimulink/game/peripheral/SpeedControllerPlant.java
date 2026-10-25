/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MainThreadPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class SpeedControllerPlant
extends MainThreadPlant<SpeedControllerBlockEntity> {
    public SpeedControllerPlant(SpeedControllerBlockEntity sp) {
        super(new Plant.builder().in("target", s -> SpeedControllerPlant.schedule(sp, s, SpeedControllerPlant::accept)).out("speed", () -> sp.getSpeed()), sp);
    }

    private static void accept(SpeedControllerBlockEntity sp, double t) {
        sp.targetSpeed.setValue((int)t);
    }
}

