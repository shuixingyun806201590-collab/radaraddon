/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class KineticResistorPeripheral
extends AbstractAttachedPeripheral<KineticResistorBlockEntity> {
    public KineticResistorPeripheral(KineticResistorBlockEntity target) {
        super(target);
    }

    @Override
    public String getType() {
        return "resistor";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof KineticResistorPeripheral)) {
            return false;
        }
        KineticResistorPeripheral p = (KineticResistorPeripheral)iPeripheral;
        return ((KineticResistorBlockEntity)this.getTarget()).m_58899_() == ((KineticResistorBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final double getRatio() {
        return ((KineticResistorBlockEntity)this.getTarget()).ratio();
    }

    @LuaFunction(mainThread=true)
    public final void setRatio(double ratio) {
        ((KineticResistorBlockEntity)this.getTarget()).setRatio(ratio);
    }
}

