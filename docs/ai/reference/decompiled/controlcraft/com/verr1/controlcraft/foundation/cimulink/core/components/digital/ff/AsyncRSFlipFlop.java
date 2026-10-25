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

public class AsyncRSFlipFlop
extends BooleanTemporal<Boolean> {
    public AsyncRSFlipFlop() {
        super(List.of("R", "S", "clk"), List.of("Q"), () -> false);
    }

    @Override
    protected Pair<List<Boolean>, Boolean> transitBoolean(List<Boolean> input, Boolean lastClock) {
        boolean R = input.get(0);
        boolean S = input.get(1);
        boolean clk = input.get(2);
        boolean out = false;
        out = R && !S ? false : (!R && S ? true : (R && S ? lastClock.booleanValue() : lastClock.booleanValue()));
        return new Pair(List.of(Boolean.valueOf(out)), (Object)clk);
    }

    @Override
    public Factory<? extends NamedComponent> factory() {
        return CimulinkFactory.ASYNC_RS_FF;
    }
}

