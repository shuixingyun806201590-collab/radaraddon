/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.inout;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.Source;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;

public class InputLinkPort
extends BlockLinkPort {
    public InputLinkPort() {
        super(new Source());
    }

    public double peek() {
        return this.__raw().peekOutput(0);
    }

    public void input(double value) {
        ((Source)this.__raw()).setInput(value);
    }

    public void tick() {
    }

    @Override
    public NamedComponent create() {
        return new Source();
    }
}

