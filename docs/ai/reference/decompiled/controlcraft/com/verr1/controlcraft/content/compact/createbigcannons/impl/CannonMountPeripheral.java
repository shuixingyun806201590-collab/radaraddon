/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 *  rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity
 */
package com.verr1.controlcraft.content.compact.createbigcannons.impl;

import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.mixinducks.ICannonDuck;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;

public class CannonMountPeripheral
extends AbstractAttachedPeripheral<CannonMountBlockEntity> {
    private final ICannonDuck duck;

    public CannonMountPeripheral(CannonMountBlockEntity target) {
        super(target);
        this.duck = Optional.of(target).filter(ICannonDuck.class::isInstance).map(ICannonDuck.class::cast).orElse(null);
    }

    @Override
    public String getType() {
        return "controlcraft$cannon_mount";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof CannonMountPeripheral)) {
            return false;
        }
        CannonMountPeripheral p = (CannonMountPeripheral)iPeripheral;
        return ((CannonMountBlockEntity)this.getTarget()).m_58899_().equals((Object)((CannonMountBlockEntity)p.getTarget()).m_58899_());
    }

    @LuaFunction
    public final void setPitch(double pitch) {
        Optional.ofNullable(this.duck).ifPresent(d -> d.controlCraft$setPitch((float)pitch));
    }

    @LuaFunction
    public final void setYaw(double yaw) {
        Optional.ofNullable(this.duck).ifPresent(d -> d.controlCraft$setYaw((float)yaw));
    }

    @LuaFunction
    public final double getPitch() {
        return Optional.ofNullable(this.duck).map(ICannonDuck::controlCraft$getPitch).orElse(Float.valueOf(0.0f)).floatValue();
    }

    @LuaFunction
    public final double getYaw() {
        return Optional.ofNullable(this.duck).map(ICannonDuck::controlCraft$getYaw).orElse(Float.valueOf(0.0f)).floatValue();
    }

    @LuaFunction(mainThread=true)
    public final void assemble() {
        Optional.ofNullable(this.duck).ifPresent(ICannonDuck::controlCraft$assemble);
    }

    @LuaFunction(mainThread=true)
    public final void disassemble() {
        Optional.ofNullable(this.duck).ifPresent(ICannonDuck::controlCraft$disassemble);
    }
}

