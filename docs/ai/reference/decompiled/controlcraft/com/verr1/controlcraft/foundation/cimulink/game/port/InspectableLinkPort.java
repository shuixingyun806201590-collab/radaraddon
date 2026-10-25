/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.verr1.controlcraft.foundation.cimulink.game.port.SwitchableLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.types.Inspectable;

public abstract class InspectableLinkPort<T extends Enum<?>>
extends SwitchableLinkPort<T> {
    protected InspectableLinkPort(T defaultValue) {
        super(defaultValue, v -> ((Inspectable)((Object)v)).inspector().get());
    }

    @Override
    protected abstract Class<T> clazz();
}

