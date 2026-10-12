package com.yourname.radaraddon.ship;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * 驾驶台滑条 / 航向保持 → 同舰车钟档位、舵机角度吸附，保持实体控件与总线一致。
 */
public final class BridgeBusMirror {

    private BridgeBusMirror() {}

    public static long shipIdAt(Level level, BlockPos pos) {
        if (level == null || pos == null) return 0L;
        Object ship = VsPhysics.shipAt(level, pos);
        return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
    }

    /** 总线 thrust → 最近车钟档。 */
    public static EngineOrder orderForThrust(double thrust) {
        return EngineOrder.nearestThrust(thrust);
    }

    /**
     * 总线 pivot（与 TAOV 同号）→ 舵机 angleStep。
     * 舵机写入时用 {@code -pivot()}，故镜像时取反。
     */
    public static int stepForPivot(double busPivot, int maxStep) {
        int step = (int) Math.round(-Mth.clamp(busPivot, -1.0, 1.0) * maxStep);
        return Mth.clamp(step, -maxStep, maxStep);
    }

    public static float[] peekCmd(long shipId) {
        return AirshipForceBus.peekCommands(shipId);
    }

    public static boolean serverReady(Level level) {
        return level instanceof ServerLevel && !level.isClientSide;
    }
}
