package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.block.entity.CounterBatteryRadarBlockEntity;
import com.yourname.radaraddon.block.entity.NavalFireComputerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 计划板操作包的控制台校验：包里的 {@code console} 必须是已加载的火控计算机方块实体；
 * 反炮兵雷达界面只允许「TO COMP」推送目标（SET_CUE_SHIP / SET_CUE_POINT）。
 * 随便报一个别的船上的方块坐标不能再改那条船的计划板。顶层类，禁止内部类型。
 */
public final class NavalFcConsoleGuard {

    private NavalFcConsoleGuard() {}

    public static boolean allows(@Nullable BlockEntity console, byte op) {
        return allowsKind(console instanceof NavalFireComputerBlockEntity,
                console instanceof CounterBatteryRadarBlockEntity, op);
    }

    static boolean allowsKind(boolean fireComputer, boolean counterBatteryRadar, byte op) {
        if (fireComputer) return true;
        return counterBatteryRadar && (op == NavalFcBoard.SET_CUE_SHIP || op == NavalFcBoard.SET_CUE_POINT);
    }
}
