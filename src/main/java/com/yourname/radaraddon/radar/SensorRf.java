package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.sensor.RadarKernel;
import com.yourname.radaraddon.sensor.RadarQuery;
import com.yourname.radaraddon.sensor.SensorCore;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Search detect / fire-control lock share the same kernel knife-edge LOS.
 */
public final class SensorRf {
    private SensorRf() {}

    public static double lambdaOf(@Nullable RadarBand band) {
        if (band == RadarBand.L) return 0.30;
        if (band == RadarBand.S) return 0.10;
        if (band == RadarBand.C) return 0.05;
        if (band == RadarBand.KU) return 0.02;
        return 0.03;
    }

    /** λ(m) = c / f，f 为 GHz。 */
    public static double lambdaGhz(float ghz) {
        float f = ghz < 0.30f ? 0.30f : ghz;
        return 0.299792458 / f;
    }

    public static float clarity(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to) {
        return clarity(sl, from, to, 0.10);
    }

    public static float clarity(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to, double lambda) {
        if (from == null || to == null) return 0f;
        if (Math.abs(from.x) > 1_000_000.0 || Math.abs(from.z) > 1_000_000.0) return 1f;
        if (Math.abs(to.x) > 1_000_000.0 || Math.abs(to.z) > 1_000_000.0) return 1f;
        if (!SensorCore.enabled() || sl == null) {
            return RadarTerrainLos.clarity(sl, from, to);
        }
        try {
            long dim = SensorPlatform.dimKey(sl);
            var snap = SensorCore.snapshot(dim);
            // 只用 ingestShips / 雷达扫描已经发布的快照。锁定路径禁止 ingest：
            // Spark C2qzEqSOi2 里机载 updateTracking 每个目标都会 freeze 全表。
            if (snap.gameTime == 0L) {
                return RadarTerrainLos.clarity(sl, from, to);
            }
            RadarQuery q = new RadarQuery();
            q.dimKey = dim;
            q.ox = from.x;
            q.oy = from.y;
            q.oz = from.z;
            q.seaLevel = com.yourname.radaraddon.RadarSeaMask.seaLevel(sl, from);
            q.worldTick = sl.getGameTime();
            q.lambda = lambda > 1e-4 ? lambda : 0.10;
            return RadarKernel.ridgeClarity(snap, q, to.x, to.y, to.z);
        } catch (Throwable t) {
            return RadarTerrainLos.clarity(sl, from, to);
        }
    }

    public static boolean detect(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to) {
        return detect(sl, from, to, 0.10);
    }

    public static boolean detect(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to, double lambda) {
        return clarity(sl, from, to, lambda) >= RadarKernel.DETECT_MIN;
    }

    public static boolean lock(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to) {
        return lock(sl, from, to, 0.10);
    }

    public static boolean lock(@Nullable ServerLevel sl, @Nullable Vec3 from, @Nullable Vec3 to, double lambda) {
        return clarity(sl, from, to, lambda) >= RadarKernel.LOCK_MIN;
    }
}
