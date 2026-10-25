/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class JetPeripheral
extends AbstractAttachedPeripheral<JetBlockEntity> {
    public JetPeripheral(JetBlockEntity jet) {
        super(jet);
    }

    @Override
    public String getType() {
        return "attacker";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof JetPeripheral)) {
            return false;
        }
        JetPeripheral p = (JetPeripheral)iPeripheral;
        return ((JetBlockEntity)this.getTarget()).m_58899_() == ((JetBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final void setOutputThrust(double thrust) {
        ((JetBlockEntity)this.getTarget()).thrust.write(thrust);
    }

    @LuaFunction
    public final void setHorizontalTilt(double angle) {
        ((JetBlockEntity)this.getTarget()).horizontalAngle.write(angle);
    }

    @LuaFunction
    public final void setVerticalTilt(double angle) {
        ((JetBlockEntity)this.getTarget()).verticalAngle.write(angle);
    }
}

