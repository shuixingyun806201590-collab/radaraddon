/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.sources;

import com.verr1.controlcraft.foundation.cimulink.core.api.StateFactory;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import java.util.List;
import kotlin.Pair;

public abstract class SignalGenerator<S>
extends Temporal<S> {
    public SignalGenerator(StateFactory<S> defaultState) {
        super(List.of("@signal"), List.of("signal"), defaultState);
    }

    @Override
    protected Pair<List<Double>, S> transit(List<Double> input, S state) {
        return new Pair(List.of(Double.valueOf(this.generate(state))), this.next(state));
    }

    protected abstract double generate(S var1);

    protected abstract S next(S var1);
}

