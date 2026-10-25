/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general.ad;

import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import java.util.List;

public class ConstComparator
extends Combinational {
    private double threshold;

    public ConstComparator(double threshold) {
        super(List.of("i"), List.of("i>th", "i<th", "i=th"));
        this.threshold = threshold;
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        double i = inputs.get(0);
        return List.of(Double.valueOf(i > this.threshold ? 1.0 : 0.0), Double.valueOf(i < this.threshold ? 1.0 : 0.0), Double.valueOf(Math.abs(i - this.threshold) < 1.0E-5 ? 1.0 : 0.0));
    }
}

