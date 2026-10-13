package com.yourname.radaraddon;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 雷达 / 声纳共用的海平面规则。
 * <p>
 * 原版超平坦 {@code getSeaLevel()} 仍是 63，地表却在约 -61。
 * 不能拿声明海平面当绝对高度门；干燥低地按地形顶，有水按实际水面。
 */
public final class RadarSeaMask {

    /** 目标低于有效海平面超过此深度：雷达看不见 / 锁不住 */
    public static final int MAX_DEPTH_BELOW_SEA = 8;
    /** 搜索雷达自身低于有效海平面超过此深度：不可用 */
    public static final int SEARCH_RADAR_MAX_DEPTH = 5;
    /** 声纳可探的近海面余量（海平面以上）；配合船体 minY 判定 */
    public static final int SONAR_SURFACE_SLACK = 24;
    /** 异常维度兜底海平面 */
    public static final int FALLBACK_SEA_LEVEL = -64;
    /** 地表低于声明海平面超过此值，且柱内无水 → 按干燥低地（超平坦） */
    private static final int DRY_BELOW_SEA = 16;

    private static final Map<ResourceKey<Level>, Integer> DIM_SEA = new ConcurrentHashMap<>();

    private RadarSeaMask() {}

    public static int seaLevel(Level level) {
        if (level == null) return FALLBACK_SEA_LEVEL;
        Integer cached = DIM_SEA.get(level.dimension());
        if (cached != null) return cached;
        BlockPos spawn = level.getSharedSpawnPos();
        if (spawn != null && level.hasChunk(spawn.getX() >> 4, spawn.getZ() >> 4)) {
            int v = computeAt(level, spawn.getX(), spawn.getZ());
            DIM_SEA.put(level.dimension(), v);
            return v;
        }
        return declaredSea(level);
    }

    /** 用附近柱采样并刷新该维度缓存（雷达/指示器扫描时调用）。 */
    public static int seaLevelAt(Level level, double x, double z) {
        if (level == null) return FALLBACK_SEA_LEVEL;
        int gx = Mth.floor(x);
        int gz = Mth.floor(z);
        int v = computeAt(level, gx, gz);
        if (level.hasChunk(gx >> 4, gz >> 4)) {
            DIM_SEA.put(level.dimension(), v);
        }
        return v;
    }

    public static int seaLevel(Level level, Vec3 near) {
        if (near != null && Double.isFinite(near.x) && Double.isFinite(near.z)) {
            return seaLevelAt(level, near.x, near.z);
        }
        return seaLevel(level);
    }

    public static double minRadarVisibleY(Level level) {
        return seaLevel(level) - MAX_DEPTH_BELOW_SEA;
    }

    /** @deprecated 使用 {@link #minRadarVisibleY(Level)} */
    @Deprecated
    public static double minVisibleY(Level level) {
        return minRadarVisibleY(level);
    }

    public static boolean isVisible(Level level, double worldY) {
        return worldY >= minRadarVisibleY(level);
    }

    public static boolean isVisible(Level level, Vec3 pos) {
        if (pos == null) return false;
        int sea = seaLevel(level, pos);
        return pos.y >= sea - MAX_DEPTH_BELOW_SEA;
    }

    /** 搜索雷达是否因潜太深而失效 */
    public static boolean isSearchRadarFlooded(Level level, double radarWorldY) {
        return radarWorldY < seaLevel(level) - SEARCH_RADAR_MAX_DEPTH;
    }

    public static boolean isSearchRadarFlooded(Level level, Vec3 radarPos) {
        if (radarPos == null) return false;
        int sea = seaLevel(level, radarPos);
        return radarPos.y < sea - SEARCH_RADAR_MAX_DEPTH;
    }

    /** 目标是否在声纳探测高度带（水下 + 近海面） */
    public static boolean isInSonarBand(Level level, double worldY) {
        return worldY <= seaLevel(level) + SONAR_SURFACE_SLACK;
    }

    public static boolean isInSonarBand(Level level, Vec3 pos) {
        if (pos == null) return false;
        int sea = seaLevel(level, pos);
        return pos.y <= sea + SONAR_SURFACE_SLACK;
    }

    private static int declaredSea(Level level) {
        try {
            int sea = level.getSeaLevel();
            int min = level.getMinBuildHeight();
            int max = level.getMaxBuildHeight();
            if (sea < min - 8 || sea > max + 8) {
                return Math.max(min, FALLBACK_SEA_LEVEL);
            }
            return sea;
        } catch (Throwable t) {
            return FALLBACK_SEA_LEVEL;
        }
    }

    private static int computeAt(Level level, int x, int z) {
        int declared = declaredSea(level);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        if (level instanceof ServerLevel server) {
            LevelChunk chunk = server.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) return declared;
            return seaFromChunk(chunk, x, z, declared, minY, maxY);
        }
        if (!level.hasChunk(x >> 4, z >> 4)) return declared;
        int surface;
        try {
            surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        } catch (Throwable t) {
            return declared;
        }
        if (hasFluid(level, x, declared - 1, z, minY, maxY)) return declared;
        if (hasFluid(level, x, surface - 1, z, minY, maxY)) {
            return Mth.clamp(surface, minY, maxY);
        }
        return dryOrDeclared(surface, declared, minY, maxY);
    }

    private static int seaFromChunk(LevelChunk chunk, int x, int z, int declared, int minY, int maxY) {
        int surface;
        try {
            // Level.getHeight 是区块高度再加 1，这里保持同一含义。
            surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) + 1;
        } catch (Throwable t) {
            return declared;
        }
        if (hasFluid(chunk, x, declared - 1, z, minY, maxY)) return declared;
        if (hasFluid(chunk, x, surface - 1, z, minY, maxY)) {
            return Mth.clamp(surface, minY, maxY);
        }
        return dryOrDeclared(surface, declared, minY, maxY);
    }

    private static int dryOrDeclared(int surface, int declared, int minY, int maxY) {
        if (surface < declared - DRY_BELOW_SEA) {
            return Mth.clamp(surface, minY, maxY);
        }
        return declared;
    }

    private static boolean hasFluid(Level level, int x, int y, int z, int minY, int maxY) {
        if (y < minY || y > maxY) return false;
        try {
            return !level.getFluidState(new BlockPos(x, y, z)).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean hasFluid(LevelChunk chunk, int x, int y, int z, int minY, int maxY) {
        if (y < minY || y > maxY) return false;
        try {
            return !chunk.getFluidState(new BlockPos(x, y, z)).isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }
}
