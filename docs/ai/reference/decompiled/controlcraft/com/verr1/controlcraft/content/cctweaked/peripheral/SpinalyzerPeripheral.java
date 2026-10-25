/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.utils.CCUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

public class SpinalyzerPeripheral
extends AbstractAttachedPeripheral<SpinalyzerBlockEntity> {
    public SpinalyzerPeripheral(SpinalyzerBlockEntity be) {
        super(be);
    }

    @Override
    public String getType() {
        return "spinalyzer";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof SpinalyzerPeripheral)) {
            return false;
        }
        SpinalyzerPeripheral p = (SpinalyzerPeripheral)iPeripheral;
        return ((SpinalyzerBlockEntity)this.getTarget()).m_58899_() == ((SpinalyzerBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final Map<String, Double> getQuaternion() {
        Quaterniondc q = ((SpinalyzerBlockEntity)this.getTarget()).getQuaternion();
        return CCUtils.dumpVec4(q);
    }

    @LuaFunction
    public void applyInvariantForce(double x, double y, double z) {
        ((SpinalyzerBlockEntity)this.getTarget()).applyInvariantForce(x, y, z);
    }

    @LuaFunction
    public void applyInvariantTorque(double x, double y, double z) {
        ((SpinalyzerBlockEntity)this.getTarget()).applyInvariantTorque(x, y, z);
    }

    @LuaFunction
    public void applyRotDependentForce(double x, double y, double z) {
        ((SpinalyzerBlockEntity)this.getTarget()).applyRotDependentForce(x, y, z);
    }

    @LuaFunction
    public void applyRotDependentTorque(double x, double y, double z) {
        ((SpinalyzerBlockEntity)this.getTarget()).applyRotDependentTorque(x, y, z);
    }

    @LuaFunction
    public final Map<String, Double> getQuaternionJ() {
        Quaterniond q = ((SpinalyzerBlockEntity)this.getTarget()).getQuaternion().conjugate(new Quaterniond());
        return CCUtils.dumpVec4((Quaterniondc)q);
    }

    @LuaFunction
    public final List<List<Double>> getRotationMatrix() {
        Matrix3dc m = ((SpinalyzerBlockEntity)this.getTarget()).getTw2s();
        return CCUtils.dumpMat3(m);
    }

    @LuaFunction
    public final List<List<Double>> getRotationMatrixT() {
        Matrix3dc m = ((SpinalyzerBlockEntity)this.getTarget()).getTs2w();
        return CCUtils.dumpMat3(m);
    }

    @LuaFunction
    public final Map<String, Double> getVelocity() {
        return CCUtils.dumpVec3(((SpinalyzerBlockEntity)this.getTarget()).getVelocity());
    }

    @LuaFunction
    public final Map<String, Double> getAngularVelocity() {
        return CCUtils.dumpVec3(((SpinalyzerBlockEntity)this.getTarget()).getAngularVelocity());
    }

    @LuaFunction
    public final Map<String, Double> getPosition() {
        return CCUtils.dumpVec3(((SpinalyzerBlockEntity)this.getTarget()).getPosition());
    }

    @LuaFunction
    public final Map<String, Double> getSpinalyzerPosition() {
        return CCUtils.dumpVec3(((SpinalyzerBlockEntity)this.getTarget()).getSpinalyzerPosition());
    }

    @LuaFunction
    public final Map<String, Double> getSpinalyzerVelocity() {
        return CCUtils.dumpVec3(((SpinalyzerBlockEntity)this.getTarget()).getSpinalyzerVelocity());
    }

    @LuaFunction
    public final Map<String, Object> getPhysics() {
        return ((SpinalyzerBlockEntity)this.getTarget()).readSelf().toLua();
    }

    public void queueEvent(ShipPhysics sp) {
        this.getComputers().forEach(c -> c.queueEvent("phys_tick", new Object[]{sp.toLua()}));
    }
}

