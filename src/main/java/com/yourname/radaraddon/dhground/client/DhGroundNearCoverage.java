package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** World columns where real surface geometry can replace the approximate terrain, even against the sky. */
final class DhGroundNearCoverage {
    private static final int SIZE = 32;
    private static final int[] rows = new int[SIZE];
    private static final LevelChunk[] chunks = new LevelChunk[SIZE * SIZE];
    private static final boolean[] ready = new boolean[SIZE * SIZE];
    private static final String[] groups = {"FarNear0", "FarNear1", "FarNear2", "FarNear3",
            "FarNear4", "FarNear5", "FarNear6", "FarNear7"};
    private static final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private static ClientLevel world;
    private static int left, north, cameraY, radius;
    private static long sampled = Long.MIN_VALUE;

    private DhGroundNearCoverage() {}

    static void reset() {
        world = null;
        Arrays.fill(chunks, null);
        sampled = Long.MIN_VALUE;
    }

    static void bind(ShaderInstance shader, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        int cx = Mth.floor(camera.x) >> 4, cz = Mth.floor(camera.z) >> 4;
        int rd = Math.min(16, DhGroundFlightRadius.effective());
        long tick = level.getGameTime();
        int cy = Mth.floor(camera.y) >> 4;
        boolean moved = left != cx - 16 || north != cz - 16 || cy != cameraY || rd != radius || level != world;
        if (moved || tick != sampled) {
            if (world != level || cameraY != cy || radius != rd) Arrays.fill(chunks, null);
            left = cx - 16; north = cz - 16; cameraY = cy; radius = rd; sampled = tick; world = level;
            // Reuse overlap when flying across a chunk boundary. At rest rotate four slices.
            for (int z = moved ? 0 : (int) (tick & 3); z < SIZE; z += moved ? 1 : 4) {
                int bits = 0, dz = z - 16;
                for (int x = 0; x < SIZE; x++) {
                    int dx = x - 16;
                    if (dx * dx + dz * dz > rd * rd) continue;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(left + x, north + z);
                    int slot = ((left + x) & 31) + (((north + z) & 31) << 5);
                    if (chunk == null || chunk.isEmpty()) { chunks[slot] = null; continue; }
                    if (chunk != chunks[slot] || ((north + z - tick) & 3) == 0 || !moved) {
                        chunks[slot] = chunk;
                        ready[slot] = surfaceReady(mc, chunk, left + x, north + z, cy, mc.options.getEffectiveRenderDistance());
                    }
                    if (ready[slot]) bits |= 1 << x;
                }
                rows[z] = bits;
            }
        }
        shader.safeGetUniform("FarNearOrigin").set((float) (left * 16.0 - camera.x),
                (float) (north * 16.0 - camera.z), 1f);
        for (int i = 0; i < groups.length; i++) {
            int n = i * 4;
            shader.safeGetUniform(groups[i]).set(rows[n], rows[n + 1], rows[n + 2], rows[n + 3]);
        }
    }

    private static boolean surfaceReady(Minecraft mc, LevelChunk chunk, int cx, int cz, int cy, int rd) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < 5; i++) {
            int x = i == 4 ? 8 : (i & 1) * 15, z = i == 4 ? 8 : (i >> 1) * 15;
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (y < chunk.getMinBuildHeight()) return false;
            int sectionY = y >> 4;
            // A single out-of-range surface sample already excludes the whole column.
            if (cy - sectionY > rd || sectionY - cy > rd) return false;
            low = Math.min(low, sectionY);
            high = Math.max(high, sectionY);
        }
        for (int sy = low; sy <= high; sy++) {
            if (!mc.levelRenderer.isChunkCompiled(pos.set(cx << 4, sy << 4, cz << 4))) return false;
        }
        return true;
    }
}
