package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.sensor.EmClimateSlice;
import com.yourname.radaraddon.sensor.SensorMath;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Samples rain/biome/duct into an MC-free {@link EmClimateSlice}. Loaded chunks only.
 */
public final class EmClimateAtlas {
    private static final ConcurrentHashMap<Long, EmClimateSlice> LAST = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> TICK = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> VALLEY_TICK = new ConcurrentHashMap<>();
    private static final AtomicLong VER = new AtomicLong(1);

    private EmClimateAtlas() {}

    public static EmClimateSlice sample(ServerLevel sl, Vec3 origin, int sea, long gt) {
        if (sl == null || origin == null) return EmClimateSlice.EMPTY;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return EmClimateSlice.EMPTY;
        long dim = SensorPlatform.dimKey(sl);
        Long last = TICK.get(dim);
        EmClimateSlice prev = LAST.get(dim);
        if (prev != null && last != null && gt - last < 10) return prev;
        boolean rain = sl.isRaining();
        boolean thunder = sl.isThundering();
        float rain01 = thunder ? 1f : (rain ? 0.72f : 0f);
        float thunder01 = thunder ? 1f : 0f;
        long tod = sl.getDayTime() % 24000L;
        float day01 = day01(tod);
        float lightning01 = 0f;
        if (thunder) {
            lightning01 = (float) SensorMath.clamp(
                    0.25 + 0.75 * SensorMath.unit01(sl.getSeed(), gt, dim), 0, 1);
        }
        byte biome = biomeClass(sl, origin, sea);
        float fog01 = 0f;
        if (biome == EmClimateSlice.BIOME_SWAMP) fog01 = 0.55f + 0.25f * rain01;
        else if (biome == EmClimateSlice.BIOME_SNOW && day01 < 0.35f) fog01 = 0.35f;
        else if (rain) fog01 = 0.12f;
        int seaState = 1;
        if (biome == EmClimateSlice.BIOME_DEEP) seaState = 3;
        else if (biome == EmClimateSlice.BIOME_OCEAN || biome == EmClimateSlice.BIOME_SHALLOW) seaState = 2;
        else if (biome == EmClimateSlice.BIOME_COAST) seaState = 1;
        if (rain) seaState += 2;
        if (thunder) seaState += 2;
        seaState = SensorMath.clampi(seaState, 0, 6);

        float k = 1.333f;
        if ((biome == EmClimateSlice.BIOME_OCEAN || biome == EmClimateSlice.BIOME_DEEP
                || biome == EmClimateSlice.BIOME_SHALLOW) && day01 < 0.35f && !rain) {
            k = 1.78f;
        } else if (biome == EmClimateSlice.BIOME_DESERT && day01 > 0.55f && !rain) {
            k = 1.08f;
        } else if (thunder) {
            k = 1.20f;
        }

        byte duct = EmClimateSlice.DUCT_NONE;
        float baseY = sea;
        float topY = sea;
        float strength = 0f;
        float skipMin = 0f, skipMax = 0f;
        if (thunder) {
            duct = EmClimateSlice.DUCT_NONE;
        } else if ((biome == EmClimateSlice.BIOME_OCEAN || biome == EmClimateSlice.BIOME_DEEP
                || biome == EmClimateSlice.BIOME_SHALLOW) && !rain) {
            duct = EmClimateSlice.DUCT_EVAP;
            baseY = sea + 4;
            topY = sea + 22;
            strength = 0.55f + 0.25f * (1f - day01);
        } else if (biome == EmClimateSlice.BIOME_COAST && day01 < 0.32f && !rain) {
            duct = EmClimateSlice.DUCT_SURFACE;
            baseY = sea;
            topY = sea + 48;
            strength = 0.62f;
            skipMin = 180f;
            skipMax = 520f;
        } else if (biome == EmClimateSlice.BIOME_DESERT && day01 < 0.28f && !rain) {
            duct = EmClimateSlice.DUCT_ELEVATED;
            baseY = sea + 40;
            topY = sea + 110;
            strength = 0.70f;
        }

        Long lastValley = VALLEY_TICK.get(dim);
        boolean geoDue = prev == null || lastValley == null || gt - lastValley >= 40;
        boolean valley;
        if (geoDue) {
            valley = valleyU(sl, origin, sea);
            VALLEY_TICK.put(dim, gt);
        } else {
            valley = prev != null && prev.ductKind == EmClimateSlice.DUCT_VALLEY;
        }
        if (valley && duct == EmClimateSlice.DUCT_NONE) {
            duct = EmClimateSlice.DUCT_VALLEY;
            baseY = (float) (origin.y - 8);
            topY = (float) (origin.y + 28);
            strength = 0.50f;
        } else if (valley && duct != EmClimateSlice.DUCT_NONE) {
            strength = Math.min(1f, strength + 0.15f);
        }

        long ver = (prev != null && last != null && gt - last < 10) ? prev.climateVer : VER.incrementAndGet();
        EmClimateSlice slice = new EmClimateSlice(rain01, thunder01, fog01, day01, seaState, k,
                duct, baseY, topY, strength, biome, lightning01, skipMin, skipMax, ver);
        LAST.put(dim, slice);
        TICK.put(dim, gt);
        return slice;
    }

    public static EmClimateSlice freeze(long dimKey) {
        EmClimateSlice s = LAST.get(dimKey);
        return s != null ? s : EmClimateSlice.EMPTY;
    }

    private static float day01(long t) {
        if (t >= 0 && t < 12000) {
            return (float) (0.50 + 0.50 * Math.sin((t / 12000.0) * Math.PI));
        }
        return 0.12f;
    }

    private static byte biomeClass(ServerLevel sl, Vec3 origin, int sea) {
        int x = (int) Math.floor(origin.x);
        int z = (int) Math.floor(origin.z);
        var chunk = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return EmClimateSlice.BIOME_UNKNOWN;
        Holder<Biome> h = biomeOf(chunk, x, sea, z);
        if (h == null) return EmClimateSlice.BIOME_UNKNOWN;
        if (h.is(BiomeTags.IS_DEEP_OCEAN)) return EmClimateSlice.BIOME_DEEP;
        if (h.is(BiomeTags.IS_OCEAN)) return EmClimateSlice.BIOME_SHALLOW;
        if (h.is(BiomeTags.IS_BEACH)) return EmClimateSlice.BIOME_COAST;
        if (h.is(BiomeTags.IS_RIVER)) return EmClimateSlice.BIOME_COAST;
        if (h.is(net.minecraft.tags.BiomeTags.IS_MOUNTAIN)) return EmClimateSlice.BIOME_MOUNTAIN;
        if (h.is(net.minecraft.tags.BiomeTags.IS_FOREST) || h.is(net.minecraft.tags.BiomeTags.IS_JUNGLE)
                || h.is(net.minecraft.tags.BiomeTags.IS_TAIGA)) {
            return EmClimateSlice.BIOME_FOREST;
        }
        String key = h.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (key.contains("desert") || key.contains("badland") || key.contains("savanna")) {
            return EmClimateSlice.BIOME_DESERT;
        }
        if (key.contains("snow") || key.contains("ice") || key.contains("frozen")) {
            return EmClimateSlice.BIOME_SNOW;
        }
        if (key.contains("swamp") || key.contains("mangrove")) {
            return EmClimateSlice.BIOME_SWAMP;
        }
        return EmClimateSlice.BIOME_UNKNOWN;
    }

    private static Holder<Biome> biomeOf(ChunkAccess chunk, int x, int y, int z) {
        try {
            return chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
        } catch (Throwable t) {
            return null;
        }
    }

    /** Cheap U-shape: 4 headings × 3 ranges, loaded columns only. */
    private static boolean valleyU(ServerLevel sl, Vec3 origin, int sea) {
        int hits = 0;
        double[] dist = {18, 48, 88};
        for (int a = 0; a < 4; a++) {
            double rad = a * Math.PI * 0.5;
            int[] h = new int[3];
            int known = 0;
            for (int i = 0; i < 3; i++) {
                double x = origin.x + Math.cos(rad) * dist[i];
                double z = origin.z + Math.sin(rad) * dist[i];
                int col = RadarTerrainLos.sampleLoadedHeight(sl, x, z, sea);
                h[i] = col;
                if (col != Integer.MIN_VALUE) known++;
            }
            if (known < 3) continue;
            if (h[1] + 12 < h[0] && h[1] + 12 < h[2]) hits++;
        }
        return hits >= 2;
    }
}
