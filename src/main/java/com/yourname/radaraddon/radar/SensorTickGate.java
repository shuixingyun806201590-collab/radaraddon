package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 传感器 tick 门：不强制加载区块；附近没玩家且没墙屏观众则跳过重活。
 */
public final class SensorTickGate {

    private SensorTickGate() {}

    public static boolean chunkLoaded(Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null) return false;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (level.getChunkSource() instanceof ServerChunkCache cache) {
            return cache.getChunkNow(cx, cz) != null;
        }
        return level.hasChunk(cx, cz);
    }

    /** 已加载才读方块；未加载返回 null，绝不 getBlockState 堵主线程。 */
    @Nullable
    public static BlockState stateIfLoaded(Level level, @Nullable BlockPos pos) {
        if (!chunkLoaded(level, pos)) return null;
        return level.getBlockState(pos);
    }

    public static boolean anyPlayerNear(ServerLevel sl, BlockPos pos, double range) {
        if (sl == null || pos == null) return false;
        double r2 = range * range;
        double lx = pos.getX() + 0.5;
        double ly = pos.getY() + 0.5;
        double lz = pos.getZ() + 0.5;
        // 岸基：玩家世界坐标对块坐标即正确距离，不必对每个玩家反射查船。
        for (ServerPlayer p : sl.players()) {
            if (p == null || p.level() != sl) continue;
            if (p.distanceToSqr(lx, ly, lz) <= r2) return true;
        }
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
        if (ship == null) return false;
        Iterable<ServerPlayer> people = sl.players();
        if (sl.getServer() != null) people = sl.getServer().getPlayerList().getPlayers();
        for (ServerPlayer p : people) {
            if (p == null) continue;
            Level where = p.level() != null ? p.level() : sl;
            if (ShipBlockAccess.isPlayerNearKnownShip(p, where, pos, range, ship)) return true;
        }
        return false;
    }

    /**
     * 重扫描 / 推图：区块已在内存，且（附近有玩家或墙屏有观众）。
     * 同船玩家由 {@link ShipBlockAccess#isPlayerNear} 放行。
     */
    public static boolean shouldRun(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel sl) || pos == null) return false;
        if (!chunkLoaded(sl, pos)) return false;
        if (com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.watching(pos)) return true;
        if (SensorFeedWatchRegistry.hasWatchers(sl, pos)) return true;
        if (SensorIdlePower.isGuiOrWatch(sl, pos)) return true;
        if (SensorIdlePower.airborneHudOrUse(sl, pos)) return true;
        if (SensorIdlePower.fcrHudOrUse(sl, pos)) return true;
        if (leasedByAi(sl, pos)) return true;
        return anyPlayerNear(sl, pos, NetworkGuards.SENSOR_WATCH_RANGE);
    }

    private static boolean leasedByAi(ServerLevel sl, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
        if (ship == null) return false;
        return SensorAiLease.active(VS2ReflectionHelper.getShipId(ship), sl.getGameTime());
    }

    /** 指示器 RTS 可能离方块很远，维度内有人开 RTS 也跑。 */
    public static boolean shouldRunDesignator(Level level, BlockPos pos) {
        if (shouldRun(level, pos)) return true;
        if (!(level instanceof ServerLevel sl)) return false;
        if (!chunkLoaded(sl, pos)) return false;
        for (ServerPlayer p : sl.players()) {
            if (NetworkGuards.inDesignatorRts(p)) return true;
        }
        return false;
    }
}
