package com.yourname.radaraddon.client.worldmap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单人：像 DH 一样问 {@code ChunkGenerator.getBaseHeight}，不加载模拟区块。
 * 只填 DH 还没有 LOD 的格子；联机无集成服时跳过。
 */
final class WorldMapPreview {

    static final ConcurrentLinkedQueue<Pending> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger INFLIGHT = new AtomicInteger();
    private static boolean disabled;

    private WorldMapPreview() {}

    static void onLogout() {
        QUEUE.clear();
        INFLIGHT.set(0);
    }

    static void request(Minecraft mc, ClientLevel cl, int wx, int wz, int step) {
        if (disabled) return;
        if (INFLIGHT.get() >= 48 || QUEUE.size() >= 96) return;
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        ServerLevel sl = server.getLevel(cl.dimension());
        if (sl == null) return;
        INFLIGHT.incrementAndGet();
        server.execute(() -> {
            try {
                int[] col = compute(sl, wx, wz);
                if (col != null) QUEUE.add(new Pending(wx, wz, step, col[0], col[1]));
            } catch (Throwable t) {
                disabled = true;
            } finally {
                INFLIGHT.decrementAndGet();
            }
        });
    }

    @Nullable
    private static int[] compute(ServerLevel sl, int wx, int wz) {
        var src = sl.getChunkSource();
        var gen = src.getGenerator();
        RandomState rs = src.randomState();
        int y = gen.getBaseHeight(wx, wz, Heightmap.Types.WORLD_SURFACE_WG, sl, rs);
        int min = sl.getMinBuildHeight();
        int max = sl.getMaxBuildHeight();
        y = Mth.clamp(y, min + 1, max - 1);
        Climate.Sampler sampler = rs.sampler();
        Holder<Biome> h = gen.getBiomeSource().getNoiseBiome(wx >> 2, y >> 2, wz >> 2, sampler);
        Biome biome = h.value();
        int sea = sl.getSeaLevel();
        boolean wet = y <= sea && (h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_RIVER)
                || h.is(BiomeTags.IS_BEACH));
        int rgb;
        if (wet) {
            float t = Mth.clamp((sea - y) / 14f, 0f, 1f);
            rgb = WorldMapSampler.mixRgb(biome.getWaterColor(), 0x1A3A58, 0.18f + 0.35f * t);
        } else {
            rgb = biome.getGrassColor(wx, wz);
            int dirt = 0x8A7A5A;
            if (y > sea + 88) rgb = WorldMapSampler.mixRgb(rgb, 0xE8EEF2, 0.35f);
            else if (y < sea + 3) rgb = WorldMapSampler.mixRgb(rgb, dirt, 0.22f);
        }
        return new int[]{0xFF000000 | rgb, y};
    }

    static final class Pending {
        final int wx, wz, step, argb, y;

        Pending(int wx, int wz, int step, int argb, int y) {
            this.wx = wx;
            this.wz = wz;
            this.step = step;
            this.argb = argb;
            this.y = y;
        }
    }
}
