package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Detached visible light storage, including a one-block cardinal halo. Never retained live world/light-engine references. */
public final class DhGroundObjectLightSnapshot {
    private static final int[] DX = {0, -1, 1, 0, 0}, DZ = {0, 0, 0, -1, 1};
    private final int minY, maxY, minSection;
    private final boolean hasSky;
    private final DataLayer[][] sky, block;
    private final int[] surface;
    private final byte[] dense;

    private DhGroundObjectLightSnapshot(int minY, int maxY, boolean hasSky, DataLayer[][] sky, DataLayer[][] block,
            int[] surface, byte[] dense) {
        this.minY = minY; this.maxY = maxY; this.minSection = Math.floorDiv(minY, 16) - 1; this.hasSky = hasSky;
        this.sky = sky; this.block = block; this.surface = surface; this.dense = dense;
    }

    /** Called only after the outer capture has verified real ServerLevel and owner thread. No chunk loads. */
    static DhGroundObjectLightSnapshot copy(ServerLevel level, int cx, int cz, long deadline) {
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight(), from = Math.floorDiv(minY, 16) - 1;
        int sections = Math.floorDiv(maxY - 1, 16) + 2 - from;
        DataLayer[][] sky = new DataLayer[5][sections], block = new DataLayer[5][sections];
        var engine = level.getLightEngine();
        var skyReader = engine.getLayerListener(LightLayer.SKY);
        var blockReader = engine.getLayerListener(LightLayer.BLOCK);
        for (int slot = 0; slot < 5; slot++) for (int s = 0; s < sections; s++) {
            if (System.nanoTime() >= deadline) return null;
            SectionPos pos = SectionPos.of(cx + DX[slot], from + s, cz + DZ[slot]);
            DataLayer sl = skyReader.getDataLayerData(pos), bl = blockReader.getDataLayerData(pos);
            sky[slot][s] = detached(sl);
            block[slot][s] = detached(bl);
        }
        int[] surfaces = new int[18 * 18]; Arrays.fill(surfaces, maxY);
        LevelChunk[] neighbors = new LevelChunk[5];
        for (int slot = 0; slot < 5; slot++) neighbors[slot] = level.getChunkSource().getChunkNow(cx + DX[slot], cz + DZ[slot]);
        for (int x = -1; x <= 16; x++) for (int z = -1; z <= 16; z++) {
            if (System.nanoTime() >= deadline) return null;
            int slot = slot(x, z); if (slot < 0) continue;
            LevelChunk chunk = neighbors[slot];
            if (chunk != null && chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE))
                surfaces[(x + 1) * 18 + z + 1] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1;
            else {
                // Missing halo has no measured light. Use the nearest known surface only as the explicit edge fallback.
                LevelChunk center = neighbors[0];
                if (center != null && center.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE))
                    surfaces[(x + 1) * 18 + z + 1] = center.getHeight(Heightmap.Types.WORLD_SURFACE,
                            Math.max(0, Math.min(15, x)), Math.max(0, Math.min(15, z))) + 1;
            }
        }
        return new DhGroundObjectLightSnapshot(minY, maxY, level.dimensionType().hasSkyLight(), sky, block, surfaces, null);
    }

    static DataLayer detached(DataLayer source) { return source == null ? null : source.copy(); }

    /** Owns a copy of the given detached packed light cells, indexed (x*16+z)*height+(y-minY). */
    public static DhGroundObjectLightSnapshot fromDense(int minY, int maxY, boolean hasSky, byte[] values, int[] heights) {
        if (minY < Short.MIN_VALUE || maxY > Short.MAX_VALUE || maxY <= minY || maxY - minY > DhGroundObjectChunk.MAX_HEIGHT
                || values.length != 256 * (maxY - minY) || heights.length != 256)
            throw new IllegalArgumentException("Invalid detached light volume");
        int[] surface = new int[18 * 18];
        for (int x = -1; x <= 16; x++) for (int z = -1; z <= 16; z++)
            surface[(x + 1) * 18 + z + 1] = heights[Math.max(0, Math.min(15, x)) * 16 + Math.max(0, Math.min(15, z))];
        return new DhGroundObjectLightSnapshot(minY, maxY, hasSky, null, null, surface, values.clone());
    }

    public int sample(int x, int y, int z) {
        if (y < minY) return 0;
        if (y >= maxY) return hasSky ? 0xf0 : 0;
        int slot = slot(x, z);
        if (slot < 0) return 0;
        if (dense != null) {
            if (slot == 0) return dense[(x * 16 + z) * (maxY - minY) + y - minY] & 0xff;
            return hasSky && y >= surface[(x + 1) * 18 + z + 1] ? 0xf0 : 0;
        }
        int section = Math.floorDiv(y, 16) - minSection;
        DataLayer bl = block[slot][section];
        int skyValue = hasSky ? skyValue(sky[slot], section, x & 15, y & 15, z & 15,
                y >= surface[(x + 1) * 18 + z + 1] ? 15 : 0) : 0;
        return (skyValue << 4) | (bl == null ? 0 : bl.get(x & 15, y & 15, z & 15));
    }

    /** MC omits empty sky sections and continues the first Y plane from the next stored section above. */
    static int skyValue(DataLayer[] layers, int section, int x, int y, int z, int missingFallback) {
        if (layers[section] != null) return layers[section].get(x, y, z);
        for (int above = section + 1; above < layers.length; above++)
            if (layers[above] != null) return layers[above].get(x, 0, z);
        return missingFallback;
    }

    private static int slot(int x, int z) {
        if (x >= 0 && x < 16 && z >= 0 && z < 16) return 0;
        if (z >= 0 && z < 16) return x == -1 ? 1 : x == 16 ? 2 : -1;
        if (x >= 0 && x < 16) return z == -1 ? 3 : z == 16 ? 4 : -1;
        return -1;
    }
}
