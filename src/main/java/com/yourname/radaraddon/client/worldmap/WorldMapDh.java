package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 软反射 Distant Horizons：读它已经生成的 LOD 柱（不加载原版 chunk）。
 * DH's synchronous API can wait for its disk future. Raw reads and cache lifecycle
 * therefore belong to one worker; wrapper selection and Minecraft colors stay here.
 */
final class WorldMapDh {

    private static final String MOD = "distanthorizons";
    private static final Logger LOGGER = LoggerFactory.getLogger("radaraddon-gps-dh");
    private static final long RETRY_NANOS = 30_000_000_000L;

    private static boolean bound;
    private static boolean disabled;
    private static int failStreak;
    private static long runtimeRetryAt, nextRuntimeLogAt;

    private static Object repo;
    private static Object worldProxy;
    private static final WorldMapDhWorker WORKER = new WorldMapDhWorker();
    private static WorldMapDhSource source;
    private static ClientLevel activeLevel;
    private static Object activeWrapper;
    private static long epoch;

    private static Method mColumn;
    private static Method mWorldLoaded;
    private static Method mAllLevels;
    private static Method mSingleLevel;
    private static Method mDimName;
    private static Method mCreateCache;
    private static Method mCacheClear;
    private static Method mIsAir;
    private static Method mIsLiquid;
    private static Method mWrapped;
    private static Method mGetName;

    private static Field fSuccess;
    private static Field fPayload;
    private static Field fTopY;
    private static Field fBlock;
    private static Field fBiome;

    private WorldMapDh() {}

    static boolean available() {
        if (disabled) return false;
        if (runtimeRetryAt != 0 && System.nanoTime() - runtimeRetryAt < 0) return false;
        if (!ModList.get().isLoaded(MOD)) return false;
        bind();
        return repo != null && worldProxy != null && mColumn != null && source != null;
    }

    static void onLogout() {
        activeLevel = null;
        activeWrapper = null;
        WORKER.invalidate(++epoch);
        failStreak = 0;
        runtimeRetryAt = nextRuntimeLogAt = 0;
        lookupTick = Long.MIN_VALUE;
        tickLookups = 0;
        budgetSkip = false;
    }

    private static int tickLookups;
    private static long lookupTick = Long.MIN_VALUE;
    private static final int MAX_LOOKUPS_PER_TICK = 6;
    private static boolean budgetSkip;

    static boolean budgetSkip() {
        return budgetSkip;
    }

    @Nullable
    static int[] column(ClientLevel level, int wx, int wz) {
        budgetSkip = false;
        if (!available()) return null;
        if (activeLevel != level) {
            activeLevel = level;
            activeWrapper = null;
            WORKER.invalidate(++epoch);
        }
        long gt = level.getGameTime();
        if (gt != lookupTick) {
            lookupTick = gt;
            tickLookups = 0;
        }
        if (tickLookups >= MAX_LOOKUPS_PER_TICK) {
            budgetSkip = true;
            return null;
        }
        tickLookups++;
        try {
            if (!(Boolean) mWorldLoaded.invoke(worldProxy)) return null;
            Object wrap = levelWrapper(level);
            if (wrap == null) return null;
            if (activeWrapper != wrap) {
                activeWrapper = wrap;
                WORKER.invalidate(++epoch);
            }
            WorldMapDhResult result = WORKER.poll(epoch, wrap, wx, wz);
            if (result == null) {
                WORKER.submit(epoch, wrap, wx, wz, source);
                // Retain this pixel until a complete result (including empty) arrives.
                budgetSkip = true;
                return null;
            }
            if (result.error() != null) {
                runtimeFailure(result.error());
                return null;
            }
            failStreak = 0;
            Object[] col = result.points();
            if (col == null || col.length == 0) return null;
            for (Object pt : col) {
                if (pt == null) continue;
                Object bsw = fBlock.get(pt);
                if (bsw != null && mIsAir != null && Boolean.TRUE.equals(mIsAir.invoke(bsw))) continue;
                int[] painted = paintPoint(level, pt, bsw, wx, wz);
                if (painted != null) {
                    failStreak = 0;
                    return painted;
                }
            }
            return null;
        } catch (Exception | LinkageError problem) {
            runtimeFailure(problem.toString());
            return null;
        }
    }

    private static void runtimeFailure(String reason) {
        long now = System.nanoTime();
        if (++failStreak > 12) {
            runtimeRetryAt = now + RETRY_NANOS;
            failStreak = 0;
        }
        if (nextRuntimeLogAt == 0 || now - nextRuntimeLogAt >= 0) {
            nextRuntimeLogAt = now + RETRY_NANOS;
            LOGGER.warn("[GPS/DH] Terrain read failed; background reads retry automatically: {}", reason);
        }
    }

    @Nullable
    private static int[] paintPoint(ClientLevel level, Object pt, Object bsw, int wx, int wz) throws Exception {
        int top = fTopY.getInt(pt) - 1;
        BlockState st = unwrapState(bsw);
        Biome biome = unwrapBiome(level, fBiome.get(pt));
        boolean liquid = bsw != null && mIsLiquid != null && Boolean.TRUE.equals(mIsLiquid.invoke(bsw));
        if (liquid && st != null && !st.getFluidState().isEmpty() && st.getFluidState().is(FluidTags.LAVA)) {
            int rgb = WorldMapAppearance.colorDetached(st, biome, wx, wz);
            return new int[]{0xFF000000 | rgb, top};
        }
        if (liquid || (st != null && !st.getFluidState().isEmpty() && st.getFluidState().is(FluidTags.WATER))) {
            int water = biome != null ? biome.getWaterColor() : 0x3F76E4;
            int rgb = WorldMapSampler.mixRgb(water, 0x1A3A58, 0.22f);
            return new int[]{0xFF000000 | rgb, top};
        }
        if (st != null && WorldMapAppearance.skippable(st)) return null;
        int rgb = 0;
        if (st != null) rgb = WorldMapAppearance.colorDetached(st, biome, wx, wz);
        if (rgb == 0 && bsw != null) rgb = mapColorOf(bsw);
        if (rgb == 0 && biome != null) rgb = biome.getGrassColor(wx, wz);
        if (rgb == 0) return null;
        return new int[]{0xFF000000 | rgb, top};
    }

    private static int mapColorOf(Object bsw) {
        try {
            Method m = bsw.getClass().getMethod("getMapColor");
            Object c = m.invoke(bsw);
            if (c instanceof java.awt.Color awt) return awt.getRGB() & 0xFFFFFF;
        } catch (Exception | LinkageError ignored) {
        }
        return 0;
    }

    @Nullable
    private static BlockState unwrapState(Object bsw) throws Exception {
        if (bsw == null || mWrapped == null) return null;
        Object o = mWrapped.invoke(bsw);
        return o instanceof BlockState st ? st : null;
    }

    @Nullable
    private static Biome unwrapBiome(ClientLevel level, Object biomeWrap) throws Exception {
        if (biomeWrap == null) return null;
        if (mWrapped != null) {
            Object o = mWrapped.invoke(biomeWrap);
            if (o instanceof Biome b) return b;
            if (o instanceof Holder<?> h && h.value() instanceof Biome b) return b;
        }
        if (mGetName != null) {
            Object n = mGetName.invoke(biomeWrap);
            if (n instanceof String s && !s.isEmpty()) {
                ResourceLocation id = ResourceLocation.tryParse(s.contains(":") ? s : "minecraft:" + s);
                if (id != null) {
                    return level.registryAccess().registryOrThrow(Registries.BIOME).get(id);
                }
            }
        }
        return null;
    }

    @Nullable
    private static Object levelWrapper(ClientLevel level) throws Exception {
        String want = level.dimension().location().toString();
        if (mDimName == null) return null;
        if (mAllLevels != null) {
            Object it = mAllLevels.invoke(worldProxy);
            if (it instanceof Iterable<?> list) {
                for (Object w : list) {
                    if (w == null) continue;
                    Object n = mDimName.invoke(w);
                    // DH's wrapper exposes the complete ResourceLocation. Path aliases are
                    // ambiguous across namespaces and another dimension is never a fallback.
                    if (want.equals(n)) return w;
                }
            }
        }
        if (mSingleLevel != null) {
            try {
                Object single = mSingleLevel.invoke(worldProxy);
                if (single != null && want.equals(mDimName.invoke(single))) return single;
            } catch (Exception | LinkageError ignored) {
            }
        }
        return null;
    }

    private static void bind() {
        if (bound || disabled) return;
        bound = true;
        try {
            Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
            repo = delayed.getField("terrainRepo").get(null);
            worldProxy = delayed.getField("worldProxy").get(null);
            if (repo == null || worldProxy == null) {
                bound = false;
                return;
            }
            Class<?> repoIf = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo");
            Class<?> levelCl = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper");
            try {
                Class<?> cacheCl = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache");
                mColumn = repoIf.getMethod("getColumnDataAtBlockPos", levelCl, int.class, int.class, cacheCl);
                mCreateCache = repoIf.getMethod("createSoftCache");
            } catch (NoSuchMethodException e) {
                mColumn = repoIf.getMethod("getColumnDataAtBlockPos", levelCl, int.class, int.class);
            }
            Class<?> proxyIf = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy");
            mWorldLoaded = proxyIf.getMethod("worldLoaded");
            try {
                mAllLevels = proxyIf.getMethod("getAllLoadedLevelWrappers");
            } catch (NoSuchMethodException ignored) {
            }
            try {
                mSingleLevel = proxyIf.getMethod("getSinglePlayerLevel");
            } catch (NoSuchMethodException ignored) {
            }
            mDimName = levelCl.getMethod("getDimensionName");
            Class<?> bsw = Class.forName("com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper");
            mIsAir = bsw.getMethod("isAir");
            mIsLiquid = bsw.getMethod("isLiquid");
            Class<?> unsafe = Class.forName("com.seibel.distanthorizons.api.interfaces.IDhApiUnsafeWrapper");
            mWrapped = unsafe.getMethod("getWrappedMcObject");
            Class<?> biomeCl = Class.forName("com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper");
            mGetName = biomeCl.getMethod("getName");

            Class<?> resultCl = Class.forName("com.seibel.distanthorizons.api.objects.DhApiResult");
            fSuccess = resultCl.getField("success");
            fPayload = resultCl.getField("payload");
            Class<?> ptCl = Class.forName("com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint");
            fTopY = ptCl.getField("topYBlockPos");
            fBlock = ptCl.getField("blockStateWrapper");
            fBiome = ptCl.getField("biomeWrapper");

            if (mCreateCache != null) mCacheClear = Class.forName(
                    "com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache")
                    .getMethod("clear");
            source = new WorldMapDhReflectionSource(repo, mColumn, mCreateCache, mCacheClear, fSuccess, fPayload);
        } catch (Exception | LinkageError t) {
            disabled = true;
            repo = null;
            worldProxy = null;
        }
    }
}
