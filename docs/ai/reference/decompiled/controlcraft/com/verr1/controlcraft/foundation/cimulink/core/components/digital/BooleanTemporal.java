/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.digital;

import com.verr1.controlcraft.foundation.cimulink.core.api.StateFactory;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.Collection;
import java.util.List;
import kotlin.Pair;

public abstract class BooleanTemporal<S>
extends Temporal<S> {
    public BooleanTemporal(List<String> inputs, List<String> outputs, StateFactory<S> defaultState) {
        super(inputs, outputs, defaultState);
    }

    @Override
    protected final Pair<List<Double>, S> transit(List<Double> input, S state) {
        Pair<List<Boolean>, S> o = this.transitBoolean(ArrayUtils.mapToList(input, d -> d > 0.5), state);
        return new Pair(ArrayUtils.mapToList((Collection)o.getFirst(), b -> b != false ? 1.0 : 0.0), o.getSecond());
    }

    protected abstract Pair<List<Boolean>, S> transitBoolean(List<Boolean> var1, S var2);
}

