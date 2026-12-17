package com.yourname.radaraddon.dhground.client;

import java.util.Random;

/** javac with DhGroundDhCoverageAtlas. Rectangle oracle is independent of GPU layout. */
public final class FlightOwnershipCheck {
    public static void main(String[] args) {
        var atlas = new DhGroundDhCoverageAtlas();
        var rng = new Random(1797469900362L);
        int checks = 0;
        for (int trial = 0; trial < 80; trial++) {
            int[] rect = new int[3 * 64];
            for (int i = 0; i < 64; i++) {
                int size = 16 << (i % 6);
                rect[i * 3] = Math.floorDiv(rng.nextInt(4096) - 2048, size) * size;
                rect[i * 3 + 1] = Math.floorDiv(rng.nextInt(4096) - 2048, size) * size;
                rect[i * 3 + 2] = size;
            }
            for (int edge : new int[]{16, 8, 8}) {
                atlas.update(rect, 64, 2048, edge, 32 - edge, 16, 8);
                for (int i = 0; i < 8192; i++) {
                    int x = i < 64 ? rect[i * 3] / 16 : rng.nextInt(256) - 128;
                    int z = i < 64 ? rect[i * 3 + 1] / 16 : rng.nextInt(256) - 128;
                    int expected = 0;
                    for (int j = 0; j < 64; j++) {
                        int dx = x * 16 - rect[3 * j], dz = z * 16 - rect[3 * j + 1], size = rect[3 * j + 2];
                        if (dx >= 0 && dz >= 0 && dx < size && dz < size)
                            expected |= j < edge ? 1 : j < 32 ? 2 : j < 48 ? 4 : 8;
                    }
                    for (int displaced : new int[]{x, x, x + 268435456, x - 268435456, x}) {
                        if (atlas.owners(displaced, z) != (displaced == x ? expected : 0))
                            throw new AssertionError(trial + " " + displaced + " " + z);
                        checks++;
                    }
                }
            }
            try {
                atlas.update(new int[]{-16000,0,16,16000,0,16}, 2, 64);
                throw new AssertionError("oversize accepted");
            } catch (IllegalArgumentException expected) {
                if (!atlas.update(rect, 64, 2048, 8, 24, 16, 8)) throw new AssertionError("stale layout");
            }
            atlas.invalidate();
            atlas.update(rect, 0, 2048);
            if (atlas.owners(0, 0) != 0) throw new AssertionError("stale world");
        }
        System.out.println("PASS owner comparisons " + checks);
    }
}
