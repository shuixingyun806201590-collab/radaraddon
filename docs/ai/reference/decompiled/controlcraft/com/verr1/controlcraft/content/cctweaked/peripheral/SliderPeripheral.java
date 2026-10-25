/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

public class SliderPeripheral
extends AbstractAttachedPeripheral<DynamicSliderBlockEntity> {
    public SliderPeripheral(DynamicSliderBlockEntity slider) {
        super(slider);
    }

    @Override
    public String getType() {
        return "slider";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof SliderPeripheral)) {
            return false;
        }
        SliderPeripheral p = (SliderPeripheral)iPeripheral;
        return ((DynamicSliderBlockEntity)this.getTarget()).m_58899_() == ((DynamicSliderBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final void setOutputForce(double scale) {
        ((DynamicSliderBlockEntity)this.getTarget()).setOutputForce(scale);
    }

    @LuaFunction
    public final void setPID(double p, double i, double d) {
        ((DynamicSliderBlockEntity)this.getTarget()).getController().setPID(p, i, d);
    }

    @LuaFunction
    public final double getDistance() {
        return ((DynamicSliderBlockEntity)this.getTarget()).getSlideDistance();
    }

    @LuaFunction
    public final double getCurrentValue() {
        return ((DynamicSliderBlockEntity)this.getTarget()).getController().getValue();
    }

    @LuaFunction
    public final double getTargetValue() {
        return ((DynamicSliderBlockEntity)this.getTarget()).getController().getTarget();
    }

    @LuaFunction
    public final void setTargetValue(double target) {
        ((DynamicSliderBlockEntity)this.getTarget()).getController().setTarget(target);
    }

    @LuaFunction
    public final Map<String, Map<String, Object>> getPhysics() {
        Map<String, Object> own = ((DynamicSliderBlockEntity)this.getTarget()).readSelf().toLua();
        Map<String, Object> asm = ((DynamicSliderBlockEntity)this.getTarget()).readComp().toLua();
        return Map.of("slider", own, "companion", asm);
    }

    @LuaFunction
    public final void lock() {
        ((DynamicSliderBlockEntity)this.getTarget()).tryLock();
    }

    @LuaFunction
    public final void unlock() {
        ((DynamicSliderBlockEntity)this.getTarget()).tryUnlock();
    }

    @LuaFunction
    public final boolean isLocked() {
        return ((DynamicSliderBlockEntity)this.getTarget()).isLocked();
    }
}

