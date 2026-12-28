package com.yourname.radaraddon.world;

import java.util.UUID;

/** Run with -ea. No game threads or network required. */
public final class BurstCheck {
    private static long t = 1_000_000_000L;
    private static final UUID local = new UUID(1, 2);
    private static final UUID remote = new UUID(3, 4);

    private static void frame(int packets, boolean high) {
        for (int i = 0; i < packets; i++) TerrainPacing.packet(50_000, t + i + 1);
        t += 16_000_000L;
        TerrainPacing.frame(t, false, local, high);
    }

    public static void main(String[] args) {
        if (!BurstCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Run with -ea");
        frame(0, false);
        frame(4, false);
        assert TerrainPacing.outerBatch(local, t, 8, 0) == 8;
        frame(3, true);
        assert TerrainPacing.outerBatch(local, t, 8, 0) == 8;
        frame(4, true);
        assert !TerrainPacing.streaming(t) && TerrainPacing.aheadBudget(local, t, 8) == 8;
        assert TerrainPacing.outerBatch(local, t, 8, 0) == 2;
        assert TerrainPacing.outerBatch(local, t, 8, 24) == 2;
        assert TerrainPacing.outerBatch(local, t, 8, 64) == 3;
        assert TerrainPacing.outerBatch(local, t, 1, 64) == 1;
        assert TerrainPacing.outerBatch(remote, t, 8, 0) == 8;
        assert TerrainPacing.outerBatch(null, t, 8, 0) == 8;
        assert TerrainPacing.outerBatch(local, t + 200_000_000L, 8, 0) == 8;
        frame(0, false);
        assert TerrainPacing.outerBatch(local, t, 8, 0) == 8;
        frame(6, true);
        TerrainPacing.frame(++t, false, remote, true);
        assert TerrainPacing.outerBatch(remote, t, 8, 0) == 8;
        frame(0, true);
        frame(5, true);
        TerrainPacing.frame(++t, true, local, true);
        assert TerrainPacing.outerBatch(local, t, 8, 0) == 8;
        System.out.println("PASS fast burst, debt, host, recovery, expiry and reset");
    }
}
