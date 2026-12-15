package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import java.util.LinkedHashMap;

/** First reads can outrun DH's data. Revisit only missing columns once on
 * approach, using one existing opportunity in four and no extra worker. */
final class DhGroundObjectApproach {
    private final LinkedHashMap<Long, Long> pages = new LinkedHashMap<>();
    static final long NONE = Long.MIN_VALUE;
    private int selected;
    private long selectedTick;
    private int emptyReads, quiet;
    private long skipped;

    // Count actual worker results, never guesses from the age of a page.
    // Leave a probe once every 8 eligible turns so crossing back into a
    // productive area does not require a world reset.
    void result(boolean found) {
        if (found) {
            emptyReads = quiet = 0;
        } else if (++emptyReads >= 4) {
            emptyReads = 4;
            quiet = 7;
        }
    }

    long skipped() { return skipped; }
    boolean backingOff() { return emptyReads >= 4; }

    void remember(long page, int mask, long now) {
        if (mask == 0) return;
        pages.remove(page);
        pages.put(page, (now << 16) | (mask & 65535L));
        if (pages.size() > 64) pages.remove(pages.keySet().iterator().next());
    }

    long take(DhGroundObjectFlightScan heading, int turn, long now, int lifetime) {
        if (pages.isEmpty() || (turn & 3) != 2 || !heading.moving()) return NONE;
        if (quiet > 0) {
            quiet--;
            skipped++;
            return NONE;
        }
        long chosen = NONE;
        double best = Double.POSITIVE_INFINITY;
        var it = pages.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            long value = entry.getValue(), stamp = value >>> 16;
            if (now - stamp >= lifetime) { it.remove(); continue; }
            if (now - stamp < 6) continue;
            long key = entry.getKey();
            double rank = heading.approachRank(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key));
            if (rank < best) {
                best = rank;
                chosen = key;
                selected = (int) value & 65535;
                selectedTick = stamp;
            }
        }
        if (chosen != NONE) pages.remove(chosen);
        return chosen;
    }

    boolean selected(int cell, long deadline, int lifetime) {
        return (selected & (1 << cell)) != 0 && deadline == selectedTick + lifetime;
    }

    void clear() { pages.clear(); selected = 0; selectedTick = 0; emptyReads = quiet = 0; skipped = 0; }
}
