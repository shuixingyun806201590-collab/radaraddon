/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix3dc
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.motor.AbstractDynamicMotor;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;

public class DynamicMotorPeripheral
extends AbstractAttachedPeripheral<AbstractDynamicMotor> {
    public DynamicMotorPeripheral(AbstractDynamicMotor servoMotorBlockEntity) {
        super(servoMotorBlockEntity);
    }

    @Override
    public String getType() {
        return "servo";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof DynamicMotorPeripheral)) {
            return false;
        }
        DynamicMotorPeripheral p = (DynamicMotorPeripheral)iPeripheral;
        return ((AbstractDynamicMotor)this.getTarget()).m_58899_() == ((AbstractDynamicMotor)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public void setPID(double p, double i, double d) {
        ((AbstractDynamicMotor)this.getTarget()).getController().setPID(p, i, d);
    }

    @LuaFunction
    public void setTargetValue(double angle) {
        ((AbstractDynamicMotor)this.getTarget()).getController().setTarget(angle);
    }

    @LuaFunction
    public final double getTargetValue() {
        return ((AbstractDynamicMotor)this.getTarget()).getController().getTarget();
    }

    @LuaFunction
    public final Map<String, Map<String, Object>> getPhysics() {
        Map<String, Object> own = ((AbstractDynamicMotor)this.getTarget()).readSelf().toLua();
        Map<String, Object> asm = ((AbstractDynamicMotor)this.getTarget()).readComp().toLua();
        return Map.of("servomotor", own, "companion", asm);
    }

    @LuaFunction
    public final double getAngle() {
        return ((AbstractDynamicMotor)this.getTarget()).getServoAngle();
    }

    @LuaFunction
    public final double getAngularVelocity() {
        return ((AbstractDynamicMotor)this.getTarget()).getServoAngularVelocity();
    }

    @LuaFunction
    public final double getCurrentValue() {
        return ((AbstractDynamicMotor)this.getTarget()).getController().getValue();
    }

    @LuaFunction
    public final List<List<Double>> getRelative() {
        Matrix3dc own = ((AbstractDynamicMotor)this.getTarget()).readSelf().rotationMatrix();
        Matrix3dc asm = ((AbstractDynamicMotor)this.getTarget()).readComp().rotationMatrix();
        return CCUtils.dumpMat3((Matrix3dc)VSMathUtils.get_yc2xc(own, asm));
    }

    @LuaFunction
    public final void setOutputTorque(double scale) {
        ((AbstractDynamicMotor)this.getTarget()).setOutputTorque(scale);
    }

    @LuaFunction
    public final void setIsAdjustingAngle(boolean isAdjustingAngle) {
        ((AbstractDynamicMotor)this.getTarget()).setMode(isAdjustingAngle);
    }

    @LuaFunction(mainThread=true)
    public final void lock() {
        ((AbstractDynamicMotor)this.getTarget()).tryLock();
    }

    @LuaFunction(mainThread=true)
    public final void unlock() {
        ((AbstractDynamicMotor)this.getTarget()).tryUnlock();
    }

    @LuaFunction
    public final boolean isLocked() {
        return ((AbstractDynamicMotor)this.getTarget()).isLocked();
    }
}

