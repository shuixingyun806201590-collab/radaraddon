/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.links.ccbridge.CCBridgeBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class LinkBridgePeripheral
extends AbstractAttachedPeripheral<CCBridgeBlockEntity> {
    public LinkBridgePeripheral(CCBridgeBlockEntity target) {
        super(target);
    }

    @Override
    public String getType() {
        return "cc_link_bridge";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof LinkBridgePeripheral)) {
            return false;
        }
        LinkBridgePeripheral p = (LinkBridgePeripheral)iPeripheral;
        return ((CCBridgeBlockEntity)this.getTarget()).m_58899_() == ((CCBridgeBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final void setInput(int index, double val) {
        ((CCBridgeBlockEntity)this.getTarget()).setToCircuit(index, val);
    }

    @LuaFunction
    public final double getOutput(int index) {
        return ((CCBridgeBlockEntity)this.getTarget()).getFromCircuit(index);
    }
}

