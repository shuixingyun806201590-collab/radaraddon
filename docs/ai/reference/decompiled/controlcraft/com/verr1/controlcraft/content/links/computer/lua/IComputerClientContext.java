/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.links.computer.lua;

import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.IComputerCommonContext;

public interface IComputerClientContext
extends IComputerCommonContext {
    public ComputerScreen getScreen();

    public ComputerNetworkHandler getNetworkHandler();
}

