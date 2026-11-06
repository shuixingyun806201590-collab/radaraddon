package com.yourname.radaraddon.observer.record;

import com.yourname.radaraddon.observer.ObserverFeedShip;
import java.util.ArrayList;
import java.util.List;

/** Per-chunk cursors keep unloaded chunks retryable without retaining one object per missing cell. */
final class ReplayHullScan {
    final String dimension;
    final long id;
    final int minX, minY, minZ, nx, ny, nz, chunkX, chunkZ, chunksX, chunksZ;
    final double sizeX, sizeY, sizeZ;
    final int[] progress;
    final List<ReplayRecordCell> cells = new ArrayList<>();
    long scanned, bytes;
    int chunkCursor, doneChunks, missingMaterials;
    boolean capped, changed = true;
    String error = "";
    ReplayRecordAppearance snapshot;

    ReplayHullScan(String dimension, ObserverFeedShip f) {
        this.dimension = dimension; id = f.shipId();
        minX = (int) Math.floor(f.minX()); minY = (int) Math.floor(f.minY()); minZ = (int) Math.floor(f.minZ());
        nx = (int) Math.ceil(f.maxX()) - minX; ny = (int) Math.ceil(f.maxY()) - minY; nz = (int) Math.ceil(f.maxZ()) - minZ;
        sizeX = f.maxX() - f.minX(); sizeY = f.maxY() - f.minY(); sizeZ = f.maxZ() - f.minZ();
        chunkX = minX >> 4; chunkZ = minZ >> 4;
        chunksX = ((minX + nx - 1) >> 4) - chunkX + 1; chunksZ = ((minZ + nz - 1) >> 4) - chunkZ + 1;
        progress = new int[chunksX * chunksZ];
    }

    boolean done() { return capped || !error.isEmpty() || doneChunks == progress.length; }

    ReplayRecordAppearance appearance() {
        if (!changed && snapshot != null) return snapshot;
        String note = "服务端初始外观；不含破坏过程、方块实体动画和物品内容";
        if (doneChunks < progress.length) note += "；部分区块未加载或仍在采样";
        if (missingMaterials > 0) note += "；伪装材质缺失 " + missingMaterials + " 格";
        if (capped) note += "；外观预算截断";
        if (!error.isEmpty()) note += "；" + error;
        snapshot = new ReplayRecordAppearance(minX, minY, minZ, sizeX, sizeY, sizeZ, cells,
                doneChunks == progress.length && !capped && error.isEmpty() && missingMaterials == 0, note, bytes);
        changed = false;
        return snapshot;
    }
}
