package com.yourname.radaraddon.world;

import net.minecraft.server.level.ChunkHolder;

import java.util.List;

/**
 * PERF-2b (spark 11-03): the holder list one {@link ChunkHolderIndex} set last handed out, with what it was built from: the index
 * version (bumped on membership changes and every potentially live holder replacement), the visibleChunkMap instance and its size. While all
 * three are unchanged the same positions map to the same holders, so the list is handed out again instead of rebuilt (3.7 % of the
 * busy server thread was rebuilding it twice a tick). Guarded by the index lock. Top-level (chunk tick path).
 */
final class ChunkHolderList {
    long version = -1;
    Object visible;
    int size = -1;
    List<ChunkHolder> list;

    boolean matches(long version, Object visible, int size) {
        return list != null && this.version == version && this.visible == visible && this.size == size;
    }

    void set(long version, Object visible, int size, List<ChunkHolder> list) {
        this.version = version;
        this.visible = visible;
        this.size = size;
        this.list = list;
    }

    void clear() {
        set(-1, null, -1, null);
    }
}
