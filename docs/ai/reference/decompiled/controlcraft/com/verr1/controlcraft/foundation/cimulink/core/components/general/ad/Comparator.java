/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general.ad;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Combinational;
import com.verr1.controlcraft.foundation.cimulink.core.records.ComponentPortName;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;

public class Comparator
extends Combinational {
    public static final double err = 1.0E-5;

    public Comparator() {
        super(List.of("A", "B"), List.of("A>B", "A<B", "A=B"));
    }

    @Override
    protected List<Double> transform(List<Double> inputs) {
        double b;
        double a = inputs.get(0);
        return List.of(Double.valueOf(a >= (b = inputs.get(1).doubleValue()) + 5.0E-6 ? 1.0 : 0.0), Double.valueOf(a <= b - 5.0E-6 ? 1.0 : 0.0), Double.valueOf(Math.abs(a - b) < 1.0E-5 ? 1.0 : 0.0));
    }

    public String a() {
        return this.in(0);
    }

    public String b() {
        return this.in(1);
    }

    public String ge() {
        return this.out(0);
    }

    public String le() {
        return this.out(1);
    }

    public String eq() {
        return this.out(2);
    }

    public ComponentPortName __a() {
        return this.__in(0);
    }

    public ComponentPortName __b() {
        return this.__in(1);
    }

    public ComponentPortName __ge() {
        return this.__out(0);
    }

    public ComponentPortName __le() {
        return this.__out(1);
    }

    public ComponentPortName __eq() {
        return this.__out(2);
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.COMPARATOR;
    }
}

