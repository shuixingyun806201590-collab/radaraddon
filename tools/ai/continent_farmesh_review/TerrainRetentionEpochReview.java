package com.yourname.radaraddon.dhground;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Actual truth-retention and disk admission methods under stale-worker counterexamples. */
public final class TerrainRetentionEpochReview {
    private static int checks;
    private static void require(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }
    private static short[] fill(int n, int value) { short[] a = new short[n]; Arrays.fill(a, (short) value); return a; }
    private static byte[] source(int n, byte value) { byte[] a = new byte[n]; Arrays.fill(a, value); return a; }
    private static DhGroundTile tile(int ground, int water, byte from) {
        return new DhGroundTile(0, -2, 3, (short) 63, (short) -64, fill(100, ground), fill(64, 1),
                null, null, null, fill(121, ground), source(121, from), source(100, from), fill(121, water))
                .withWater(fill(121, water), fill(100, water));
    }
    private static void remove(Path dir) throws Exception {
        if (!Files.exists(dir)) return;
        try (var paths = Files.walk(dir)) {
            for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
    public static void main(String[] args) throws Exception {
        DhGroundTile original = tile(90, 100, DhGroundTruthApply.L2);
        DhGroundTile a = tile(70, DhGroundTile.NO_WATER, DhGroundTruthApply.L0);
        DhGroundTile b = tile(60, 80, DhGroundTruthApply.L0);
        DhGroundTile started = DhGroundTruthApply.retain(original, a);
        require(started != original && started.heights[0] == 70 && started.corners[0] == 70, "L0 terrain was not retained");
        require(started.heightWater[0] == DhGroundTile.NO_WATER && started.cornerWater[0] == DhGroundTile.NO_WATER,
                "existing explicit dry truth was flooded by prediction");
        require(original.heights[0] == 90 && a.heights[0] == 70, "retaining truth mutated either input");
        require(DhGroundTruthApply.retain(b, a) == b, "fresh incoming L0 did not win equal-priority old L0");
        require(DhGroundTruthApply.retain(b, tile(50, 90, DhGroundTruthApply.L1)) == b, "L1 displaced new L0");
        require(DhGroundTruthApply.retain(tile(90, 100, DhGroundTruthApply.L1), a).heights[0] == 70,
                "cached L0 did not beat incoming L1");
        require(DhGroundTruthApply.retain(started, a) == started, "unchanged retained result would requeue forever");
        // The client must retain the original packet for this second stage: started contains L0 borrowed from A,
        // while B is an actual L0 update which arrived during colouring. Retain intentionally cannot infer timestamps.
        DhGroundTile latest = DhGroundTruthApply.retain(original, b);
        require(latest.heights[0] == 60 && latest.heightWater[0] == 80, "two-stage original-packet merge lost newer L0");
        require(DhGroundTruthApply.retain(started, b) == started,
                "equal-priority incoming authority changed; client queue must distinguish borrowed truth itself");

        Path racePath = Files.createTempDirectory("far-terrain-epoch-admission-");
        AtomicInteger reads = new AtomicInteger();
        DhGroundDiskCache race = new DhGroundDiskCache(racePath, 71, 1L << 20, s -> {},
                () -> reads.incrementAndGet() <= 2);
        try {
            // Reproduces an epoch change between put's second admission check and load's own check. Before the fix,
            // load returned Collections.emptyMap and put threw UnsupportedOperationException.
            race.put(original, false);
            require(reads.get() >= 3, "epoch counterexample did not enter the load boundary");
            require(race.get(original.key(), false) == null, "obsolete cache exposed a rejected prediction");
        } finally { race.invalidate(); remove(racePath); }

        Path pendingPath = Files.createTempDirectory("far-terrain-epoch-pending-");
        AtomicBoolean current = new AtomicBoolean(true);
        DhGroundDiskCache pending = new DhGroundDiskCache(pendingPath, 72, 1L << 20, s -> {}, current::get);
        pending.put(original, false);
        current.set(false);
        pending.close();
        try (var files = Files.list(pendingPath)) {
            require(files.findAny().isEmpty(), "obsolete pending region was physically written at close");
        }
        remove(pendingPath);
        System.out.println("RETENTION_EPOCH_RESULT checks=" + checks + " failed=0");
    }
}
