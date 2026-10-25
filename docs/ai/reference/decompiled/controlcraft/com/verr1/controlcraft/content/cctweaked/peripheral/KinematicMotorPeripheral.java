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
import com.verr1.controlcraft.content.blocks.motor.AbstractKinematicMotor;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.cctweaked.peripheral.DynamicMotorPeripheral;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;

public class KinematicMotorPeripheral
extends AbstractAttachedPeripheral<AbstractKinematicMotor> {
    public KinematicMotorPeripheral(AbstractKinematicMotor servoMotorBlockEntity) {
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
        return ((AbstractKinematicMotor)this.getTarget()).m_58899_() == ((AbstractDynamicMotor)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public void setTargetAngle(double angle) {
        ((AbstractKinematicMotor)this.getTarget()).getController().setTarget(angle);
    }

    @LuaFunction
    public final double getTargetAngle() {
        return ((AbstractKinematicMotor)this.getTarget()).getController().getTarget();
    }

    @LuaFunction
    public final double getControlTarget() {
        return ((AbstractKinematicMotor)this.getTarget()).getController().getControlTarget();
    }

    @LuaFunction
    public final void setControlTarget(double target) {
        ((AbstractKinematicMotor)this.getTarget()).getController().setControlTarget(target);
    }

    @LuaFunction
    public final Map<String, Map<String, Object>> getPhysics() {
        Map<String, Object> own = ((AbstractKinematicMotor)this.getTarget()).readSelf().toLua();
        Map<String, Object> asm = ((AbstractKinematicMotor)this.getTarget()).readComp().toLua();
        return Map.of("servomotor", own, "companion", asm);
    }

    @LuaFunction
    public final double getAngle() {
        return ((AbstractKinematicMotor)this.getTarget()).getServoAngle();
    }

    @LuaFunction
    public final List<List<Double>> getRelative() {
        Matrix3dc own = ((AbstractKinematicMotor)this.getTarget()).readSelf().rotationMatrix();
        Matrix3dc asm = ((AbstractKinematicMotor)this.getTarget()).readComp().rotationMatrix();
        return CCUtils.dumpMat3((Matrix3dc)VSMathUtils.get_yc2xc(own, asm));
    }

    @LuaFunction
    public final void setIsForcingAngle(boolean isAdjustingAngle) {
        ((AbstractKinematicMotor)this.getTarget()).setMode(isAdjustingAngle);
    }
}

