/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.Summary;
import com.verr1.controlcraft.foundation.cimulink.game.port.ISummarizable;

public interface ICompilable<T extends NamedComponent>
extends ISummarizable {
    public T component();

    public Factory<T> factory();

    @Override
    default public Summary summary() {
        return this.factory().summarize((NamedComponent)this.component());
    }
}

