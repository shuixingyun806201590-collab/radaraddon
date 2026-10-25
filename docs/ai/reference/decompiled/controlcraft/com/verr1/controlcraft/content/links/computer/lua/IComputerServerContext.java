/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.luaj.vm2.LuaError
 */
package com.verr1.controlcraft.content.links.computer.lua;

import com.verr1.controlcraft.content.links.computer.ComputerBusHandler;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.lua.IComputerCommonContext;
import org.luaj.vm2.LuaError;

public interface IComputerServerContext
extends IComputerCommonContext {
    public void onError(LuaError var1);

    public ComputerBusHandler getCimulinkBus();

    public ComputerNetworkHandler getNetworkHandler();
}

