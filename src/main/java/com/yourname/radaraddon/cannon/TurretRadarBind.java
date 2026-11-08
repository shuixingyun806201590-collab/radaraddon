package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.firecontrol.FireControlTarget;
import com.yourname.radaraddon.firecontrol.FireControlTrack;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮座 / 挂架绑定跟踪雷达。红石开火与 CC 拧炮用该雷达火控锁，不扫「最近锁」。
 * 必须顶层类。
 */
public final class TurretRadarBind {

    private static final Map<String, Long> RADAR_AT = new ConcurrentHashMap<>();

    private TurretRadarBind() {}

    public static void bind(Level level, BlockPos turret, BlockPos radar) {
        if (level == null || turret == null || radar == null) return;
        RADAR_AT.put(key(level, turret), radar.asLong());
    }

    public static void unbind(Level level, BlockPos turret) {
        if (level == null || turret == null) return;
        RADAR_AT.remove(key(level, turret));
    }

    @Nullable
    public static BlockPos get(Level level, BlockPos turret) {
        if (level == null || turret == null) return null;
        Long packed = RADAR_AT.get(key(level, turret));
        return packed == null ? null : BlockPos.of(packed);
    }

    public static boolean bindNearestTracking(ServerLevel level, BlockPos turret) {
        if (level == null || turret == null) return false;
        long own = shipId(level, turret);
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        Map<BlockPos, Long> map = RadarRegistry.getTrackingRadars(level);
        for (BlockPos rp : map.keySet()) {
            if (own != 0L && shipId(level, rp) != own) continue;
            double d = rp.distSqr(turret);
            if (d < bestD) {
                bestD = d;
                best = rp.immutable();
            }
        }
        if (best == null) {
            best = scanLoadedTracking(level, turret, own);
        }
        if (best == null) return false;
        bind(level, turret, best);
        return true;
    }

    public static Optional<FireControlTrack> trackFor(ServerLevel level, BlockPos origin) {
        if (level == null || origin == null) return Optional.empty();
        BlockPos radar = get(level, origin);
        if (radar != null) {
            return FireControlTarget.fromRadar(level, radar);
        }
        return FireControlTarget.fromNearbyLock(level, origin);
    }

    public static long lockedShip(ServerLevel level, BlockPos origin) {
        return trackFor(level, origin).map(FireControlTrack::id).orElse(0L);
    }

    private static String key(Level level, BlockPos pos) {
        return level.dimension().location() + "|" + pos.asLong();
    }

    private static long shipId(Level level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
    }

    @Nullable
    private static BlockPos scanLoadedTracking(ServerLevel sl, BlockPos turret, long own) {
        int r = 4;
        int cx0 = (turret.getX() - r * 16) >> 4;
        int cz0 = (turret.getZ() - r * 16) >> 4;
        int cx1 = (turret.getX() + r * 16) >> 4;
        int cz1 = (turret.getZ() + r * 16) >> 4;
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                net.minecraft.world.level.chunk.LevelChunk loadedChunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(sl, cx, cz);
                if (loadedChunk == null) continue;
                for (BlockEntity be : loadedChunk.getBlockEntities().values()) {
                    if (!(TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity)) continue;
                    BlockPos rp = be.getBlockPos();
                    if (own != 0L && shipId(sl, rp) != own) continue;
                    double d = rp.distSqr(turret);
                    if (d < bestD) {
                        bestD = d;
                        best = rp.immutable();
                    }
                }
            }
        }
        return best;
    }

    public static boolean radarOnSameShip(ServerLevel sl, BlockPos turret, BlockPos radar) {
        if (sl == null || turret == null || radar == null) return false;
        BlockEntity be = ExistingBlockEntities.get(sl, radar);
        if (!(TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity)) return false;
        long a = shipId(sl, turret);
        long b = shipId(sl, radar);
        return a == 0L || b == 0L || a == b;
    }
}
