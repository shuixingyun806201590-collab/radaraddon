/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanTemporal;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import java.util.List;
import kotlin.Pair;

public class AsyncJKFlipFlop
extends BooleanTemporal<JKFFState> {
    public AsyncJKFlipFlop() {
        super(List.of("J", "K", "clk"), List.of("Q", "Qb"), JKFFState::new);
    }

    @Override
    protected Pair<List<Boolean>, JKFFState> transitBoolean(List<Boolean> input, JKFFState state) {
        boolean j = input.get(0);
        boolean k = input.get(1);
        boolean clk = input.get(2);
        boolean lastOutput = state.lastOutput;
        boolean lastClock = state.lastClock;
        if (clk && !lastClock) {
            if (j && !k) {
                lastOutput = true;
            } else if (!j && k) {
                lastOutput = false;
            } else if (j && k) {
                lastOutput = !lastOutput;
            }
        }
        state.lastOutput = lastOutput;
        state.lastClock = clk;
        return new Pair(List.of(Boolean.valueOf(lastOutput), Boolean.valueOf(!lastOutput)), (Object)state);
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.ASYNC_JK_FF;
    }

    public static class JKFFState {
        boolean lastOutput = false;
        boolean lastClock = false;
    }
}

