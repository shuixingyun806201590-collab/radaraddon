package com.yourname.radaraddon.dhground;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Independent behavioral checks against production classes; no Minecraft or Forge stand-ins. */
public final class TerrainFarMeshReview {
    private static int passed, failed;
    private interface Check { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        check("disk-roundtrip-preserves-sparse-river-water", TerrainFarMeshReview::diskWater);
        check("disk-roundtrip-preserves-adaptive-samples-after-water", TerrainFarMeshReview::diskFine);
        check("disk-reopen-keeps-water-and-new-epoch-rejects-old-tiles", TerrainFarMeshReview::diskEpoch);
        check("colours-recognize-elevated-river", TerrainFarMeshReview::highRiver);
        check("colours-keep-legacy-sea-fallback", TerrainFarMeshReview::legacySea);
        check("explicit-dry-truth-does-not-become-ocean", TerrainFarMeshReview::dryTruth);
        check("loaded-truth-overrides-prediction-at-negative-coordinates", TerrainFarMeshReview::truthPriority);
        check("shared-edge-truth-updates-neighbor-tiles-identically", TerrainFarMeshReview::truthEdge);
        check("tile-copy-operations-keep-local-water", TerrainFarMeshReview::copies);
        System.out.println("REVIEW_RESULT passed=" + passed + " failed=" + failed);
        if (failed != 0) System.exit(1);
    }

    private static void check(String name, Check check) {
        try {
            check.run();
            passed++;
            System.out.println("PASS " + name);
        } catch (Throwable failure) {
            failed++;
            System.out.println("FAIL " + name + ": " + failure);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static short[] filled(int length, int value) {
        short[] out = new short[length];
        Arrays.fill(out, (short) value);
        return out;
    }

    private static DhGroundTile tile(int tx, int tz, int ground, Short water, boolean loaded) {
        short[] heights = filled(DhGroundTile.LATTICE * DhGroundTile.LATTICE, ground);
        short[] corners = filled(DhGroundTile.CORNERS * DhGroundTile.CORNERS, ground);
        short[] waters = water == null ? null : filled(corners.length, water);
        byte[] sources = loaded ? new byte[corners.length] : null;
        byte[] centerSources = loaded ? new byte[heights.length] : null;
        DhGroundTile result = new DhGroundTile(0, tx, tz, (short) 63, (short) -64, heights,
                filled(DhGroundTile.N * DhGroundTile.N, 1), null, null, null, corners,
                sources, centerSources, waters);
        // The baseline only had cornerWater. Populate the new midpoint channel when present, so a fully wet fixture
        // describes every sampled column; the same old assertions still compile against the unmodified baseline.
        if (water != null) try {
            return (DhGroundTile) DhGroundTile.class.getMethod("withWater", short[].class, short[].class)
                    .invoke(result, waters, filled(heights.length, water));
        } catch (NoSuchMethodException baseline) {
            // Baseline has no midpoint-water representation.
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("could not construct complete-water fixture", failure);
        }
        return result;
    }

    private static int cornerAt(int i, int j) {
        return (i + 1) * DhGroundTile.CORNERS + j + 1;
    }

    private static void sameWater(DhGroundTile a, DhGroundTile b, String context) {
        require(b != null, context + ": missing tile");
        require(Arrays.equals(a.cornerWater, b.cornerWater), context + ": river levels or explicit dry mask lost");
        require(Arrays.equals(a.corners, b.corners), context + ": terrain corners changed");
        require(Arrays.equals(a.heights, b.heights), context + ": terrain centers changed");
    }

    private static void diskWater() throws Exception {
        DhGroundTile input = tile(-34, 65, 90, DhGroundTile.NO_WATER, false);
        for (int i = -1; i <= DhGroundTile.N + 1; i++) {
            input.cornerWater[cornerAt(i, 3)] = (short) (100 + i);
        }
        DhGroundTile output = DhGroundDiskCache.decode(DhGroundDiskCache.encode(input));
        sameWater(input, output, "binary encode/decode");
        require(input.key() == output.key(), "negative tile coordinates changed");
    }

    private static void diskFine() throws Exception {
        DhGroundTile input = tile(-2, 3, 90, (short) 100, false);
        boolean[] split = new boolean[DhGroundFine.F * DhGroundFine.F];
        Arrays.fill(split, true);
        short[] ex = filled(DhGroundTile.N * (DhGroundTile.N + 1), 91);
        short[] ez = filled((DhGroundTile.N + 1) * DhGroundTile.N, 89);
        short[] sub = filled(DhGroundTile.N * DhGroundTile.N * 4, 88);
        ex[1] = (short) 300; // force the full-short rather than signed-byte representation
        ez[1] = (short) -40;
        input = input.withFine(new DhGroundFine(split, ex, ez, sub));
        DhGroundTile output = DhGroundDiskCache.decode(DhGroundDiskCache.encode(input));
        sameWater(input, output, "water plus adaptive geometry");
        require(output.fine != null, "adaptive geometry disappeared");
        require(Arrays.equals(input.fine.split, output.fine.split), "split mask changed");
        require(Arrays.equals(ex, output.fine.edgeX), "edge X changed");
        require(Arrays.equals(ez, output.fine.edgeZ), "edge Z changed");
        require(Arrays.equals(sub, output.fine.sub), "subcell samples changed");
    }

    private static void diskEpoch() throws Exception {
        Path path = Files.createTempDirectory("continent-farmesh-review-");
        List<String> warnings = new ArrayList<>();
        DhGroundTile input = tile(-34, 65, 90, (short) 104, false);
        DhGroundDiskCache first = new DhGroundDiskCache(path, 123L, 32L << 20, warnings::add);
        first.put(input, false);
        first.close();
        DhGroundDiskCache same = new DhGroundDiskCache(path, 123L, 32L << 20, warnings::add);
        try {
            sameWater(input, same.get(input.key(), false), "same stamp after restart");
        } finally {
            same.close();
        }
        DhGroundDiskCache changed = new DhGroundDiskCache(path, 456L, 32L << 20, warnings::add);
        try {
            require(changed.get(input.key(), false) == null, "new terrain epoch accepted old predicted terrain");
            require(changed.stale.get() == 1, "old predicted terrain was not classified stale");
        } finally {
            changed.close();
        }
        require(warnings.isEmpty(), "unexpected disk warnings: " + warnings);
        try (var paths = Files.walk(path)) {
            for (Path p : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }

    private static void highRiver() {
        DhGroundTile input = tile(0, 0, 90, (short) 100, false);
        int[] kinds = DhGroundColours.kinds(input);
        for (int i = 0; i < kinds.length; i++) {
            require(kinds[i] >= DhGroundColours.WATER, "elevated river classified as dry at color sample " + i);
        }
    }

    private static void legacySea() {
        int[] kinds = DhGroundColours.kinds(tile(0, 0, 50, null, false));
        for (int kind : kinds) require(kind >= DhGroundColours.WATER, "legacy ocean stopped drawing");
    }

    private static void dryTruth() {
        int[] kinds = DhGroundColours.kinds(tile(0, 0, 50, DhGroundTile.NO_WATER, true));
        for (int i = 0; i < kinds.length; i++) {
            require(kinds[i] < DhGroundColours.WATER, "loaded dry basin below sea flooded at color sample " + i);
        }
    }

    private static void truthPriority() {
        DhGroundTile prediction = tile(-2, 3, 90, (short) 100, false);
        int i = 3, j = 4;
        int x = prediction.tx * prediction.size() + i * prediction.cell();
        int z = prediction.tz * prediction.size() + j * prediction.cell();
        long key = prediction.key();
        var actual = new DhGroundTruthApply.Column(x, z, 78, DhGroundSurfaceRule.NO_WATER, DhGroundTruthApply.L0);
        Map<Long, DhGroundTile> changes = DhGroundTruthApply.apply(List.of(actual), k -> k == key ? prediction : null, 0);
        DhGroundTile current = changes.get(key);
        require(current != null, "truth did not reach negative tile coordinate");
        int at = cornerAt(i, j);
        require(current.corners[at] == 78 && current.cornerWater[at] == DhGroundTile.NO_WATER,
                "loaded ground/dry mask did not replace predicted river");
        require(prediction.corners[at] == 90 && prediction.cornerWater[at] == 100, "truth mutated shared prediction");
        var staleDh = new DhGroundTruthApply.Column(x, z, 70, 110, DhGroundTruthApply.L1);
        Map<Long, DhGroundTile> lower = DhGroundTruthApply.apply(List.of(staleDh), k -> k == key ? current : null, 0);
        DhGroundTile after = lower.getOrDefault(key, current);
        require(after.corners[at] == 78 && after.cornerWater[at] == DhGroundTile.NO_WATER,
                "lower-priority DH data overwrote loaded terrain");
        require(after.cornerFrom[at] == DhGroundTruthApply.L0, "truth provenance lost");
    }

    private static void truthEdge() {
        DhGroundTile left = tile(-1, 0, 90, (short) 100, false);
        DhGroundTile right = tile(0, 0, 90, (short) 100, false);
        Map<Long, DhGroundTile> originals = Map.of(left.key(), left, right.key(), right);
        int j = 3;
        var actual = new DhGroundTruthApply.Column(0, j * left.cell(), 84, 92, DhGroundTruthApply.L1);
        Map<Long, DhGroundTile> changes = DhGroundTruthApply.apply(List.of(actual), originals::get, 0);
        DhGroundTile l = changes.get(left.key()), r = changes.get(right.key());
        require(l != null && r != null, "shared edge updated only one neighboring tile");
        require(l.corners[cornerAt(DhGroundTile.N, j)] == r.corners[cornerAt(0, j)], "ground edge seam");
        require(l.cornerWater[cornerAt(DhGroundTile.N, j)] == 92 && r.cornerWater[cornerAt(0, j)] == 92,
                "water edge seam");
    }

    private static void copies() {
        DhGroundTile input = tile(0, 0, 90, (short) 100, false);
        sameWater(input, input.withTruth(null), "withTruth");
        sameWater(input, input.withFine(null), "withFine");
        sameWater(input, input.withCorners(input.corners.clone()), "withCorners");
        sameWater(input, input.withSamples(input.heights.clone(), input.corners.clone(), input.heightFrom,
                input.cornerFrom, input.cornerWater.clone()), "withSamples");
    }
}
