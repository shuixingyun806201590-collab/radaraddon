/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.general;

import com.verr1.controlcraft.foundation.cimulink.core.api.StateFactory;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import java.util.function.Supplier;
import kotlin.Pair;

public abstract class Temporal<S>
extends NamedComponent {
    private S state;
    private final Supplier<S> stateGetter;

    public Temporal(List<String> inputs, List<String> outputs, StateFactory<S> stateGetter) {
        super(inputs, outputs);
        this.stateGetter = stateGetter;
        this.state = stateGetter.get();
    }

    @Override
    public void onInputChange(Integer ... inputIndexes) {
    }

    @Override
    public List<Integer> propagateTo(int inputIndex) {
        return List.of();
    }

    @Override
    public final void onPositiveEdge() {
        Pair<List<Double>, S> o = this.transit(this.retrieveInput(), this.state);
        this.state = o.getSecond();
        this.updateOutput((List)o.getFirst());
    }

    @Override
    public void reset() {
        this.state = this.stateGetter.get();
    }

    protected abstract Pair<List<Double>, S> transit(List<Double> var1, S var2);
}

