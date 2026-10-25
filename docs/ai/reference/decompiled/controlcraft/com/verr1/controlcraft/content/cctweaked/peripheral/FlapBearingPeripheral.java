/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.flap.FlapBearingBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class FlapBearingPeripheral
extends AbstractAttachedPeripheral<FlapBearingBlockEntity> {
    public FlapBearingPeripheral(FlapBearingBlockEntity flapBearingBlockEntity) {
        super(flapBearingBlockEntity);
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof FlapBearingPeripheral)) {
            return false;
        }
        FlapBearingPeripheral p = (FlapBearingPeripheral)iPeripheral;
        return ((FlapBearingBlockEntity)this.getTarget()).m_58899_() == ((FlapBearingBlockEntity)p.getTarget()).m_58899_();
    }

    @Override
    public String getType() {
        return "WingController";
    }

    @LuaFunction
    public final double getAngle() {
        return ((FlapBearingBlockEntity)this.getTarget()).getAngle();
    }

    @LuaFunction
    public final void assembleNextTick() {
        ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> ((FlapBearingBlockEntity)this.getTarget()).assemble(), 1);
    }

    @LuaFunction
    public final void disassembleNextTick() {
        ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> ((FlapBearingBlockEntity)this.getTarget()).disassemble(), 1);
    }

    @LuaFunction
    public final void setAngle(double angle) {
        ((FlapBearingBlockEntity)this.getTarget()).setAngle((float)angle);
    }
}

