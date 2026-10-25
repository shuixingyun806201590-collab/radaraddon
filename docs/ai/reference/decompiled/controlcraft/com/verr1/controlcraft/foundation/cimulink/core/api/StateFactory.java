/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.Contract
 */
package com.verr1.controlcraft.foundation.cimulink.core.api;

import java.util.function.Supplier;
import org.jetbrains.annotations.Contract;

public interface StateFactory<S>
extends Supplier<S> {
    @Override
    @Contract(value="-> new")
    public S get();
}

