/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.content.blocks.motor.AbstractDynamicMotor;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.Plant;

public class MotorPlant
extends Plant {
    private final AbstractDynamicMotor plant;

    public MotorPlant(AbstractDynamicMotor plant) {
        super(new Plant.builder().in("target", plant::setTargetAccordingly).in("lock", l -> plant.lockAsync(l > 0.5)).in("torque", plant::setOutputTorque).out("current", () -> plant.getController().getValue()).out("angle", plant::getCachedServoAngle).out("omega", plant::getCachedServoAngularVelocity));
        this.plant = plant;
    }

    private AbstractDynamicMotor plant() {
        return this.plant;
    }
}

