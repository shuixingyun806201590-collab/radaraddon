/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.analog;

import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;
import kotlin.Pair;

public class Schmitt
extends Temporal<Boolean> {
    private double upThresh = 0.0;
    private double downThresh = 0.0;

    public Schmitt(double upThresh, double downThresh) {
        super(ArrayUtils.SINGLE_INPUT, ArrayUtils.SINGLE_OUTPUT, () -> false);
        this.downThresh = downThresh;
        this.upThresh = upThresh;
    }

    @Override
    protected Pair<List<Double>, Boolean> transit(List<Double> input, Boolean up) {
        double in = input.get(0);
        double out = 0.0;
        boolean nextUp = false;
        if (!up.booleanValue()) {
            out = in > this.upThresh ? this.upThresh : this.downThresh;
            nextUp = in > this.upThresh;
        } else {
            out = in < this.downThresh ? this.downThresh : this.upThresh;
            nextUp = in < this.downThresh;
        }
        return new Pair(List.of(Double.valueOf(out)), (Object)nextUp);
    }
}

