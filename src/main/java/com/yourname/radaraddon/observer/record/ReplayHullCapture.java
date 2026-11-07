package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ReplayMaterialCapture;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loaded-only visual snapshots on the server thread. Shared limits span dimensions, hulls, and ticks. */
final class ReplayHullCapture {
    private final Map<String, ReplayHullScan> scans = new LinkedHashMap<>();
    private final Map<BlockState, String> states = new LinkedHashMap<>();
    private int cellsLeft, blocks, turn;
    private long deadline, nanosLeft, retained, spentNanos;

    void beginTick() {
        cellsLeft = ReplayRecordLimits.MODEL_CELLS_PER_TICK;
        nanosLeft = ReplayRecordLimits.MODEL_TICK_NANOS;
        spentNanos = 0;
    }

    long spentNanos() { return spentNanos; }

    List<ReplayRecordHull> sample(ServerLevel level, List<ReplayRecordHull> hulls) {
        if (!VsPhysics.isLiveLevel(level)) return hulls;
        long began = System.nanoTime();
        deadline = began + nanosLeft;
        String dimension = level.dimension().location().toString();
        List<ReplayHullScan> active = new ArrayList<>();
        for (ReplayRecordHull h : hulls) {
            String key = dimension + "/" + h.id();
            ReplayHullScan scan = scans.get(key);
            if (scan == null && scans.size() < ReplayRecordLimits.MAX_BODIES && ReplayRecordBody.of(h) != null) {
                scan = new ReplayHullScan(dimension, h.pose());
                long cost = 512L + 4L * scan.progress.length;
                if (retained + cost <= ReplayRecordLimits.MODEL_MEMORY_BYTES) { scans.put(key, scan); retained += cost; }
                else scan = null;
            }
        }
        // Far/uncrewed pose cadence is 1 Hz. Its already registered geometry still uses every sampling tick;
        // this neither adds a pose nor extends a vanished/unloaded ship's lifetime.
        for (ReplayHullScan scan : scans.values()) if (scan.dimension.equals(dimension) && !scan.done()
                && VsPhysics.loadedShipById(level, scan.id) != null) active.add(scan);
        int start = active.isEmpty() ? 0 : Math.floorMod(turn++, active.size());
        for (int i = 0; i < active.size() && cellsLeft > 0 && System.nanoTime() < deadline; i++) {
            ReplayHullScan scan = active.get((start + i) % active.size());
            int allowance = Math.max(128, cellsLeft / (active.size() - i));
            try { scan(level, scan, allowance); }
            catch (RuntimeException failure) { scan.error = "外观采集失败：" + failure.getClass().getSimpleName(); scan.changed = true; }
        }
        List<ReplayRecordHull> out = new ArrayList<>(hulls.size());
        for (ReplayRecordHull h : hulls) {
            ReplayHullScan scan = scans.get(dimension + "/" + h.id());
            out.add(new ReplayRecordHull(h.pose(), h.crewed(), h.crewDistance(), h.name(), h.facing(), scan == null ? null : scan.appearance()));
        }
        long elapsed = System.nanoTime() - began;
        spentNanos += elapsed;
        nanosLeft = Math.max(0, nanosLeft - elapsed);
        return out;
    }

    private void scan(ServerLevel level, ReplayHullScan s, int allowance) {
        allowance = Math.min(allowance, cellsLeft);
        int examined = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (allowance > 0 && !s.done() && examined++ < s.progress.length && System.nanoTime() < deadline) {
            int index = Math.floorMod(s.chunkCursor++, s.progress.length);
            int cx = s.chunkX + index % s.chunksX, cz = s.chunkZ + index / s.chunksX;
            int x0 = Math.max(s.minX, cx << 4), z0 = Math.max(s.minZ, cz << 4);
            int width = Math.min(s.minX + s.nx, (cx + 1) << 4) - x0;
            int depth = Math.min(s.minZ + s.nz, (cz + 1) << 4) - z0;
            int total = width * depth * s.ny;
            if (s.progress[index] >= total) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            cellsLeft--; allowance--; // missing chunks consume work too, but never become air or completed geometry
            if (chunk == null) continue;
            while (s.progress[index] < total && allowance > 0 && !s.done() && System.nanoTime() < deadline) {
                int cell = s.progress[index], y = cell % s.ny;
                int x = x0 + cell / s.ny % width, z = z0 + cell / s.ny / width;
                pos.set(x, s.minY + y, z);
                cellsLeft--; allowance--; s.scanned++;
                if (!level.isOutsideBuildHeight(pos)) {
                    BlockState state = chunk.getBlockState(pos);
                    if (!state.isAir() && !captureCell(s, chunk, pos, state)) break;
                } else { s.error = "外观超出维度高度"; s.changed = true; break; }
                s.progress[index]++; s.changed = true;
                if (s.progress[index] == total) s.doneChunks++;
                if (s.scanned >= ReplayRecordLimits.MODEL_MAX_SCAN_CELLS && s.doneChunks < s.progress.length) s.capped = true;
            }
        }
    }

    private boolean captureCell(ReplayHullScan s, LevelChunk chunk, BlockPos pos, BlockState state) {
        String encoded = states.get(state);
        if (encoded == null) {
            encoded = NbtUtils.writeBlockState(state).toString();
            if (encoded.getBytes(StandardCharsets.UTF_8).length > 1024) { s.error = "方块状态超过上限"; s.changed = true; return false; }
            long stateBytes = 96L + 4L * encoded.length();
            if (states.size() < 4096 && retained + stateBytes < ReplayRecordLimits.MODEL_MEMORY_BYTES) {
                states.put(state, encoded); retained += stateBytes;
            }
        }
        Map<String, String> materials = ReplayMaterialCapture.capture(state, chunk.getBlockEntities().get(pos));
        ReplayRecordCell cell = new ReplayRecordCell(pos.getX() - s.minX, pos.getY() - s.minY, pos.getZ() - s.minZ, encoded, materials);
        long bytes = cell.cost();
        if (blocks >= ReplayRecordLimits.MODEL_MAX_BLOCKS || s.cells.size() >= ReplayRecordLimits.MODEL_MAX_BLOCKS_PER_BODY
                || retained + bytes * 2 > ReplayRecordLimits.MODEL_MEMORY_BYTES) {
            s.capped = true; s.changed = true; return false;
        }
        if (ReplayMaterialCapture.isCopycat(state) && materials.isEmpty()) s.missingMaterials++;
        s.cells.add(cell); s.bytes += bytes; retained += bytes * 2; blocks++;
        return true;
    }
}
