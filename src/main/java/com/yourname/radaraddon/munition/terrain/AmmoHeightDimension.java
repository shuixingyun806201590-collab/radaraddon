package com.yourname.radaraddon.munition.terrain;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.atomic.AtomicLong;

/** Server-thread cache plus a generation workers can read. No live chunks are stored. */
final class AmmoHeightDimension {
    final int id;
    final AtomicLong generation = new AtomicLong(1);
    int configVersion = Integer.MIN_VALUE;
    int lastFingerprint = Integer.MIN_VALUE;
    AmmoHeightColumn column;
    final Long2ObjectLinkedOpenHashMap<AmmoHeightSample> cache = new Long2ObjectLinkedOpenHashMap<>();
    final LongOpenHashSet pending = new LongOpenHashSet();
    long rejected;
    long unsupported;
    long discarded;
    long completed;

    AmmoHeightDimension(int id) {
        this.id = id;
    }
}
