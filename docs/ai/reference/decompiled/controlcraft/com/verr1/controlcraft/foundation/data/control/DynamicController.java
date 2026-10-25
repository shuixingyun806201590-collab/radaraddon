/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.content.gui.layouts.api.ISerializableDynamicController
 *  com.verr1.controlcraft.utils.InputChecker
 *  com.verr1.controlcraft.utils.MathUtils
 */
package com.verr1.controlcraft.foundation.data.control;

import com.verr1.controlcraft.content.gui.layouts.api.ISerializableDynamicController;
import com.verr1.controlcraft.foundation.data.control.PID;
import com.verr1.controlcraft.utils.InputChecker;
import com.verr1.controlcraft.utils.MathUtils;

public class DynamicController
implements ISerializableDynamicController {
    private double curr_err = 0.0;
    private double prev_err = 0.0;
    private double curr = 0.0;
    private double integral_err = 0.0;
    private final double MAX_INTEGRAL = 100.0;
    private double p = 0.0;
    private double d = 0.0;
    private double i = 0.0;
    private final double ts = 0.01667;
    private double target = 0.0;

    public synchronized void overrideError(double value) {
        this.curr = value;
        this.prev_err = this.curr_err;
        this.curr_err = this.target - value;
        this.integral_err = MathUtils.clamp((double)(this.integral_err + this.curr_err * 0.01667), (double)100.0);
    }

    public synchronized void setTarget(double target) {
        this.target = target;
    }

    public double calculateControlValueScaleAngular() {
        return this.p * MathUtils.radErrFix((double)this.curr_err) + this.d * MathUtils.radErrFix((double)(this.curr_err - this.prev_err)) / 0.01667 + this.i * this.integral_err;
    }

    public double calculateControlValueScaleLinear() {
        return this.p * this.curr_err + this.d * (this.curr_err - this.prev_err) / 0.01667 + this.i * this.integral_err;
    }

    public double calculateControlValueScaleNonlinear() {
        double ce = MathUtils.clamp((double)this.curr_err, (double)2.0);
        double pv = Math.signum(ce) * (Math.exp(Math.abs(ce) / 0.2) - 1.0);
        return this.p * pv + this.d * (this.curr_err - this.prev_err) / 0.01667 + this.i * this.integral_err;
    }

    public double calculateControlValueScale(boolean angular) {
        return angular ? this.calculateControlValueScaleAngular() : this.calculateControlValueScaleLinear();
    }

    public double calculateWithLimitContext(boolean angular, double limit, double absVelocity) {
        return angular ? this.calculateAngularWithLimitContext(limit, absVelocity) : this.calculateControlValueScaleLinear();
    }

    public double calculateAngularWithLimitContext(double limit, double absVelocity) {
        boolean overSpeed = Math.abs(absVelocity) > limit;
        boolean approaching = Math.abs(this.curr_err) < 0.2;
        double fix_err = MathUtils.radErrFix((double)(this.curr_err - this.prev_err));
        double derivative = Math.abs(fix_err) > Math.abs(absVelocity) * 0.01667 * 3.0 ? 0.0 : this.d * fix_err / 0.01667;
        double proportional = !approaching && overSpeed ? 0.0 : this.p * MathUtils.radErrFix((double)this.curr_err);
        return proportional + derivative + this.i * this.integral_err;
    }

    public DynamicController setPID(double p, double i, double d) {
        this.setP(p);
        this.setI(i);
        this.setD(d);
        return this;
    }

    public DynamicController setP(double p) {
        this.p = InputChecker.clampPIDInput((double)p);
        return this;
    }

    public DynamicController setI(double i) {
        this.i = InputChecker.clampPIDInput((double)i);
        return this;
    }

    public DynamicController setD(double d) {
        this.d = InputChecker.clampPIDInput((double)d);
        return this;
    }

    public DynamicController withPID(PID param) {
        this.PID(param);
        return this;
    }

    public void PID(PID param) {
        this.setPID(param.p(), param.i(), param.d());
    }

    public PID PID() {
        return new PID(this.p, this.i, this.d);
    }

    public double getTarget() {
        return this.target;
    }

    public double getValue() {
        return this.curr;
    }
}
