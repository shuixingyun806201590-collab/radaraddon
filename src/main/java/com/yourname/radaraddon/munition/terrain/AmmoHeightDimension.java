package com.yourname.radaraddon.munition.terrain;

import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Server-thread cache plus a generation workers can read. No live chunks are stored. */
final class AmmoHeightDimension {
    final int id;
    final AtomicLong generation = new AtomicLong(1);
    int configVersion = Integer.MIN_VALUE;
    int lastFingerprint = Integer.MIN_VALUE;
    AmmoHeightColumn column;
    final LinkedHashMap<Long, AmmoHeightSample> cache = new LinkedHashMap<>(32, 0.75f, true);
    long rejected;
    long unsupported;
    long discarded;
    long completed;

    AmmoHeightDimension(int id) {
        this.id = id;
    }
}
