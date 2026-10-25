/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general.ad;

import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;

public class ADConverter
extends Combinational {
    private double threshold;

    public ADConverter(int n, double threshold) {
        super(ArrayUtils.createInputNames(n), ArrayUtils.createOutputNames(n));
        this.threshold = threshold;
    }

    public double threshold() {
        return this.threshold;
    }

    public void setThreshold(double threshold) {
        this.threshold = threshold;
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        return ArrayUtils.mapToList(inputs, d -> d < this.threshold ? 0.0 : 1.0);
    }
}

