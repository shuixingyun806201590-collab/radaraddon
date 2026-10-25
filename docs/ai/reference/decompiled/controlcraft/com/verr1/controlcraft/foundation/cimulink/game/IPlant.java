/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.game;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import org.jetbrains.annotations.NotNull;

public interface IPlant {
    @NotNull
    public NamedComponent plant();

    default public String getName() {
        return this.plant().name();
    }

    default public void setName(String name) {
        this.plant().withName(name);
    }
}

