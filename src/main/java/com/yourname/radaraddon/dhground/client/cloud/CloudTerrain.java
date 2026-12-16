package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundWater;
import com.yourname.radaraddon.dhground.client.DhGroundMesh;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Render thread only. Local shape modifier; never advances or overrides server weather. */
final class CloudTerrain extends CloudTerrainGrid {
    private static final CloudTerrain GRID = new CloudTerrain();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private WeakReference<ClientLevel> world = new WeakReference<>(null);
    private boolean mesh;
    private CloudTerrain() {}

    static void reset() {
        GRID.world.clear();
        GRID.clear();
    }

    static void bind(CloudProgram shader, Vec3 camera, long tick, double partial) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !Double.isFinite(camera.x) || !Double.isFinite(camera.z)) {
            shader.pair("TerrainCycle", 0, 0);
            return;
        }
        if (GRID.world.get() != level) {
            GRID.clear();
            GRID.world = new WeakReference<>(level);
        }
        if (!GRID.advance(camera.x, camera.z, tick)) {
            shader.pair("TerrainCycle", 0, 0);
            return;
        }
        shader.quartets("TerrainGrid[0]", GRID.packed);
        shader.quartet("TerrainShift", GRID.shiftX(camera.x, false), GRID.shiftZ(camera.z, false),
                GRID.shiftX(camera.x, true), GRID.shiftZ(camera.z, true));
        shader.pair("TerrainCycle", 1, morning(level.getDayTime(), partial));
    }

    @Override boolean farEnabled() { return mesh = DhGroundMesh.on(); }

    @Override int surface(int x, int z, boolean far) {
        ClientLevel level = world.get();
        if (level == null) return UNKNOWN;
        if (!far) {
            LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
            if (chunk != null && !chunk.isEmpty() && chunk.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING)) {
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
                if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return UNKNOWN;
                return column(y + 1, chunk.getFluidState(pos.set(x, y, z)).is(FluidTags.WATER));
            }
            return UNKNOWN;
        }
        if (!mesh) return UNKNOWN;
        // An in-memory miss stays unknown. Never call the DH disk-backed column API from a frame.
        for (int tier = 0; tier <= 5; ++tier) {
            int size = DhGroundTile.size(tier);
            int tx = Math.floorDiv(x, size), tz = Math.floorDiv(z, size);
            DhGroundTile tile = DhGroundMesh.cloudTile(level, DhGroundTile.key(tier, tx, tz));
            if (tile == null) continue;
            int i = (x - tx * size) / tile.cell(), j = (z - tz * size) / tile.cell();
            if (!tile.has(i, j)) return UNKNOWN;
            int ground = tile.height(i, j), water = DhGroundWater.middleTop(tile, i, j);
            return column(Math.max(ground, water) + 1, water > ground);
        }
        return UNKNOWN;
    }
}
