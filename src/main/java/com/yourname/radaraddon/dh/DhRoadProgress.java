package com.yourname.radaraddon.dh;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-world successful submissions, never a claim about the external renderer’s disk cache. */
final class DhRoadProgress extends SavedData {
    static final int CAP = 262144;
    private final LongOpenHashSet sent = new LongOpenHashSet();

    static DhRoadProgress load(CompoundTag tag) {
        var data = new DhRoadProgress();
        long[] keys = tag.getLongArray("Sent");
        for (int i=0; i<Math.min(keys.length,CAP); i++) data.sent.add(keys[i]);
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        tag.putLongArray("Sent",sent.toLongArray());
        return tag;
    }
    boolean has(long key) { return sent.contains(key); }
    int size() { return sent.size(); }
    void mark(long key) {
        if (sent.size()<CAP && sent.add(key)) setDirty();
    }
}
