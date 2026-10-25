/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.sources;

import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;

public class MultiIO
extends Combinational {
    public MultiIO(int n) {
        super(ArrayUtils.createInputNames(n), ArrayUtils.createOutputNames(n));
    }

    public void setToCircuit(int index, double val) {
        ArrayUtils.AssertRange(index, this.m());
        this.updateOutput(index, val);
    }

    public double getFromCircuit(int index) {
        ArrayUtils.AssertRange(index, this.n());
        return this.peekInput(index);
    }

    @Override
    protected void updateOutput(List<Double> outputValues) {
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        return ArrayUtils.ListOf(this.n(), 0.0);
    }
}

