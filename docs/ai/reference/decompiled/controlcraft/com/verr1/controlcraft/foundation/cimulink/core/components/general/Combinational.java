/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import java.util.stream.IntStream;

public abstract class Combinational
extends NamedComponent {
    public final List<Integer> allOutputs = IntStream.range(0, this.m()).boxed().toList();

    public Combinational(List<String> inputs, List<String> outputs) {
        super(inputs, outputs);
    }

    @Override
    public final void onInputChange(Integer ... indexes) {
        if (indexes.length == 0) {
            return;
        }
        this.updateOutput(this.transform(this.retrieveInput()));
    }

    @Override
    public List<Integer> propagateTo(int $) {
        return this.allOutputs;
    }

    @Override
    public final void onPositiveEdge() {
    }

    protected abstract List<Double> transform(List<Double> var1);
}

