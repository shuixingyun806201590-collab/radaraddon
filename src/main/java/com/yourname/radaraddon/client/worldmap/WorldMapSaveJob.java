package com.yourname.radaraddon.client.worldmap;

import java.nio.file.Path;

/** A tile's pixels copied on the client thread, waiting for the background writer (WorldMapDisk). Top-level type. */
final class WorldMapSaveJob {
    final Path dir;
    final int lod, rx, rz;
    final int[] argb;
    final short[] height;
    final long[] mask;

    WorldMapSaveJob(Path dir, WorldMapTile t) {
        this.dir = dir;
        this.lod = t.lod;
        this.rx = t.rx;
        this.rz = t.rz;
        this.argb = t.argb.clone();
        this.height = t.height == null ? null : t.height.clone();
        this.mask = t.chunkMask().clone();
    }
}
