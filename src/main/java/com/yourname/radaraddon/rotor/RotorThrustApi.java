package com.yourname.radaraddon.rotor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 旋翼推力给控制学飞控 / 其它模组用的稳定 API。单位牛顿，方向沿桨轴可带倾角。
 */
public final class RotorThrustApi {

    private RotorThrustApi() {}

    public static boolean setThrust(@Nullable Level level, @Nullable BlockPos pos, double newtons) {
        HeliRotorBlockEntity be = rotor(level, pos);
        if (be == null) return false;
        be.setCommandedThrust(newtons);
        return true;
    }

    public static boolean setHorizontalTilt(@Nullable Level level, @Nullable BlockPos pos, double radians) {
        HeliRotorBlockEntity be = rotor(level, pos);
        if (be == null) return false;
        be.setHorizontalTilt(radians);
        return true;
    }

    public static boolean setVerticalTilt(@Nullable Level level, @Nullable BlockPos pos, double radians) {
        HeliRotorBlockEntity be = rotor(level, pos);
        if (be == null) return false;
        be.setVerticalTilt(radians);
        return true;
    }

    public static boolean setOutputThrust(@Nullable Level level, @Nullable BlockPos pos,
                                          double hx, double hy, double hz) {
        HeliRotorBlockEntity be = rotor(level, pos);
        if (be == null) return false;
        be.setOutputThrust(hx, hy, hz);
        return true;
    }

    public static double getCommandedThrust(@Nullable Level level, @Nullable BlockPos pos) {
        HeliRotorBlockEntity be = rotor(level, pos);
        return be == null ? 0.0 : be.getCommandedThrust();
    }

    public static double getDeliveredThrust(@Nullable Level level, @Nullable BlockPos pos) {
        HeliRotorBlockEntity be = rotor(level, pos);
        return be == null ? 0.0 : be.getDeliveredThrust();
    }

    public static double getMaxThrust(@Nullable Level level, @Nullable BlockPos pos) {
        HeliRotorBlockEntity be = rotor(level, pos);
        return be == null ? 0.0 : be.maxThrustNewtons();
    }

    public static double getKineticFactor(@Nullable Level level, @Nullable BlockPos pos) {
        HeliRotorBlockEntity be = rotor(level, pos);
        return be == null ? 0.0 : be.kineticFactor();
    }

    @Nullable
    private static HeliRotorBlockEntity rotor(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null) return null;
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof HeliRotorBlockEntity rotor ? rotor : null;
    }
}
