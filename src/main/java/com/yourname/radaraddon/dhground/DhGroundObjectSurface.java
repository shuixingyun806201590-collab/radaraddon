package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.RadarAddonMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Cheap exterior preview of loaded settlements. Never request chunks, light propagation or block entities. */
final class DhGroundObjectSurface {
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private final int[] heights = new int[256];
    private final BlockState[] states = new BlockState[256];
    private final java.util.IdentityHashMap<BlockState, Boolean> built = new java.util.IdentityHashMap<>();
    private boolean warned;

    DhGroundObjectChunk sample(ServerLevel level, int cx, int cz, long deadline) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null || !chunk.isLightCorrect() || !level.dimensionType().hasSkyLight()
                || !chunk.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING)) return null;
        try { return capture(chunk, cx, cz, deadline); }
        catch (RuntimeException error) {
            if (!warned) RadarAddonMod.LOGGER.warn("FarMesh surface preview unavailable; retaining full capture", error);
            warned = true;
            return null;
        }
    }

    private static boolean built(BlockState state) {
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return name.contains("concrete") || name.contains("brick") || name.endsWith("_planks")
                || name.endsWith("_stairs") || name.endsWith("_slab") || name.contains("cobblestone")
                || name.equals("dirt_path") || name.equals("packed_mud") || name.equals("smooth_stone")
                || name.contains("asphalt") || name.contains("terracotta");
    }

    @SuppressWarnings("unchecked")
    private DhGroundObjectChunk capture(LevelChunk chunk, int cx, int cz, long deadline) {
        int min = chunk.getMinBuildHeight(), max = chunk.getMaxBuildHeight(), blocks = 0;
        if (min < Short.MIN_VALUE || max > Short.MAX_VALUE || max - min > 4095) return null;
        if (built.size() > 2048) built.clear();
        for (int x = 0; x < 16; x++) {
            if (System.nanoTime() >= deadline) return null;
            for (int z = 0; z < 16; z++) {
                int i = x * 16 + z;
                int y = heights[i] = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                if (y < min || y >= max) return null;
                BlockState state = states[i] = chunk.getBlockState(at.set(cx * 16 + x, y, cz * 16 + z));
                if (!state.blocksMotion() || !state.getFluidState().isEmpty()) return null;
                if (built.computeIfAbsent(state, DhGroundObjectSurface::built)) blocks++;
            }
        }
        if (blocks < 8) return null;
        int[] grass = new int[16], leaves = new int[16], water = new int[16];
        byte[] grassKinds = new byte[16], leafKinds = new byte[16];
        List<DhGroundObjectColumnData>[] columns = new List[256];
        for (int i = 0; i < 256; i++) {
            if ((i & 15) == 0 && System.nanoTime() >= deadline) return null;
            int x = i >> 4, z = i & 15, bx = cx * 16 + x, bz = cz * 16 + z;
            int y = heights[i];
            if ((x & 3) == 2 && (z & 3) == 2) {
                var tint = DhGroundObjectBiomeTint.capture(chunk.getNoiseBiome(bx >> 2, y >> 2, bz >> 2).value(), bx, bz);
                int cell = (x >> 2) * 4 + (z >> 2);
                grass[cell] = tint.grass(); leaves[cell] = tint.foliage(); water[cell] = tint.water();
                grassKinds[cell] = (byte) tint.grassKind(); leafKinds[cell] = (byte) tint.foliageKind();
            }
            // Cover exposed walls down to the adjacent surface. Avoid bridging a real gap with a fictitious wall.
            int base = Math.min(Math.min(x == 0 ? y - 4 : heights[i - 16], x == 15 ? y - 4 : heights[i + 16]),
                    Math.min(z == 0 ? y - 4 : heights[i - 1], z == 15 ? y - 4 : heights[i + 1]));
            int bottom = y;
            for (int step = Math.max(min, base + 1); bottom > step; bottom--) {
                if (y - bottom >= 24) return null;
                if (!chunk.getBlockState(at.set(bx, bottom - 1, bz)).blocksMotion()) {
                    if (bottom > base + 1 && x > 0 && z > 0 && x < 15 && z < 15) return null;
                    break;
                }
            }
            columns[i] = List.of(new DhGroundObjectColumnData(bottom, y + 1, states[i], 0, 0));
        }
        if (System.nanoTime() >= deadline) return null;
        return DhGroundObjectRunReader.preview(cx, cz, min, max, columns, grass, leaves, water, grassKinds, leafKinds);
    }
}
