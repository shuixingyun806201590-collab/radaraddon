/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.vectors;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;

public class SafeNorm
extends Combinational {
    public SafeNorm() {
        super(List.of("x", "y", "z"), List.of("nx", "ny", "nz"));
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        double z0;
        double y0;
        double x0 = inputs.get(0);
        double magnitude = Math.sqrt(x0 * x0 + (y0 = inputs.get(1).doubleValue()) * y0 + (z0 = inputs.get(2).doubleValue()) * z0);
        if (magnitude < 1.0E-6) {
            return List.of(Double.valueOf(0.0), Double.valueOf(0.0), Double.valueOf(0.0));
        }
        return List.of(Double.valueOf(x0 / magnitude), Double.valueOf(y0 / magnitude), Double.valueOf(z0 / magnitude));
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.V_NORM;
    }
}

