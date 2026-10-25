/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.lua.ComputerDelegateHandler;

public class ComputerClientEventHandler
extends ComputerDelegateHandler {
    public ComputerClientEventHandler(ComputerBlockEntity delegate) {
        super(delegate);
    }

    public void onClientTick() {
        if (this.delegate.clientLua == null) {
            return;
        }
        this.delegate.clientLua.onClientTick();
    }
}

