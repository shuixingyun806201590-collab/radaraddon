package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import java.util.function.LongPredicate;

/** Select a bounded set of unique 64-block pages. Recompute scores from the current
 * direction, including for a reversal, so stale requests cannot dominate a new heading. */
final class DhGroundObjectRoofPlan {
    private final long[] keys = new long[4];
    private final double[] scores = new double[4];

    long[] pick(DhGroundObjectFlightScan flight, double x, double z, int radius, int quota, LongPredicate skip) {
        if (quota <= 0 || !flight.moving() || radius < 320) return new long[0];
        double fx = flight.headingX(), fz = flight.headingZ();
        quota = Math.min(keys.length, quota);
        int limit = Math.min(radius - 48, 1152), reach = (limit >> 6) + 2;
        int px = (int)Math.floor(x / 64), pz = (int)Math.floor(z / 64);
        double lead = Math.min(limit, 272 + Math.min(432, flight.speed() * 32));
        int n = 0;
        for (int u = px - reach; u <= px + reach; u++) for (int v = pz - reach; v <= pz + reach; v++) {
            double dx = u * 64.0 + 32 - x, dz = v * 64.0 + 32 - z;
            double along = dx*fx + dz*fz, lateral = dx*fz - dz*fx;
            if (along < 96 || along > limit || lateral < -288 || lateral >= 288
                    || dx*dx + dz*dz > (double)(radius-46)*(radius-46)) continue;
            double score = Math.abs(along - lead) + Math.max(0, Math.abs(lateral) - 32) * 2;
            if (n == quota && score >= scores[n-1]) continue;
            long key = DhGroundObjectChunk.key(u,v);
            if (skip.test(key)) continue;
            int j = n;
            while (j > 0 && scores[j-1] > score) {
                if (j < quota) { keys[j] = keys[j-1]; scores[j] = scores[j-1]; }
                j--;
            }
            keys[j] = key;
            scores[j] = score;
            if (n < quota) n++;
        }
        return java.util.Arrays.copyOf(keys,n);
    }
}
