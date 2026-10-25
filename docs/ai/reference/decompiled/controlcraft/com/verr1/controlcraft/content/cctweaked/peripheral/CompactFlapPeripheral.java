/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class CompactFlapPeripheral
extends AbstractAttachedPeripheral<CompactFlapBlockEntity> {
    public CompactFlapPeripheral(CompactFlapBlockEntity flapBearingBlockEntity) {
        super(flapBearingBlockEntity);
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof CompactFlapPeripheral)) {
            return false;
        }
        CompactFlapPeripheral p = (CompactFlapPeripheral)iPeripheral;
        return ((CompactFlapBlockEntity)this.getTarget()).m_58899_() == ((CompactFlapBlockEntity)p.getTarget()).m_58899_();
    }

    @Override
    public String getType() {
        return "compact_flap";
    }

    @LuaFunction
    public final double getAngle() {
        return ((CompactFlapBlockEntity)this.getTarget()).angle.read();
    }

    @LuaFunction
    public final void setAngle(double angle) {
        ((CompactFlapBlockEntity)this.getTarget()).setAngle(angle);
    }

    @LuaFunction
    public final double getTilt() {
        return ((CompactFlapBlockEntity)this.getTarget()).tilt();
    }

    @LuaFunction
    public final void setTilt(double tilt) {
        ((CompactFlapBlockEntity)this.getTarget()).setTilt(tilt);
    }
}

