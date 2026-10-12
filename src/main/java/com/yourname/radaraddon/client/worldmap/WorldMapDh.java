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

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 软反射 Distant Horizons：读它已经生成的 LOD 柱（不加载原版 chunk）。
 * DH 自己用世界生成器在后台写 sqlite；我们只消费现成数据。
 */
final class WorldMapDh {

    private static final String MOD = "distanthorizons";

    private static boolean bound;
    private static boolean disabled;
    private static int failStreak;

    private static Object repo;
    private static Object worldProxy;
    private static Object cache;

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
        if (!ModList.get().isLoaded(MOD)) return false;
        bind();
        return repo != null && worldProxy != null && mColumn != null;
    }

    static void onLogout() {
        if (cache != null && mCacheClear != null) {
            try {
                mCacheClear.invoke(cache);
            } catch (Throwable ignored) {
            }
        }
        failStreak = 0;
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
            Object result = mColumn.getParameterCount() >= 4
                    ? mColumn.invoke(repo, wrap, wx, wz, cache)
                    : mColumn.invoke(repo, wrap, wx, wz);
            if (result == null || !fSuccess.getBoolean(result)) return null;
            Object payload = fPayload.get(result);
            if (!(payload instanceof Object[] col) || col.length == 0) return null;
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
        } catch (Throwable t) {
            if (++failStreak > 12) disabled = true;
            return null;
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
        } catch (Throwable ignored) {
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
        String path = level.dimension().location().getPath();
        Object best = null;
        if (mAllLevels != null) {
            Object it = mAllLevels.invoke(worldProxy);
            if (it instanceof Iterable<?> list) {
                for (Object w : list) {
                    if (w == null || mDimName == null) continue;
                    Object n = mDimName.invoke(w);
                    if (!(n instanceof String name) || name.isEmpty()) continue;
                    if (name.equals(want) || name.equals(path)
                            || name.endsWith(":" + path) || name.contains(want)) {
                        return w;
                    }
                    if (best == null) best = w;
                }
            }
        }
        if (best == null && mSingleLevel != null) {
            try {
                best = mSingleLevel.invoke(worldProxy);
            } catch (Throwable ignored) {
            }
        }
        return best;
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

            if (mCreateCache != null) {
                try {
                    cache = mCreateCache.invoke(repo);
                    if (cache != null) {
                        mCacheClear = Class.forName(
                                "com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache")
                                .getMethod("clear");
                    }
                } catch (Throwable ignored) {
                    cache = null;
                }
            }
        } catch (Throwable t) {
            disabled = true;
            repo = null;
            worldProxy = null;
        }
    }
}
