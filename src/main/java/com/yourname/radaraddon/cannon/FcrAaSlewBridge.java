package com.yourname.radaraddon.cannon;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * 火控雷达 × TAOV 视线火控：锁定目标后接管挂有防空导弹座或弹道导弹座的炮组，写 targetYaw/Pitch。
 * 炮座含 CBC {@code cannon_mount} 与一级 {@code ordinance_tel}（嵌套防空/弹道跟转台拧）。
 * 无 taov_core 时全部 no-op。
 */
public final class FcrAaSlewBridge {

    public static final String TAOV_MOD = "taov_core";

    private FcrAaSlewBridge() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(TAOV_MOD);
    }

    /**
     * 由 {@code scheduleAim} mixin 调用：炮组挂了防空/弹道座且同船火控有锁时改写瞄准角。
     * 光学炮镜 / 炮队镜认领仍优先。火控有锁时强制接管，不把准星留给 host。
     * @return true 已接管（应 cancel 默认视线瞄准）
     */
    public static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!isPresent()) return false;
        try {
            return FcrAaSlewBridgeInner.tryApplyScheduleAim(ctrlBe, tickCallback);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 炮座是否组装了防空导弹发射器（供扫描/调试）。 */
    public static boolean isAaMount(Level level, BlockPos mountPos) {
        if (!isPresent() || level == null || mountPos == null) return false;
        return FcrAaSlewBridgeInner.isAaMount(level, mountPos);
    }

    /** 对组装好的防空炮座发开火脉冲（TAOV 红石）。 */
    public static boolean tryFireMount(ServerLevel level, BlockPos mountPos) {
        if (!isPresent() || level == null || mountPos == null) return false;
        return FcrAaSlewBridgeInner.tryFireMount(level, mountPos);
    }
}
