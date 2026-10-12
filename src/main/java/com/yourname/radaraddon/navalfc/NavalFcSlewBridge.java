package com.yourname.radaraddon.navalfc;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * 舰载射击计算机 × TAOV 视线火控。无 taov_core 时 no-op。
 */
public final class NavalFcSlewBridge {

    public static final String TAOV_MOD = "taov_core";

    private NavalFcSlewBridge() {}

    public static boolean isPresent() {
        return ModList.get().isLoaded(TAOV_MOD);
    }

    public static boolean tryApplyScheduleAim(Object ctrlBe, Object tickCallback) {
        if (!isPresent()) return false;
        try {
            return NavalFcSlewBridgeInner.tryApplyScheduleAim(ctrlBe, tickCallback);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * {@code tickRotation} 比 {@code scheduleAim} 先跑：弹道导弹必须在拧炮前写好 targetPitch，
     * 否则视线火控仍按玩家俯仰 / horizontalMode=0 覆盖。
     */
    public static boolean tryApplyTickRotation(Object ctrlBe) {
        if (!isPresent()) return false;
        try {
            return NavalFcSlewBridgeInner.tryApplyTickRotation(ctrlBe);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void tickLevel(ServerLevel level) {
        if (!isPresent() || level == null) return;
        try {
            NavalFcSlewBridgeInner.tickLevel(level);
        } catch (Throwable ignored) {
        }
    }

    public static void refreshShip(ServerLevel level, long shipId) {
        refreshShip(level, shipId, true);
    }

    public static void refreshShip(ServerLevel level, long shipId, boolean allowAuto) {
        if (!isPresent() || level == null || shipId == 0L) return;
        try {
            NavalFcSlewBridgeInner.refreshShip(level, shipId, allowAuto);
        } catch (Throwable ignored) {
        }
    }

    public static long shipIdAt(Level level, BlockPos pos) {
        if (!isPresent() || level == null || pos == null) return 0L;
        try {
            return NavalFcSlewBridgeInner.shipIdAt(level, pos);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static void noteConsole(long shipId, BlockPos pos) {
        if (!isPresent()) return;
        try {
            NavalFcSlewBridgeInner.noteConsole(shipId, pos);
        } catch (Throwable ignored) {
        }
    }

    public static void noteSearch(ServerLevel level, BlockPos pos) {
        if (!isPresent() || level == null) return;
        try {
            NavalFcSlewBridgeInner.noteSearch(level, pos);
        } catch (Throwable ignored) {
        }
    }

    public static void noteFcr(ServerLevel level, BlockPos pos) {
        if (!isPresent() || level == null) return;
        try {
            NavalFcSlewBridgeInner.noteFcr(level, pos);
        } catch (Throwable ignored) {
        }
    }

    public static void noteDesignator(ServerLevel level, BlockPos pos) {
        if (!isPresent() || level == null) return;
        try {
            NavalFcSlewBridgeInner.noteDesignator(level, pos);
        } catch (Throwable ignored) {
        }
    }

    public static void noteOrdnance(ServerLevel level, BlockPos pos) {
        if (!isPresent() || level == null) return;
        try {
            NavalFcSlewBridgeInner.noteOrdnance(level, pos);
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    public static BlockPos consolePos(long shipId) {
        try {
            return NavalFcSlewBridgeInner.consolePos(shipId);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean aimOnOwnShip(ServerLevel sl, long shipId, Vec3 point) {
        if (sl == null || shipId == 0L || point == null) return false;
        try {
            return NavalFcSlewBridgeInner.aimOnOwnShip(sl, shipId, point);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 该船仍有已加载射击计算机。挖掉后 FCR 不再因存档任务藏弹。 */
    public static boolean hasLiveConsole(ServerLevel sl, long shipId) {
        if (!isPresent() || sl == null || shipId == 0L) {
            return false;
        }
        try {
            return NavalFcSlewBridgeInner.hasLiveConsole(sl, shipId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 该船射击计算机是否接管拧炮。无板/无计算机视为 true（防空仍可跟锁）。 */
    public static boolean cicSlewEnabled(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0L) return true;
        try {
            NavalFcBoard b = NavalFcSavedData.get(sl).boards.get(shipId);
            return b == null || b.cicSlew;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static long shipIdForConsole(BlockPos pos) {
        try {
            return NavalFcSlewBridgeInner.shipIdForConsole(pos);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    public static java.util.Set<Long> knownConsoleShips() {
        try {
            return NavalFcSlewBridgeInner.knownConsoleShips();
        } catch (Throwable ignored) {
            return java.util.Set.of();
        }
    }

    public static void clearDimension() {
        try {
            NavalFcSlewBridgeInner.clearDimension();
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    public static java.util.List<HandoffDest> handoffDests(ServerLevel level, BlockPos searchPos) {
        if (!isPresent() || level == null || searchPos == null) return java.util.List.of();
        try {
            return NavalFcSlewBridgeInner.handoffDests(level, searchPos);
        } catch (Throwable t) {
            return java.util.List.of();
        }
    }

    public record HandoffDest(byte kind, BlockPos pos, String label) {
        public static final byte FCR = 0;
        public static final byte COMP = 1;
    }
}
