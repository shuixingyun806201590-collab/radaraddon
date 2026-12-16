package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import java.util.Arrays;

/** Client tick only. Short-lived observations about the current DH repository,
 * never geometry or ownership. A collision can evict a hint, never alias a page. */
final class DhGroundObjectSupply {
    static final long NONE = Long.MIN_VALUE;
    private static final int SIZE = 128;
    private final long[] keys = new long[SIZE], until = new long[SIZE];
    private final int[] masks = new int[SIZE];
    // One DH page, reused on the client. Prioritize only within the already
    // approved set, so ownership, exclusions, read frequency and masks stay intact.
    private final double[] handoff = new double[16];
    private int emptyBatches;
    private int quietTurns;
    long skipped, preferred, dryHolds, retryHolds, upgrades, upgradeKeys;

    private static int slot(long key) {
        long hash = key * 0x9e3779b97f4a7c15L;
        return (int)(hash ^ (hash >>> 32)) & (SIZE - 1);
    }

    void observe(long page, int mask, long tick) {
        int i = slot(page);
        keys[i] = page;
        masks[i] = mask;
        if (mask != 0) quietTurns = 0;
        until[i] = tick + (mask == 0 ? 16 : 48);
    }

    boolean empty(long page, long tick) {
        int i = slot(page);
        if (keys[i] != page || tick >= until[i] || masks[i] != 0) return false;
        skipped++;
        return true;
    }

    // One regular read in four may upgrade a confirmed preview. A single
    // column can be valid in a partial page, so carry the exact 16-bit mask.
    long choose(DhGroundObjectFlightScan flight, double x, double z, long tick) {
        int best = -1;
        double score = Double.POSITIVE_INFINITY;
        for (int i = 0; i < SIZE; i++) {
            if (until[i] <= tick || masks[i] == 0) continue;
            double dx = DhGroundObjectChunk.x(keys[i]) * 64.0 + 32 - x;
            double dz = DhGroundObjectChunk.z(keys[i]) * 64.0 + 32 - z;
            double along = dx * flight.headingX() + dz * flight.headingZ();
            double side = Math.abs(dx * flight.headingZ() - dz * flight.headingX());
            if (along < 64 || along > 1024 || side > 144) continue;
            double rank = Math.abs(along - 320) + 2 * side;
            if (rank < score) { best = i; score = rank; }
        }
        if (best < 0) return NONE;
        until[best] = 0;
        return keys[best];
    }

    int mask(long page) { return masks[slot(page)]; }

    void firstOnRoute(java.util.List<Long> keys, DhGroundObjectFlightScan flight, double x, double z) {
        if (keys.size() < 2 || keys.size() > handoff.length || flight.speed() < 2) return;
        double hx = flight.headingX(), hz = flight.headingZ();
        for (int i = 0; i < keys.size(); i++) {
            Long key = keys.get(i);
            double dx = DhGroundObjectChunk.x(key) * 16.0 + 8 - x;
            double dz = DhGroundObjectChunk.z(key) * 16.0 + 8 - z;
            double along = dx * hx + dz * hz;
            if (along < 0) return; // off-route batch keeps the coverage scan order
            handoff[i] = Math.abs(dx * hz - dz * hx) + along / 64.0;
        }
        for (int i = 1; i < keys.size(); i++) {
            Long key = keys.get(i);
            double rank = handoff[i];
            int j = i;
            while (j > 0 && rank < handoff[j-1]) {
                keys.set(j, keys.get(j-1));
                handoff[j] = handoff[j-1];
                j--;
            }
            keys.set(j, key);
            handoff[j] = rank;
        }
    }

    void fullResult(boolean any) {
        emptyBatches = any ? 0 : Math.min(8, emptyBatches + 1);
    }

    boolean retry(boolean backingOff) {
        // During a long empty stretch the regular reads keep probing for new
        // terrain. Use only one in four of the existing retry opportunities.
        if (!backingOff || emptyBatches < 8) { quietTurns = 0; return true; }
        if ((quietTurns++ & 3) == 0) return true;
        retryHolds++;
        return false;
    }

    boolean pause(boolean flying, long elapsedNs) {
        // Do not spin on an empty repository at rest. Flight always has
        // its normal admission budget, including the first tick after takeoff.
        if (flying || emptyBatches < 8 || elapsedNs >= 200_000_000L) return false;
        dryHolds++;
        return true;
    }

    void clear() {
        Arrays.fill(until, 0);
        emptyBatches = quietTurns = 0;
        skipped = preferred = dryHolds = retryHolds = upgrades = upgradeKeys = 0;
    }
}
