/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class PropellerControllerPeripheral
extends AbstractAttachedPeripheral<PropellerControllerBlockEntity> {
    public PropellerControllerPeripheral(PropellerControllerBlockEntity controllerBlockEntity) {
        super(controllerBlockEntity);
    }

    @Override
    public String getType() {
        return "PropellerController";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof PropellerControllerPeripheral)) {
            return false;
        }
        PropellerControllerPeripheral p = (PropellerControllerPeripheral)iPeripheral;
        return ((PropellerControllerBlockEntity)this.getTarget()).m_58899_() == ((PropellerControllerBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final void setTargetSpeed(double speed) {
        ((PropellerControllerBlockEntity)this.getTarget()).setTargetSpeed(speed);
    }

    @LuaFunction
    public final double getTargetSpeed() {
        return ((PropellerControllerBlockEntity)this.getTarget()).getTargetSpeed();
    }
}

