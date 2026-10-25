/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.IArguments
 *  dan200.computercraft.api.lua.ILuaContext
 *  dan200.computercraft.api.lua.LuaException
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.lua.MethodResult
 *  dan200.computercraft.api.peripheral.IComputerAccess
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.transmitter.PeripheralProxyBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.concurrent.ExecutionException;
import org.jetbrains.annotations.Nullable;

public class TransmitterPeripheral
extends AbstractAttachedPeripheral<PeripheralProxyBlockEntity> {
    public TransmitterPeripheral(PeripheralProxyBlockEntity peripheralProxyBlockEntity) {
        super(peripheralProxyBlockEntity);
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof TransmitterPeripheral)) {
            return false;
        }
        TransmitterPeripheral p = (TransmitterPeripheral)iPeripheral;
        return ((PeripheralProxyBlockEntity)((Object)this.getTarget())).m_58899_() == ((PeripheralProxyBlockEntity)((Object)p.getTarget())).m_58899_();
    }

    @Override
    public String getType() {
        return "transmitter";
    }

    @LuaFunction
    public final MethodResult callRemote(IComputerAccess access, ILuaContext context, IArguments arguments) throws LuaException {
        String remoteName = arguments.getString(0);
        String methodName = arguments.getString(1);
        try {
            return ((PeripheralProxyBlockEntity)((Object)this.getTarget())).callRemote(access, context, remoteName, methodName, arguments.drop(2));
        }
        catch (ExecutionException e) {
            ControlCraft.LOGGER.error("Error while calling remote method", (Throwable)e);
            return MethodResult.of((Object)"Error while calling remote method");
        }
    }

    @LuaFunction
    public final MethodResult callRemoteAsync(IComputerAccess access, ILuaContext context, IArguments arguments) throws LuaException {
        String slotName = arguments.getString(0);
        String remoteName = arguments.getString(1);
        String methodName = arguments.getString(2);
        try {
            return ((PeripheralProxyBlockEntity)((Object)this.getTarget())).callRemoteAsync(access, context, slotName, remoteName, methodName, arguments.drop(3));
        }
        catch (ExecutionException e) {
            ControlCraft.LOGGER.error("Error while calling remote method", (Throwable)e);
            return MethodResult.of((Object)"Error while calling remote method");
        }
    }

    @LuaFunction
    public void setProtocol(long p) {
        ((PeripheralProxyBlockEntity)((Object)this.getTarget())).setProtocol(p);
    }
}

