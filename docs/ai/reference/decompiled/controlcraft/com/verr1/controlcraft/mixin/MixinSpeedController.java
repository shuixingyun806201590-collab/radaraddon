/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity
 *  com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.Unique
 */
package com.verr1.controlcraft.mixin;

import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.verr1.controlcraft.mixinducks.ISpeedControllerDuck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value={SpeedControllerBlockEntity.class})
public class MixinSpeedController
implements ISpeedControllerDuck {
    @Shadow(remap=false)
    public ScrollValueBehaviour targetSpeed;
    @Unique
    private boolean controlCraft$hasNextTickSchedule = false;
    @Unique
    private int controlCraft$nextTickSpeed = 0;

    @Override
    public void controlCraft$scheduleNextTick(int speed) {
        this.controlCraft$hasNextTickSchedule = true;
        this.controlCraft$nextTickSpeed = speed;
    }

    @Unique
    private void runSchedule() {
        this.controlCraft$hasNextTickSchedule = false;
        this.targetSpeed.setValue(this.controlCraft$nextTickSpeed);
    }

    @Unique
    public void tick() {
    }
}

