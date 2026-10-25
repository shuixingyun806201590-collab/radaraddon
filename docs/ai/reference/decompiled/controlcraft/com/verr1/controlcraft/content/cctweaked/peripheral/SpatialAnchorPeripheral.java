/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class SpatialAnchorPeripheral
extends AbstractAttachedPeripheral<SpatialAnchorBlockEntity> {
    public SpatialAnchorPeripheral(SpatialAnchorBlockEntity target) {
        super(target);
    }

    @Override
    public String getType() {
        return "spatial";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof SpatialAnchorPeripheral)) {
            return false;
        }
        SpatialAnchorPeripheral p = (SpatialAnchorPeripheral)iPeripheral;
        return ((SpatialAnchorBlockEntity)this.getTarget()).m_58899_() == ((SpatialAnchorBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final void setStatic(boolean isStatic) {
        ((SpatialAnchorBlockEntity)this.getTarget()).setStatic(isStatic);
    }

    @LuaFunction
    public final void setRunning(boolean isRunning) {
        ((SpatialAnchorBlockEntity)this.getTarget()).setRunning(isRunning);
    }

    @LuaFunction
    public final void setOffset(double offset) {
        ((SpatialAnchorBlockEntity)this.getTarget()).setAnchorOffset(offset);
    }

    @LuaFunction
    public final void setPPID(double p, double i, double d) {
        ((SpatialAnchorBlockEntity)this.getTarget()).getSchedule().setPp(p).setIp(i).setDp(d);
    }

    @LuaFunction
    public final void setQPID(double p, double i, double d) {
        ((SpatialAnchorBlockEntity)this.getTarget()).getSchedule().setPq(p).setIq(i).setDq(d);
    }

    @LuaFunction
    public final void setChannel(long channel) {
        ((SpatialAnchorBlockEntity)this.getTarget()).setProtocol(channel);
    }
}

