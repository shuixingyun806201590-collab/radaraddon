package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

/**
 * 与控制学喷气同一套端口：type={@code attacker}，setOutputThrust / tilt。
 */
public final class HeliRotorPeripheral implements IPeripheral {

    private final HeliRotorBlockEntity rotor;

    public HeliRotorPeripheral(HeliRotorBlockEntity rotor) {
        this.rotor = rotor;
    }

    @Override
    public String getType() {
        return "attacker";
    }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        if (this == other) return true;
        if (!(other instanceof HeliRotorPeripheral o)) return false;
        return rotor.getBlockPos().equals(o.rotor.getBlockPos());
    }

    @LuaFunction
    public void setOutputThrust(double thrust) {
        rotor.setCommandedThrust(thrust);
    }

    @LuaFunction
    public void setHorizontalTilt(double angle) {
        rotor.setHorizontalTilt(angle);
    }

    @LuaFunction
    public void setVerticalTilt(double angle) {
        rotor.setVerticalTilt(angle);
    }

    @LuaFunction
    public double getMaxThrust() {
        return rotor.maxThrustNewtons();
    }

    @LuaFunction
    public double getDeliveredThrust() {
        return rotor.getDeliveredThrust();
    }

    @LuaFunction
    public double getKineticFactor() {
        return rotor.kineticFactor();
    }

    @LuaFunction
    public void setOutputThrustVec(double hx, double hy, double hz) {
        rotor.setOutputThrust(hx, hy, hz);
    }
}
