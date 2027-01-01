package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.worldgen.continent.TrunkFlightEnvelope;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 雷达地物遮挡：只读<strong>已加载</strong>柱的 heightmap。未加载仅读已见高程及 V9 路基和海角的确定性下界，
 * 禁止 {@code getBaseHeight}/WORLD_SURFACE_WG（专用服会造假山挡住岸基火控，还卡 tick）。
 * <p>
 * 刀刃衍射：山脊刚挡住是弱回波，钻进阴影才从搜索/锁定里拿掉。
 */
public final class RadarTerrainLos {

    public static final String TAG_MASK = "MASK";
    /** 低于此：搜索不再出点（可 coast 残影）。 */
    public static final float DETECT_MIN = 0.16f;
    /** 低于此：火控/机载锁断开。 */
    public static final float LOCK_MIN = 0.34f;

    private static final int CELL = 8;
    private static final int MAX_STEPS = 72;
    private static final int SKIP_NEAR = 22;
    private static final int SKIP_FAR = 8;
    private static final int CACHE_CAP = 49152;
    private static final int CACHE_TTL = 200;
    /** 船坞/远距 VS 坐标，世界生成高度无意义且会打穿 TPS。 */
    private static final double SHIPYARD_ABS = 1_000_000.0;

    private static final ConcurrentHashMap<Long, int[]> HEIGHT = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, float[]> HORIZON = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> HORIZON_MS = new ConcurrentHashMap<>();

    private RadarTerrainLos() {}

    public static boolean detectable(Level level, Vec3 from, Vec3 to) {
        return probe(level, from, to).clarity >= DETECT_MIN;
    }

    public static boolean lockable(Level level, Vec3 from, Vec3 to) {
        return probe(level, from, to).clarity >= LOCK_MIN;
    }

    public static boolean hidden(Level level, Vec3 from, Vec3 to) {
        return !detectable(level, from, to);
    }

    public static float clarity(Level level, Vec3 from, Vec3 to) {
        return probe(level, from, to).clarity;
    }

    public static RadarTerrainProbe probe(@Nullable Level level, @Nullable Vec3 from, @Nullable Vec3 to) {
        if (level == null || from == null || to == null) return new RadarTerrainProbe(1f, 0f);
        if (looksShipyard(from) || looksShipyard(to)) return new RadarTerrainProbe(1f, 0f);
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 12.0) return new RadarTerrainProbe(1f, 0f);

        int sea = RadarSeaMask.seaLevel(level, from);
        int steps = Mth.clamp((int) (horiz / 16.0), 8, MAX_STEPS);
        double t0 = Math.min(0.35, SKIP_NEAR / horiz);
        double t1 = Math.max(t0 + 0.04, 1.0 - SKIP_FAR / horiz);
        float maxExcess = 0f;
        long gt = level.getGameTime();

        for (int i = 0; i <= steps; i++) {
            double t = t0 + (t1 - t0) * (i / (double) steps);
            double x = from.x + dx * t;
            double z = from.z + dz * t;
            double rayY = from.y + (to.y - from.y) * t;
            int ground = columnHeight(level, x, z, sea, gt);
            float excess = (float) (ground + 2.5 - rayY);
            if (excess > maxExcess) maxExcess = excess;
            if (maxExcess > 48f) break;
        }

        if (maxExcess <= 0f) return new RadarTerrainProbe(1f, 0f);
        // 刀刃：刚擦过山脊 ~0.5，深掩体趋近 0
        float clarity = (float) Math.exp(-maxExcess / 11.0);
        return new RadarTerrainProbe(Mth.clamp(clarity, 0f, 0.98f), maxExcess);
    }

    /**
     * 各方位第一次被陆地挡住的水平距离；无挡 -1。
     * 供 PPI 画雷达阴影。客户端无生成器时只画已加载柱。
     */
    public static float[] horizon(@Nullable Level level, @Nullable Vec3 origin, double maxRange, int rays) {
        float[] out = new float[Math.max(8, rays)];
        java.util.Arrays.fill(out, -1f);
        if (level == null || origin == null || maxRange < 32) return out;
        if (looksShipyard(origin)) return out;
        long key = (((long) origin.hashCode()) << 21)
                ^ (Double.doubleToLongBits(maxRange) >>> 3)
                ^ rays
                ^ (level.dimension().location().hashCode() * 73428767L);
        long now = System.currentTimeMillis();
        Long prev = HORIZON_MS.get(key);
        float[] hit = HORIZON.get(key);
        if (hit != null && prev != null && now - prev < 280L && hit.length == out.length) {
            return hit;
        }
        int sea = RadarSeaMask.seaLevel(level, origin);
        long gt = level.getGameTime();
        int n = out.length;
        for (int i = 0; i < n; i++) {
            double ang = i * (Math.PI * 2.0 / n);
            double ux = Math.cos(ang);
            double uz = Math.sin(ang);
            int steps = Mth.clamp((int) (maxRange / 18.0), 10, 56);
            for (int s = 1; s <= steps; s++) {
                double t = s / (double) steps;
                double dist = t * maxRange;
                if (dist < SKIP_NEAR) continue;
                double x = origin.x + ux * dist;
                double z = origin.z + uz * dist;
                double rayY = origin.y;
                int ground = columnHeight(level, x, z, sea, gt);
                if (ground + 2.5 > rayY) {
                    out[i] = (float) dist;
                    break;
                }
            }
        }
        if (HORIZON.size() > 256) {
            HORIZON.clear();
            HORIZON_MS.clear();
        }
        HORIZON.put(key, out);
        HORIZON_MS.put(key, now);
        return out;
    }

    public static void forgetAll() {
        HEIGHT.clear();
        HORIZON.clear();
        HORIZON_MS.clear();
    }

    private static boolean looksShipyard(Vec3 p) {
        return Math.abs(p.x) > SHIPYARD_ABS || Math.abs(p.z) > SHIPYARD_ABS;
    }

    /** Loaded-chunk height for the sensor core. Unloaded stays unknown at the caller. */
    public static int sampleLoadedHeight(Level level, double x, double z, int sea) {
        if (level == null) return Integer.MIN_VALUE;
        if (Math.abs(x) > SHIPYARD_ABS || Math.abs(z) > SHIPYARD_ABS) return Integer.MIN_VALUE;
        int gx = Mth.floor(x);
        int gz = Mth.floor(z);
        var chunk = level.getChunkSource().getChunkNow(gx >> 4, gz >> 4);
        if (chunk == null) return Integer.MIN_VALUE;
        return columnHeight(level, x, z, sea, level.getGameTime());
    }

    /** Flight hints include predicted tower envelopes even when the cached radar cell is at sea level. */
    public static int sampleHintHeight(Level level, double x, double z, int sea) {
        if (level == null || Math.abs(x) > SHIPYARD_ABS || Math.abs(z) > SHIPYARD_ABS) return Integer.MIN_VALUE;
        int seen = sampleLoadedHeight(level, x, z, sea);
        if (seen == Integer.MIN_VALUE) seen = SeenTerrainAtlas.peek(SeenTerrainAtlas.dimKey(level), x, z);
        return TrunkFlightEnvelope.height(TrunkFlightEnvelope.guide(level), Mth.floor(x), Mth.floor(z), seen, sea, true);
    }

    private static int columnHeight(Level level, double x, double z, int sea, long gameTime) {
        if (Math.abs(x) > SHIPYARD_ABS || Math.abs(z) > SHIPYARD_ABS) return sea;
        int gx = Mth.floor(x);
        int gz = Mth.floor(z);
        long key = cellKey(level, gx, gz);
        int[] slot = HEIGHT.get(key);
        if (slot != null && gameTime - (slot[1] & 0xFFFFFFFFL) <= CACHE_TTL) {
            return slot[0];
        }
        int h = sampleColumn(level, gx, gz, sea);
        if (h != Integer.MIN_VALUE) {
            HEIGHT.put(key, new int[]{h, (int) gameTime});
            if (HEIGHT.size() > CACHE_CAP) HEIGHT.clear();
            return h;
        }
        if (level instanceof ServerLevel) {
            int seen = SeenTerrainAtlas.peek(SeenTerrainAtlas.dimKey(level), gx, gz);
            int estimate = TrunkFlightEnvelope.height(TrunkFlightEnvelope.guide(level), gx, gz, seen, sea, false);
            if (estimate != Integer.MIN_VALUE) return estimate;
        }
        return sea;
    }

    private static int sampleColumn(Level level, int gx, int gz, int sea) {
        if (Math.abs(gx) > SHIPYARD_ABS || Math.abs(gz) > SHIPYARD_ABS) return sea;
        int min = level.getMinBuildHeight();
        int max = level.getMaxBuildHeight();
        var chunk = level.getChunkSource().getChunkNow(gx >> 4, gz >> 4);
        if (chunk != null) {
            int lx = gx & 15;
            int lz = gz & 15;
            int built = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz);
            built = Mth.clamp(built, min + 1, max - 1);
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos(gx, built - 1, gz);
            BlockState top = chunk.getBlockState(mp);
            boolean foliage = top.is(BlockTags.LEAVES) || top.is(BlockTags.LOGS)
                    || top.is(BlockTags.WART_BLOCKS);
            int solid = foliage ? sea : built;
            int y = landMaskY(solid, sea);
            if (level instanceof ServerLevel && y > sea + 1) {
                SeenTerrainAtlas.remember(SeenTerrainAtlas.dimKey(level), gx, gz, y, level.getGameTime());
            }
            return y;
        }
        return Integer.MIN_VALUE;
    }

    private static int landMaskY(int ground, int sea) {
        if (ground <= sea + 1) return sea;
        return ground;
    }

    private static long cellKey(Level level, int gx, int gz) {
        int cx = Math.floorDiv(gx, CELL);
        int cz = Math.floorDiv(gz, CELL);
        int dim = level.dimension().location().hashCode();
        return (((long) dim) << 42) ^ (((long) cx & 0x1FFFFFL) << 21) ^ ((long) cz & 0x1FFFFFL);
    }
}
