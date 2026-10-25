/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.control;

import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.nbt.CompoundTag;

public class KinematicController {
    private double target = 0.0;
    private double controlTarget = 0.0;

    public double getControlTarget() {
        return this.controlTarget;
    }

    public void setControlTarget(double controlTarget) {
        this.controlTarget = controlTarget;
    }

    public double getTarget() {
        return this.target;
    }

    public void setTarget(double target) {
        this.target = target;
    }

    public void updateTargetAngular(double ts) {
        this.target = MathUtils.radianReset(this.target + this.controlTarget * ts);
    }

    public void updateTargetLinear(double ts, double min, double max) {
        this.target = MathUtils.clamp(this.target + this.controlTarget * ts, min, max);
    }

    public void updateForcedTarget() {
        this.target = this.controlTarget;
    }

    public void updateLerpedLinearTarget(double speed, double ts) {
        double sign = Math.signum(this.controlTarget - this.target);
        double step = sign * Math.abs(speed) * ts;
        this.target = this.isApproaching(step) ? this.target + step : this.controlTarget;
    }

    private boolean isApproaching(double delta) {
        return Math.signum(this.controlTarget - this.target) == Math.signum(this.controlTarget - this.target - delta);
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("control_target", this.controlTarget);
        return tag;
    }

    public void deserialize(CompoundTag tag) {
        this.controlTarget = tag.m_128459_("control_target");
    }
}

